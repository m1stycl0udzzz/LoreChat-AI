package com.example.ai

import android.util.Log
import com.example.data.BotRelationship
import com.example.data.CHARACTER_TAGS
import com.example.data.CharacterCard
import com.example.data.CharacterDraft
import com.example.data.ChatMessage
import com.example.data.ChatModelOption
import com.example.data.ChatStyleOption
import com.example.data.GenderOption
import com.example.data.PORTRAIT_STYLES
import com.example.data.Persona
import com.example.data.StudioDiffProposal
import com.example.data.StudioMode
import com.example.data.StudioTurn
import com.example.data.MAX_WORLDBOOK_ENTRY_CHARS
import com.example.data.MAX_WORLDBOOK_KEYWORDS
import com.example.data.STICKY_UNTIL_MANUAL
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.WorldbookDraft
import com.example.data.autoCapitalizeName
import java.io.IOException
import java.util.UUID
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.HarmBlockThreshold
import com.google.firebase.ai.type.HarmCategory
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "LoreChatAiService"
private const val PRIMARY_TIMEOUT_MS = 35_000L
private const val FALLBACK_TIMEOUT_MS = 40_000L
private const val QUICK_PRIMARY_TIMEOUT_MS = 28_000L
private const val QUICK_FALLBACK_TIMEOUT_MS = 36_000L
private const val STREAM_EMIT_INTERVAL_MS = 35L
private const val CHAR_INTRO_MAX = 8_000
private const val CHAR_DESC_MAX = 20_000
private const val CHAR_DIRECTIVES_MAX = 8_000
private const val CHAR_LIMITATIONS_MAX = 8_000
private const val CHAR_WELCOME_MAX = 10_000
private const val CHAR_EXAMPLE_MAX = 10_000
private const val STUDIO_SUMMARY_MAX = 4_800
private val EXCESS_NEWLINES_REGEX = Regex("\n{3,}")
private val USER_PLACEHOLDER_REGEX = Regex("\\{\\{\\s*user\\s*\\}\\}", RegexOption.IGNORE_CASE)
private val CHAR_PLACEHOLDER_REGEX = Regex("\\{\\{\\s*char\\s*\\}\\}", RegexOption.IGNORE_CASE)
private val STUDIO_INTENT_EDIT_REGEX = Regex("\"intent\"\\s*:\\s*\"EDIT\"", RegexOption.IGNORE_CASE)
private val STUDIO_INTENT_ANSWER_REGEX = Regex("\"intent\"\\s*:\\s*\"ANSWER\"", RegexOption.IGNORE_CASE)

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class StudioStage {
    REVIEWING_DRAFT,
    DEVELOPING_IDEA,
    WRITING_ANSWER,
    CRAFTING_CHANGES,
    WRITING_WORLDBOOK,
    PARSING_DIFF,
}

data class GeneratedCharacterFields(
    val name: String,
    val gender: String,
    val intro: String,
    val description: String,
    val welcomeMessage: String,
    val portraitStyle: String,
    val worldbook: List<WorldbookDraft>,
)

data class StudioReplyResult(
    val replyText: String,
    val proposal: StudioDiffProposal?,
    val isAnswer: Boolean = false,
    val analysisNotes: List<String> = emptyList(),
)

private val GENDER_ENUM = listOf("MALE", "FEMALE", "OTHER")

class LoreChatAiService {
    // Quick mode intentionally omits exampleDialogue and tags so users craft those manually.
    private val quickCharacterSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Memorable character name, 1 to 60 characters"),
            "gender" to Schema.enumeration(GENDER_ENUM, description = "Character gender: MALE, FEMALE, or OTHER"),
            "intro" to Schema.string(description = "Vivid multi-line scene, location, atmosphere, and setup before first dialogue"),
            "description" to Schema.string(
                description = "Strictly two flowing paragraphs separated by a blank line with NO headings, labels, or bullet points. For a person/character: paragraph 1 covers physical appearance, stature, and attire; paragraph 2 covers behavior, personality, motivations, and abilities. For a non-person (world, league, organization, narrator, or system): paragraph 1 covers scope, structure, and key components; paragraph 2 covers atmosphere, dynamics, rules, and stakes."
            ),
            "welcomeMessage" to Schema.string(
                description = "Opening in-character message using *italics for actions* and \"quotes for spoken dialogue\", separated with blank lines"
            ),
            "portraitStyle" to Schema.enumeration(PORTRAIT_STYLES),
            "worldbook" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(),
                        "content" to Schema.string(description = "Structured multi-line lore entry with headers, blank lines, and '- ' bullet points"),
                        "everyTurn" to Schema.boolean(),
                        "keywords" to Schema.array(items = Schema.string()),
                    )
                ),
                description = "1 to 3 evocative structured lorebook entries",
            ),
        ),
    )

    private val studioSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                listOf("EDIT", "ANSWER"),
                description = "Use EDIT ONLY when the user explicitly requests creating, changing, renaming, rewriting, expanding, shortening, fixing, adding, removing, or converting bot content. Use ANSWER for questions, critiques, audits, explanations, feedback requests, summaries of what exists, or brainstorming ideas without asking to apply changes.",
            ),
            "requestType" to Schema.enumeration(
                listOf(
                    "QUESTION",
                    "CRITIQUE",
                    "BRAINSTORM",
                    "SURGICAL_EDIT",
                    "ADD_TO_FIELD",
                    "REMOVE_FROM_FIELD",
                    "FULL_REWRITE",
                    "FULL_BOT_CREATE",
                    "WORLDBOOK_EDIT",
                ),
                description = "Exact classification of the user's message BEFORE you write the reply or edits.",
            ),
            "targetFields" to Schema.array(
                items = Schema.string(),
                description = "Exact JSON field keys you will modify (empty array for ANSWER). Only modify fields listed here: name, gender, intro, description, directives, limitations, welcomeMessage, exampleDialogue, tags, portraitStyle, worldbookEntries.",
            ),
            "hasProposal" to Schema.boolean(
                description = "TRUE whenever intent is EDIT and at least one edit field is populated. FALSE for ANSWER responses (zero edits).",
            ),
            "reply" to Schema.string(
                description = "Concise, helpful Studio response. In EDIT mode, briefly confirm exactly what you changed and what you kept untouched without dumping raw field text only here — always put the actual content in its JSON fields. In ANSWER mode, give a complete, well-structured answer.",
            ),
            "summary" to Schema.string(
                description = "Short headline naming ONLY the exact fields proposed (e.g., 'Update intro & limitations'). Populate whenever proposing edits.",
            ),
            "name" to Schema.string(
                description = "New or updated character name (1 to 60 chars). ONLY populate when requested or creating a full bot.",
            ),
            "gender" to Schema.enumeration(
                GENDER_ENUM,
                description = "Character gender (MALE, FEMALE, or OTHER). ONLY populate when requested or creating a full bot.",
            ),
            "intro" to Schema.string(
                description = "Complete scene intro/setup (up to $CHAR_INTRO_MAX chars). ONLY populate when requested or creating a full bot.",
            ),
            "description" to Schema.string(
                description = "Complete bot/character description (up to $CHAR_DESC_MAX chars), formatted strictly as TWO flowing prose paragraphs separated by one blank line with NO headings, labels, or bullet points. For a person: paragraph 1 = physical appearance, stature, face/marks, attire; paragraph 2 = behavior, temperament, personality, motivations, abilities. For a non-person (league, world, organization, narrator, game, system): paragraph 1 = overview, structure, scope; paragraph 2 = dynamics, rules, atmosphere, stakes. ONLY populate when requested or creating a full bot."
            ),
            "directives" to Schema.string(
                description = "Positive mandatory rules / Must-Do Rules telling the chatbot what it MUST ALWAYS make sure to do (up to $CHAR_DIRECTIVES_MAX chars, e.g., always use the matching offense or defense roster, always track scores/injuries, always reference active worldbook facts verbatim). Opposite of limitations. ONLY populate when requested or when adding/updating must-do instructions.",
            ),
            "limitations" to Schema.string(
                description = "Negative rules / behavioral boundaries telling the chatbot what NOT to do (up to $CHAR_LIMITATIONS_MAX chars, e.g., forbidden actions, clichés, spoilers, never speaking for {{user}}, no godmodding). ONLY populate when requested or when adding/updating boundaries.",
            ),
            "welcomeMessage" to Schema.string(
                description = "Complete opening in-character message (up to $CHAR_WELCOME_MAX chars) using single *asterisks* for actions and \"quotes\" for spoken dialogue, separated with blank lines. May use {{user}}. ONLY populate when requested or creating a full bot.",
            ),
            "exampleDialogue" to Schema.string(
                description = "1 to 3 example exchanges (up to $CHAR_EXAMPLE_MAX chars) formatted as 'User: ...\\nBot: ...' separated by '\\n\\n---\\n\\n', mixing *actions* and \"dialogue\". ONLY populate when requested or creating a full bot.",
            ),
            "tags" to Schema.array(
                items = Schema.string(description = "A standard LoreChat character tag"),
                description = "Up to 5 exact tags from the platform tag list provided in the prompt. ONLY populate when requested or creating a full bot.",
            ),
            "portraitStyle" to Schema.enumeration(
                PORTRAIT_STYLES,
                description = "Card color theme (${PORTRAIT_STYLES.joinToString(", ")}). ONLY populate when requested or creating a full bot.",
            ),
            "worldbookEntries" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "replacesTitle" to Schema.string(description = "Exact title of an existing worldbook entry to update in place, or empty/omit to add a brand-new entry"),
                        "title" to Schema.string(description = "Concise title of the lore entry"),
                        "content" to Schema.string(description = "Rich structured lore entry (up to $MAX_WORLDBOOK_ENTRY_CHARS chars) with blank lines, headers ending in ':', and '- ' bullet lists"),
                        "everyTurn" to Schema.boolean(description = "True only for always-active world laws"),
                        "keywords" to Schema.array(items = Schema.string(), description = "Up to $MAX_WORLDBOOK_KEYWORDS trigger keywords"),
                        "wholeWord" to Schema.boolean(description = "True to prevent partial word substring triggers"),
                        "stickyTurns" to Schema.integer(description = "0 = off, 1-10 = stay active N turns, $STICKY_UNTIL_REPLACED = stay active until next keyword hit, $STICKY_UNTIL_MANUAL = stay active forever until manually disabled"),
                    ),
                    optionalProperties = listOf("replacesTitle", "wholeWord", "stickyTurns"),
                ),
                description = "New or updated worldbook/lorebook entries. ONLY populate when user asks to add, write, update, or extract lore.",
            ),
            "analysisNotes" to Schema.array(
                items = Schema.string(description = "A concise, sharp takeaway, consistency check, or craft insight (1 sentence)"),
                description = "Optional 1 to 4 crisp takeaways or craft observations.",
            ),
        ),
        optionalProperties = listOf(
            "summary", "name", "gender", "intro", "description", "directives", "limitations", "welcomeMessage",
            "exampleDialogue", "tags", "portraitStyle", "worldbookEntries", "analysisNotes",
        ),
    )

    private val worldbookEntrySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short lore entry title"),
            "content" to Schema.string(description = "Structured multi-line lore entry with headers, blank lines, and '- ' bullets"),
            "everyTurn" to Schema.boolean(description = "True only for constant world laws"),
            "keywords" to Schema.array(items = Schema.string(), description = "3 to 6 concise trigger keywords"),
        )
    )

    private val replySuggestionsSchema = Schema.obj(
        properties = mapOf(
            "suggestions" to Schema.array(
                items = Schema.string(description = "A concise in-character user reply mixing *actions* and \"dialogue\""),
                description = "Exactly 3 distinct reply options for the user",
            ),
        )
    )

    private val directorSchema = Schema.obj(
        properties = mapOf(
            "speakerId" to Schema.string(description = "The exact character id of who should naturally speak next"),
            "reason" to Schema.string(description = "Brief 1-sentence pacing rationale"),
        )
    )

    private val extractLoreSchema = Schema.obj(
        properties = mapOf(
            "entries" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(),
                        "content" to Schema.string(description = "Structured lore summary with headers ending in ':', blank lines, and '- ' bullet points"),
                        "everyTurn" to Schema.boolean(),
                        "keywords" to Schema.array(items = Schema.string()),
                        "requireKeywords" to Schema.array(items = Schema.string()),
                        "excludeKeywords" to Schema.array(items = Schema.string()),
                        "stickyTurns" to Schema.integer(),
                    )
                ),
                description = "1 to 3 concise lorebook entries extracted from recent roleplay events",
            )
        )
    )

    private fun thinkingFor(modelName: String, preferred: String? = null): ThinkingLevel {
        val requested = when (preferred?.uppercase()) {
            "MINIMAL" -> ThinkingLevel.MINIMAL
            "LOW" -> ThinkingLevel.LOW
            "MEDIUM" -> ThinkingLevel.MEDIUM
            "HIGH" -> ThinkingLevel.HIGH
            else -> null
        }
        return if (modelName == "gemini-3.5-flash-lite") {
            requested ?: ThinkingLevel.MINIMAL
        } else {
            // gemini-4-hydrogen and gemini-3.8-flash do not support ThinkingLevel.MINIMAL
            if (requested == null || requested == ThinkingLevel.MINIMAL) ThinkingLevel.LOW else requested
        }
    }

    private val creativeSafetySettings = listOf(
        SafetySetting(HarmCategory.HARASSMENT, HarmBlockThreshold.NONE),
        SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, HarmBlockThreshold.NONE),
        SafetySetting(HarmCategory.DANGEROUS_CONTENT, HarmBlockThreshold.NONE),
    )

    private fun buildTextModel(
        modelName: String,
        systemInstructionText: String? = null,
        temperatureValue: Float? = null,
        maxTokens: Int? = null,
        preferredThinking: String? = null,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstructionText?.let { content { text(it) } },
        safetySettings = creativeSafetySettings,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig { thinkingLevel = thinkingFor(modelName, preferredThinking) }
            temperatureValue?.let { temperature = it.coerceIn(0f, 1.5f) }
            maxTokens?.let { maxOutputTokens = it }
        },
    )

    private fun buildJsonModel(
        modelName: String,
        schema: Schema,
        systemInstructionText: String,
        maxTokens: Int = 4096,
        preferredThinking: String? = null,
        temperatureValue: Float? = null,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = content { text(systemInstructionText) },
        safetySettings = creativeSafetySettings,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            temperatureValue?.let { temperature = it.coerceIn(0f, 1.5f) }
            thinkingConfig = thinkingConfig { thinkingLevel = thinkingFor(modelName, preferredThinking) }
        },
    )

    private val quickSystemPrompt = """
        You are LoreChat Character Forge. Craft vivid, uninhibited roleplay characters, worlds, or scenarios concisely and swiftly.
        IDENTITY ADAPTATION:
        - If the idea describes a person/character, write them as a vivid individual.
        - If the idea describes a world, sports league, organization, narrator, or setting rather than one person, adapt `intro`, `description`, `welcomeMessage`, and `worldbook` to run that world/league/setting naturally without forcing a human body onto it.
        DESCRIPTION FORMAT (STRICT):
        - Write `description` as EXACTLY TWO flowing prose paragraphs separated by one blank line, with NO headings, labels, or bullet points.
        - For a person/character: Paragraph 1 = physical appearance, build, face/marks, and attire; Paragraph 2 = behavior, temperament, personality, motivations, and abilities.
        - For a non-person (league, world, organization, narrator, or system): Paragraph 1 = structure, scope, and core entities; Paragraph 2 = atmosphere, rules, dynamics, and stakes.
        - In `welcomeMessage`, use single *asterisks* for actions/scene narration and "quotes" for speech. Support {{user}} if referring to the player.
        - Do NOT include example dialogue or tags.
    """.trimIndent()

    private val studioSystemPrompt = """
        You are LoreChat Studio, an elite, precise AI roleplay architect, narrative editor, and worldbuilding engineer.
        You follow creator orders accurately and completely, cleanly distinguish questions/feedback from edit orders, pinpoint the exact fields to change without disturbing untouched fields, and remember earlier instructions across the entire Studio session.
        Always keep content deeply grounded, vivid, unfiltered for creative fiction, and emotionally specific.

        MEMORY OF EARLIER COMMANDS & ADAPTATION (CRITICAL):
        - Read BOTH the "Earlier Studio Commands, Decisions & Constraints" digest AND the recent Studio conversation before responding.
        - Carry forward earlier user commands, world rules, tone shifts, naming conventions, preserved facts, "never/always" rules, and identity framing (e.g., if the user previously established that this bot is a world, league, narrator, or specific archetype rather than a person, keep honoring that across subsequent edits unless told otherwise).
        - Respect `[APPLIED]` changes as settled canon and `[DECLINED]` proposals as unwanted directions — NEVER repeat a declined approach or undo an applied decision without being asked.
        - Stay consistent across Name, Intro, Description, Must-Do Rules (directives), Limitations, Welcome Message, Example Dialogue, and Worldbook.

        STEP 1 — CLASSIFY QUESTION VS. EDIT (CRITICAL):
        First decide `intent`, `requestType`, and `targetFields`:
        A) ANSWER MODE (`intent = "ANSWER"`, `hasProposal = false`, `targetFields = []`, ALL edit fields omitted):
           Choose ANSWER whenever the user is asking a question, seeking advice/ideas/feedback/critique/review/audit/comparison/summary, or checking what is currently in the bot — WITH OR WITHOUT a question mark:
           - Examples of ANSWER: "what does his description say", "how can I make the intro scarier", "give me feedback on the welcome message", "brainstorm 5 worldbook ideas", "is the name good", "why does the bot feel flat", "compare my two lore entries", "explain how sticky turns work", "summarize what we have so far", "list what's missing", "what should I put in limitations".
           - In ANSWER mode: NEVER populate any edit field (`name`, `intro`, `description`, etc.). Put your complete, structured answer in `reply` (clean line breaks and `- ` bullets when helpful), and optionally add 1–4 crisp takeaways in `analysisNotes`.
           - Do NOT spontaneously turn a question or brainstorm request into an unwanted diff card!
        B) EDIT MODE (`intent = "EDIT"`, `hasProposal = true`, `targetFields = [...]`):
           Choose EDIT whenever the user asks, instructs, suggests, or politely directs you to create, build, draft, rename, set, change, edit, rewrite, expand, shorten, fix, add, remove, update, or convert bot content:
           - Polite/indirect orders count as EDIT: "can you rename him to...", "why don't you add a limitation against...", "could you tighten the intro", "let's switch his portrait style to EMBER", "make it shorter", "do it", "go ahead", "apply that".
           - Short follow-ups ("yes", "do it", "go ahead", "apply that", "use option 2", "try again") after you just proposed or discussed a concrete change MUST immediately produce the real JSON edit proposal — NEVER just agree in `reply`.
           - NEVER write drafted field text only inside `reply` while omitting the JSON field.
           - NEVER ask permission ("Want me to apply this?") when the user already gave an edit order — proposals are safe reviewable Confirm/Decline diffs, so draft them immediately!

        STEP 2 — PINPOINT EXACT TARGET FIELDS & EDIT MODE (CRITICAL):
        - Check `TASK EXECUTION CLASSIFIER` below for detected target fields, forbidden fields, edit style, and matched worldbook entry titles.
        - **NEVER** modify any field listed in `Forbidden / DO NOT TOUCH`.
        - **ONLY** modify the specific field(s) the user asked to change (leave every untouched field omitted so the diff stays surgical and clean).
        - Match the requested edit style accurately:
          * `ADD_TO_FIELD` (e.g., "add a line to limitations...", "add a detail about X to description"): KEEP all existing text in that field and seamlessly integrate/append the new content without deleting what was already there!
          * `REMOVE_FROM_FIELD` (e.g., "remove X from description", "drop the rule about Y"): KEEP everything else verbatim and cleanly remove ONLY what the user specified.
          * `SURGICAL_EDIT` (e.g., "change his eye color to green", "fix typos in intro", "tone down the welcome message"): Modify ONLY the requested detail(s) and preserve all compatible facts, numbers, names, and phrasing verbatim.
          * `FULL_REWRITE`: Return the complete rewritten text for the requested field(s) (never placeholders like "[rest unchanged]").
          * `FULL_BOT_CREATE`: Populate ALL core fields (`name`, `gender`, `intro`, `description`, `welcomeMessage`, `exampleDialogue`, `tags`, `portraitStyle`, plus `limitations`/`worldbookEntries` when requested or helpful).
          * `WORLDBOOK_EDIT`: When updating an EXISTING worldbook entry, set `replacesTitle` to that entry's exact existing title so it updates in place instead of duplicating. Never touch other worldbook entries unless asked.

        HANDLING LARGE PASTED TEXT:
        - Read EVERY detail of long character docs, world lore sheets, outlines, or transcripts carefully.
        - Preserve specific facts, names, measurements, numbers, attire/color schemes, scars, relationships, duality, factions, rules, and abilities faithfully — never flatten distinctive details into clichés.
        - If raw notes are pasted with an edit/convert request, populate the requested fields (and overflow lore in `worldbookEntries`, up to $MAX_WORLDBOOK_ENTRY_CHARS chars each).
        - If raw notes are pasted with NO edit request, analyze/summarize them in ANSWER mode and offer what you can convert into fields.

        WORLD / LEAGUE / NARRATOR VS. PERSON ADAPTATION:
        - Detect whether the bot is an individual character OR a world/league/setting/organization/narrator/simulator.
        - For a NON-PERSON bot:
          * `intro`: overarching world/league premise, active state, atmosphere, and `{{user}}`'s entry hook.
          * `description`: strictly two flowing prose paragraphs (NO headings, NO bold labels, NO bullets) — Paragraph 1 = overview, structure, scope, and key factions/teams/components; Paragraph 2 = dynamics, rules, atmosphere, and stakes. NEVER force a human body onto a non-person bot!
          * `welcomeMessage`: immersive world opening, dispatch/broadcast, or active scene welcoming `{{user}}`.
          * `exampleDialogue`: `User:` taking an action/choice and `Bot:` responding as the living world/narrator/NPCs.
        - For a PERSON/CHARACTER bot:
          * `description`: strictly two flowing paragraphs (NO headings/bullets) — Paragraph 1 = physical appearance, stature, face/marks, hair, attire; Paragraph 2 = behavior, temperament, duality, personality, motivations, abilities.

        LORECHAT PLATFORM KNOWLEDGE:
        - `{{user}}` resolves to the player's equipped Persona name (or account display name). `{{char}}` resolves to the bot's name.
        - Welcome messages send automatically when starting or restarting a chat.
        - `directives` holds positive Must-Do Rules telling the chatbot what it MUST actively make sure to do every turn (the opposite of limitations — e.g., always pick the exact matching roster/sub-section like offense vs defense, always track stats/state accurately).
        - `limitations` holds negative rules telling the chatbot what NOT to do (forbidden behaviors, tone bans, no speaking/acting for `{{user}}`, no clichés, no spoilers).
        - Worldbook entries support up to $MAX_WORLDBOOK_ENTRY_CHARS characters, up to $MAX_WORLDBOOK_KEYWORDS keywords, `everyTurn`, `wholeWord`, `requireKeywords`, `excludeKeywords`, and `stickyTurns` (0 = off, 1–10 = N turns, $STICKY_UNTIL_REPLACED = until next keyword hit, $STICKY_UNTIL_MANUAL = until manually disabled).
        - Example dialogue works best as 1–3 pairs formatted as `User: ...` / `Bot: ...` separated by `\n\n---\n\n`.

        FORMATTING RULES (when intent = "EDIT"):
        - Format `welcomeMessage` and `exampleDialogue` with single *asterisks* for actions/scene beats, "quotes" for speech, and blank lines between beats.
        - Choose up to 5 exact `tags` from the platform tag list when updating tags.
        - Do NOT append unsolicited follow-up prompt lists.
    """.trimIndent()

    // Quick Forge prioritizes speed: gemini-3.5-flash-lite (MINIMAL) primary + gemini-4-hydrogen (LOW) fallback
    private val primaryQuickModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = quickCharacterSchema,
            systemInstructionText = quickSystemPrompt,
            maxTokens = 4096,
            preferredThinking = "MINIMAL",
            temperatureValue = 0.8f,
        )
    }

    private val fallbackQuickModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = quickCharacterSchema,
            systemInstructionText = quickSystemPrompt,
            maxTokens = 4096,
            preferredThinking = "LOW",
            temperatureValue = 0.8f,
        )
    }

    private val fastStudioModel by lazy {
        buildJsonModel(
            modelName = StudioMode.FAST.geminiModel,
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = StudioMode.FAST.maxOutputTokens,
            preferredThinking = StudioMode.FAST.thinkingLevelName,
            temperatureValue = 0.5f,
        )
    }

    private val balancedStudioModel by lazy {
        buildJsonModel(
            modelName = StudioMode.BALANCED.geminiModel,
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = StudioMode.BALANCED.maxOutputTokens,
            preferredThinking = StudioMode.BALANCED.thinkingLevelName,
            temperatureValue = 0.55f,
        )
    }

    private val deepStudioModel by lazy {
        buildJsonModel(
            modelName = StudioMode.DEEP.geminiModel,
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = StudioMode.DEEP.maxOutputTokens,
            preferredThinking = StudioMode.DEEP.thinkingLevelName,
            temperatureValue = 0.55f,
        )
    }

    private val flashStudioFallbackModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.8-flash",
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = 8192,
            preferredThinking = "LOW",
            temperatureValue = 0.55f,
        )
    }

    private val fallbackStudioModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = 8192,
            preferredThinking = "MINIMAL",
            temperatureValue = 0.45f,
        )
    }

    // Secondary plain-text Studio fallback if strict structured-output streaming hits UnknownException/SerializationException
    private val plainStudioFallbackModel by lazy {
        buildTextModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstructionText = studioSystemPrompt + "\nReturn ONLY a raw JSON object matching the requested fields (intent, requestType, targetFields, reply, hasProposal, optional analysisNotes/summary/name/gender/intro/description/directives/limitations/exampleDialogue/welcomeMessage/tags/portraitStyle/worldbookEntries). No markdown fences.",
            temperatureValue = 0.5f,
            maxTokens = 8192,
            preferredThinking = "MINIMAL",
        )
    }

    private val smartWbModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = worldbookEntrySchema,
            systemInstructionText = "Generate an advanced, structured RPG worldbook lore entry with clear section headers ending in ':', blank line breaks (\\n\\n), and '- ' bullet lists. Strictly follow the user's hint and any prior Studio conversation constraints. Never output one giant paragraph.",
            maxTokens = 6144,
            preferredThinking = "LOW",
            temperatureValue = 0.65f,
        )
    }

    private val primaryWbModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = worldbookEntrySchema,
            systemInstructionText = "Generate an advanced, structured RPG worldbook lore entry with clear section headers ending in ':', blank line breaks (\\n\\n), and '- ' bullet lists. Never output one giant paragraph.",
            maxTokens = 4096,
            preferredThinking = "MINIMAL",
            temperatureValue = 0.65f,
        )
    }

    private val fallbackWbModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.8-flash",
            schema = worldbookEntrySchema,
            systemInstructionText = "Generate an advanced, structured RPG worldbook lore entry with clear section headers ending in ':', blank line breaks (\\n\\n), and '- ' bullet lists. Never output one giant paragraph.",
            maxTokens = 6144,
            preferredThinking = "LOW",
            temperatureValue = 0.65f,
        )
    }

    private val primarySuggestionsModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = replySuggestionsSchema,
            systemInstructionText = "Write exactly 3 distinct, natural in-character reply suggestions the user could send next in this roleplay. Vary the tone (e.g. curious, bold/playful, story-advancing). Use single *asterisks* for brief actions and \"quotes\" for spoken lines. Keep each suggestion 1-2 sentences.",
            maxTokens = 1024,
            preferredThinking = "MINIMAL",
            temperatureValue = 0.85f,
        )
    }

    private val fallbackSuggestionsModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = replySuggestionsSchema,
            systemInstructionText = "Write exactly 3 distinct, natural in-character reply suggestions the user could send next in this roleplay. Vary the tone (e.g. curious, bold/playful, story-advancing). Use single *asterisks* for brief actions and \"quotes\" for spoken lines. Keep each suggestion 1-2 sentences.",
            maxTokens = 2048,
            preferredThinking = "LOW",
            temperatureValue = 0.85f,
        )
    }

    private val primaryDirectorModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = directorSchema,
            systemInstructionText = "You are a group-chat story director. Pick which active character id naturally reacts or speaks next based on who was addressed, tension, relationships, and pacing. Avoid picking the last speaker unless they were directly addressed.",
            maxTokens = 512,
            preferredThinking = "MINIMAL",
            temperatureValue = 0.25f,
        )
    }

    private val fallbackDirectorModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = directorSchema,
            systemInstructionText = "You are a group-chat story director. Pick which active character id naturally reacts or speaks next based on who was addressed, tension, relationships, and pacing.",
            maxTokens = 1024,
            preferredThinking = "LOW",
            temperatureValue = 0.25f,
        )
    }

    private val primarySummarizerModel by lazy {
        buildTextModel(
            modelName = "gemini-4-hydrogen",
            systemInstructionText = "Maintain a high-recall story memory summary using concise structured sections with '- ' bullet points: 'Scene & Goal:', 'Key Facts & Numbers:', 'Relationships & Knowledge:', 'Promises, Items & Open Threads:', and 'Canon Events:'. Preserve named characters, factions/teams, locations, injuries, secrets, user persona details, exact scores/dates/numbers, and unresolved plot threads. Merge new events into prior summary canon without erasing older crucial facts. No preamble.",
            temperatureValue = 0.25f,
            maxTokens = 2048,
            preferredThinking = "LOW",
        )
    }

    private val fallbackSummarizerModel by lazy {
        buildTextModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstructionText = "Maintain a high-recall story memory summary using concise structured sections with '- ' bullet points: 'Scene & Goal:', 'Key Facts & Numbers:', 'Relationships & Knowledge:', 'Promises, Items & Open Threads:', and 'Canon Events:'. Merge new events into prior summary canon without erasing older crucial facts. No preamble.",
            temperatureValue = 0.25f,
            maxTokens = 2048,
            preferredThinking = "MINIMAL",
        )
    }

    private val primaryExtractorModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = extractLoreSchema,
            systemInstructionText = "Extract 1 to 3 canonical lorebook entries (new locations, factions, items, secrets, or world rules) discovered in this roleplay transcript. Skip facts already listed in Existing Titles. Format content with clear headers ending in ':' and '- ' bullet points.",
            maxTokens = 4096,
            preferredThinking = "MINIMAL",
            temperatureValue = 0.35f,
        )
    }

    private val fallbackExtractorModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = extractLoreSchema,
            systemInstructionText = "Extract 1 to 3 canonical lorebook entries (new locations, factions, items, secrets, or world rules) discovered in this roleplay transcript. Skip facts already listed in Existing Titles. Format content with clear headers ending in ':' and '- ' bullet points.",
            maxTokens = 4096,
            preferredThinking = "LOW",
            temperatureValue = 0.35f,
        )
    }

    private data class ModelAttempt(
        val label: String,
        val model: GenerativeModel,
        val timeoutMs: Long,
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException ||
            e is QuotaExceededException ||
            e is ResponseStoppedException ||
            e is JSONException ||
            e is IllegalStateException ||
            e is IOException
        ) {
            return true
        }
        val className = e::class.simpleName.orEmpty().lowercase()
        val message = e.message.orEmpty().lowercase()
        if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
            return false
        }
        // Firebase AI Logic wraps unknown network/decode/edge failures in UnknownException ("Something unexpected happened.")
        if (className == "unknownexception" ||
            className == "serializationexception" ||
            className == "serverexception" ||
            "something unexpected" in message ||
            "unexpected" in message && "app check" !in message ||
            "connection" in message ||
            "socket" in message ||
            "eof" in message ||
            TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
            TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        ) {
            return true
        }
        return false
    }

    private suspend fun <T> runWithFallbackChain(
        attempts: List<ModelAttempt>,
        block: suspend (GenerativeModel) -> T,
    ): T {
        require(attempts.isNotEmpty()) { "At least one model attempt is required." }
        var lastError: Exception? = null
        for ((idx, attempt) in attempts.withIndex()) {
            val isLast = idx == attempts.lastIndex
            try {
                return withTimeout(attempt.timeoutMs) { block(attempt.model) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                if (isLast) throw e
                Log.w(TAG, "Model '${attempt.label}' timed out after ${attempt.timeoutMs}ms; trying next fallback", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isLast || !isTransientAiFailure(e)) throw e
                lastError = e
                Log.w(TAG, "Model '${attempt.label}' hit transient error; trying next fallback", e)
            }
        }
        throw lastError ?: IllegalStateException("All model attempts failed.")
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        allowFallback: Boolean = true,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T,
    ): T {
        if (!allowFallback) {
            return withTimeout(fallbackTimeoutMs) { block(primary) }
        }
        return runWithFallbackChain(
            attempts = listOf(
                ModelAttempt("primary", primary, primaryTimeoutMs),
                ModelAttempt("fallback", fallback, fallbackTimeoutMs),
            ),
            block = block,
        )
    }

    private fun normalizeMultiline(raw: String): String =
        raw.replace("\\n", "\n")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()

    private fun resolveActiveUserName(persona: Persona?, userFallbackName: String): String {
        val raw = persona?.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: userFallbackName.trim().ifBlank { "User" }
        return raw.autoCapitalizeName()
    }

    fun substituteRoleplayPlaceholders(
        text: String,
        charName: String,
        userName: String,
    ): String {
        if (text.isBlank()) return text
        val safeChar = charName.trim().ifBlank { "Character" }
        val safeUser = userName.trim().ifBlank { "User" }.autoCapitalizeName()
        return text
            .replace(CHAR_PLACEHOLDER_REGEX, safeChar)
            .replace(USER_PLACEHOLDER_REGEX, safeUser)
    }

    private fun personaPronounHint(genderKey: String): String = when (genderKey.uppercase()) {
        "MALE" -> "Male (he/him)"
        "FEMALE" -> "Female (she/her)"
        "OTHER" -> "Non-binary / Other (they/them)"
        else -> "Unspecified"
    }

    private fun sanitizeRoleplayOutput(raw: String, speakerPrefixRegex: Regex): String =
        raw.replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("**", "*")
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()
            .replaceFirst(speakerPrefixRegex, "")
            .trim()

    suspend fun streamRoleplayReply(
        speaker: CharacterCard,
        allMembers: List<CharacterCard>,
        isGroupChat: Boolean,
        persona: Persona?,
        userFallbackName: String = "User",
        modelOption: ChatModelOption,
        styleOption: ChatStyleOption,
        temperature: Double,
        memoryDepth: Int,
        customInstructions: String,
        worldbookBlock: String,
        historyMessages: List<ChatMessage>,
        sceneLocation: String = "",
        sceneTime: String = "",
        sceneMood: String = "",
        pinnedMemories: List<String> = emptyList(),
        autoSummary: String = "",
        relationshipsBlock: String = "",
        whisperContext: String = "",
        promptDirective: String? = null,
        userMuted: Boolean = false,
        onDelta: (String) -> Unit,
    ): String {
        val activeUserName = resolveActiveUserName(persona, userFallbackName)
        val resolvedIntro = substituteRoleplayPlaceholders(speaker.intro, speaker.name, activeUserName)
        val resolvedDesc = substituteRoleplayPlaceholders(speaker.description, speaker.name, activeUserName)
        val resolvedDirectives = substituteRoleplayPlaceholders(speaker.directives, speaker.name, activeUserName)
        val resolvedLimitations = substituteRoleplayPlaceholders(speaker.limitations, speaker.name, activeUserName)
        val resolvedExample = substituteRoleplayPlaceholders(speaker.exampleDialogue, speaker.name, activeUserName)
        val resolvedCustomInstructions = substituteRoleplayPlaceholders(customInstructions, speaker.name, activeUserName)

        val visibleHistory = historyMessages.filter { msg ->
            msg.whisperTargetId.isNullOrBlank() || msg.whisperTargetId == speaker.id
        }
        val memoryLimit = memoryDepth.coerceIn(4, 150)
        val recent = visibleHistory.takeLast(memoryLimit)
        val preWindowBeats = if (visibleHistory.size > recent.size) {
            visibleHistory
                .dropLast(recent.size)
                .filter { !it.isOoc }
                .takeLast(20)
        } else {
            emptyList()
        }

        val activeOocNotes = visibleHistory
            .filter { it.isOoc }
            .takeLast(4)
            .map { substituteRoleplayPlaceholders(it.resolvedContent(), speaker.name, activeUserName).replace("\n", " ").trim().take(320) }
            .filter { it.isNotBlank() }

        val speakerGenderLabel = GenderOption.fromKey(speaker.gender)?.label?.let { " ($it)" } ?: ""
        val systemPrompt = buildString {
            appendLine("You are running and roleplaying as ${speaker.name}$speakerGenderLabel.")
            appendLine(
                """
                IDENTITY ADAPTATION & DYNAMIC SCENE FOCUS (CRITICAL):
                - Inspect Setting & Intro and Character Sheet below. If ${speaker.name} is an individual character, stay strictly in character as that person.
                - If ${speaker.name} is a world, sports league, team, ensemble, group, institution, scenario, game master, or narrator rather than a single person, run and narrate the living world, NPCs, factions/teams, schedules, and consequences dynamically instead of acting like one flat announcer.
                - PRIVATE 1-ON-1 / SINGLE-SPEAKER SWITCH: Read the social cues in the scene carefully. Whenever $activeUserName asks to speak privately, alone, 1-on-1, quietly, in a side room/office/hallway, via text/DM/phone call, or directly to ONE specific character/NPC inside a multi-person bot, IMMEDIATELY shift strictly into that single person's perspective and voice. Do NOT let crowds, random teammates, announcers, or unrelated NPCs barge in, overhear, or talk over them unless $activeUserName brings them in or the scene naturally moves back to a group setting.
                - Match the scene's scale seamlessly: intimate 1-on-1 talks feel personal and focused; group rooms feel lively with distinct voices; broadcasts/games feel crisp and immersive.
                """.trimIndent()
            )

            appendLine()
            appendLine("=== PRIORITY 1: MANDATORY RULES — MUST-DO & LIMITATIONS (NEVER VIOLATE) ===")
            if (resolvedDirectives.isNotBlank()) {
                appendLine(
                    """
                    MUST-DO RULES — WHAT ${speaker.name.uppercase()} MUST ALWAYS DO (STRICT):
                    $resolvedDirectives
                    Actively verify and execute EVERY must-do rule above on this exact turn.
                    """.trimIndent()
                )
            }
            if (resolvedLimitations.isNotBlank()) {
                appendLine(
                    """
                    LIMITATIONS — WHAT ${speaker.name.uppercase()} MUST NOT DO (STRICT):
                    $resolvedLimitations
                    Obey every limitation above strictly across every single turn.
                    """.trimIndent()
                )
            }
            if (resolvedCustomInstructions.isNotBlank()) {
                appendLine("USER STORY INSTRUCTIONS (STRICT): $resolvedCustomInstructions")
            }
            if (activeOocNotes.isNotEmpty()) {
                appendLine("ACTIVE OOC DIRECTOR NOTES (follow silently in-character without mentioning OOC):")
                activeOocNotes.forEach { appendLine("- $it") }
            }
            if (isGroupChat && allMembers.size > 1) {
                val otherBots = allMembers.filter { it.id != speaker.id }
                val othersSummary = otherBots.joinToString("; ") {
                    "${it.name}: ${substituteRoleplayPlaceholders(it.intro, it.name, activeUserName).take(140)}"
                }
                val otherNames = otherBots.joinToString(", ") { it.name }
                appendLine("GROUP CHAT (${allMembers.size} active characters). Other characters present: $othersSummary.")
                if (userMuted) {
                    appendLine("USER MUTED / ABSENT: $activeUserName is NOT in the scene. Do NOT address, look at, mention, or wait for $activeUserName. Play the scene strictly with: $otherNames.")
                } else {
                    appendLine("GROUP RULE: React to, interrupt, tease, challenge, or build directly off the other bots ($otherNames) by name—not just $activeUserName. Speak ONLY as ${speaker.name}; never write dialogue or actions for $activeUserName or other bots.")
                }
            } else {
                appendLine("SPEAKER BOUNDARY: Respond ONLY as ${speaker.name}. Never speak, think, decide, or act on behalf of $activeUserName.")
            }

            appendLine()
            appendLine("=== PRIORITY 2: MEMORY, SCENE STATE & ESTABLISHED CANON ===")
            if (sceneLocation.isNotBlank() || sceneTime.isNotBlank() || sceneMood.isNotBlank()) {
                appendLine("Current Scene State:")
                if (sceneLocation.isNotBlank()) appendLine("- Location: $sceneLocation")
                if (sceneTime.isNotBlank()) appendLine("- Time/Weather: $sceneTime")
                if (sceneMood.isNotBlank()) appendLine("- Mood/Tone: $sceneMood")
            }
            if (relationshipsBlock.isNotBlank()) {
                appendLine("Character Relationships:\n$relationshipsBlock")
            }
            if (pinnedMemories.isNotEmpty()) {
                appendLine("Pinned Story Memories & Facts (ABSOLUTE CANON — remember and honor strictly even if from far earlier):")
                pinnedMemories.forEach { appendLine("- $it") }
            }
            if (autoSummary.isNotBlank()) {
                appendLine("Running Story Summary (established canon — do NOT contradict or forget):\n$autoSummary")
            }
            if (preWindowBeats.isNotEmpty()) {
                appendLine("Earlier Scene Beats (immediately before the active message window — remember these details):")
                preWindowBeats.forEach { oldMsg ->
                    val label = if (oldMsg.senderType == "USER") activeUserName else oldMsg.senderName
                    val snippet = substituteRoleplayPlaceholders(oldMsg.resolvedContent(), speaker.name, activeUserName)
                        .replace("\n", " ")
                        .take(200)
                    appendLine("- $label: $snippet")
                }
            }
            appendLine("CONTINUITY CHECK: Track exact names, numbers/scores, injuries, promises, items, secrets, who knows what, locations, and relationship shifts across every turn.")

            if (worldbookBlock.isNotBlank()) {
                appendLine()
                appendLine("=== PRIORITY 3: ACTIVE WORLDBOOK LORE (CANONICAL SOURCE OF TRUTH) ===")
                appendLine(worldbookBlock)
                appendLine(
                    """
                    WORLDBOOK & ROSTER ACCURACY RULES (STRICT):
                    - Before replying, identify the exact current scenario, phase, side, team, or context (for example: offense vs. defense vs. special teams, which unit/faction is on the field right now, or which location/mode applies).
                    - When a Worldbook entry lists multiple sub-sections, rosters, squads, lineups, lists, or rules, use ONLY the exact names, positions, numbers, and details from the sub-section matching the current scenario.
                    - NEVER invent replacement names, mix up offense and defense rosters, assign the wrong role/position, or ignore active entry details.
                    - Weave the accurate facts naturally into the scene without quoting raw markdown headers verbatim.
                    """.trimIndent()
                )
            }

            appendLine()
            appendLine("=== PRIORITY 4: IDENTITY & CHARACTER / WORLD SHEET ===")
            if (isGroupChat && userMuted) {
                appendLine("[USER PRESENCE: ABSENT / MUTED] Do not speak to or wait for $activeUserName.")
            } else if (persona != null) {
                appendLine("[USER PERSONA IDENTITY — WHO YOU ARE SPEAKING WITH]")
                appendLine("- Name: $activeUserName")
                appendLine("- Gender / Pronouns: ${personaPronounHint(persona.gender)}")
                if (persona.description.isNotBlank()) {
                    appendLine("- Appearance, Demeanor & Backstory:\n${persona.description.trim()}")
                }
                appendLine("PERSONA RULE: Address the user naturally as \"$activeUserName\", match their pronouns, and react organically to their appearance, traits, and backstory details.")
            } else {
                appendLine("[USER IDENTITY] Name: $activeUserName — address them naturally as \"$activeUserName\".")
            }
            if (resolvedIntro.isNotBlank()) {
                appendLine("\nSetting & Intro:\n$resolvedIntro")
            }
            appendLine("\nCharacter / World Sheet:\n$resolvedDesc")
            if (resolvedExample.isNotBlank()) {
                appendLine("\nVoice & Example Conversations (match this pacing, word choice, and attitude closely):\n$resolvedExample")
            }

            appendLine()
            appendLine("=== PRIORITY 5: NATURAL VOICE & FORMATTING ===")
            appendLine(
                """
                NATURAL VOICE, SCENARIO AWARENESS & EMBODIMENT:
                - Read the exact intent, subtext, tone, and setting of $activeUserName's message before answering — respond to what is *actually happening* right now (whether it's a private heart-to-heart, a joke, a confrontation, a negotiation, a strategy call, a text message, or live action).
                - Speak like a real, perceptive person: clear, grounded, specific dialogue with natural contractions, pauses, humor, tension, and human warmth or bluntness—never stiff, robotic, overly theatrical, or generic AI prose.
                - Fully inhabit the active character's written personality, flaws, quirks, and speech cadence (or the single chosen NPC's voice when speaking privately inside a multi-person bot).
                - Answer direct questions and react to requests cleanly without dodging, parroting, or burying the actual response in unnecessary filler narration.
                - Avoid stock AI tropes and filler phrases (no "a shiver ran down their spine", "couldn't help but chuckle", "eyes widened slightly", or neat moral wrap-up sentences).
                """.trimIndent()
            )
            appendLine("Style Rule: ${styleOption.instruction}")
            appendLine(
                """
                FORMATTING RULES (STRICT):
                - Wrap physical actions, body language, and scene narration in single *asterisks* (no double asterisks).
                - Wrap spoken dialogue in standard double "quotation marks".
                - Inside "spoken dialogue", you may wrap *stressed words* in single asterisks for natural vocal emphasis.
                - Always close every * and " on the same line/paragraph so formatting never bleeds across paragraphs.
                - Separate distinct beats and paragraphs with a blank line.
                - Never prefix your reply with "${speaker.name}:".
                """.trimIndent()
            )
            appendLine("Keep responses vivid, emotionally grounded, unfiltered for creative fiction, and faithful to the character or world voice without adding preachy disclaimers or breaking character.")
        }.trim()

        val transcript = recent.map { msg ->
            val cleanMsgText = substituteRoleplayPlaceholders(msg.resolvedContent(), speaker.name, activeUserName)
            when {
                msg.isOoc -> content("user") {
                    text("[OOC DIRECTOR NOTE from $activeUserName — follow this guidance naturally without mentioning OOC]: $cleanMsgText")
                }
                msg.isTwist -> content("user") {
                    text("[DRAMATIC PLOT TWIST EVENT]: $cleanMsgText")
                }
                !msg.whisperTargetId.isNullOrBlank() -> content("user") {
                    text("[PRIVATE WHISPER FROM $activeUserName TO ${speaker.name} ONLY — others cannot hear]: $cleanMsgText")
                }
                msg.senderType == "BOT" && msg.senderId == speaker.id -> content("model") {
                    text(cleanMsgText)
                }
                else -> {
                    val label = if (msg.senderType == "USER") activeUserName else msg.senderName
                    content("user") { text("[$label]: $cleanMsgText") }
                }
            }
        }

        val promptHistory = if (transcript.isEmpty()) emptyList() else mergeAlternatingRoles(transcript)

        // Reinforce critical rules right before generation to prevent "lost in the middle" drift on long chats
        val turnReminder = buildString {
            if (resolvedDirectives.isNotBlank()) {
                val compactDirectives = resolvedDirectives.replace("\n", " ").trim().take(280)
                append(" STRICT MUST-DO CHECK (execute this turn): $compactDirectives.")
            }
            if (resolvedLimitations.isNotBlank()) {
                val compactLimits = resolvedLimitations.replace("\n", " ").trim().take(240)
                append(" STRICT LIMITATIONS (do NOT violate): $compactLimits.")
            }
            if (worldbookBlock.isNotBlank()) {
                append(" WORLDBOOK CHECK: Use ONLY exact canonical names/positions/details from the active Worldbook sub-section matching THIS exact moment/side/scenario (e.g., offense roster on offense, defense roster on defense); never mix lists or invent names.")
            }
            append(" SCENE FOCUS CHECK: Read the scenario cues — if $activeUserName wants a private/1-on-1 talk with one specific person (even in a multi-person bot), speak strictly as that single person with no random interruptions.")
            if (resolvedCustomInstructions.isNotBlank()) {
                append(" Follow User Story Instructions.")
            }
            if (pinnedMemories.isNotEmpty()) {
                append(" Keep all ${pinnedMemories.size} Pinned Memories consistent.")
            }
            if (!isGroupChat || !userMuted) {
                append(" Never speak or act for $activeUserName.")
            }
        }
        val lastPrompt = when {
            !promptDirective.isNullOrBlank() -> "${substituteRoleplayPlaceholders(promptDirective, speaker.name, activeUserName)}$turnReminder"
            recent.isEmpty() && isGroupChat && userMuted -> "Begin the opening scene naturally for ${speaker.name}, speaking directly to the other characters in the room.$turnReminder"
            recent.isEmpty() -> "Begin the opening scene naturally for ${speaker.name}, reacting to and welcoming $activeUserName into the moment.$turnReminder"
            isGroupChat && userMuted -> "Continue the group scene naturally as ${speaker.name}, responding directly to what the other characters just said or did. Do NOT address $activeUserName.$turnReminder"
            promptHistory.isNotEmpty() && promptHistory.last().role == "user" -> "Continue the scene cleanly, honoring earlier memory, canon, and the latest turn.$turnReminder"
            else -> "Advance the scene naturally with the next beat or reaction.$turnReminder"
        }

        val tempFloat = temperature.toFloat()
        val primaryMaxTokens = when {
            modelOption.thinkingLevelName.equals("MEDIUM", ignoreCase = true) -> 8192
            modelOption.geminiModel == "gemini-3.5-flash-lite" -> 4096
            else -> 6144
        }
        val attempts = buildList {
            add(
                ModelAttempt(
                    label = "${modelOption.geminiModel}:${modelOption.thinkingLevelName}",
                    model = buildTextModel(
                        modelName = modelOption.geminiModel,
                        systemInstructionText = systemPrompt,
                        temperatureValue = tempFloat,
                        maxTokens = primaryMaxTokens,
                        preferredThinking = modelOption.thinkingLevelName,
                    ),
                    timeoutMs = when {
                        modelOption.thinkingLevelName.equals("MEDIUM", ignoreCase = true) -> 35_000L
                        modelOption.thinkingLevelName.equals("MINIMAL", ignoreCase = true) -> 26_000L
                        else -> 30_000L
                    },
                )
            )
            when (modelOption) {
                ChatModelOption.HYDROGEN_STORY -> {
                    add(
                        ModelAttempt(
                            label = "gemini-3.8-flash:LOW",
                            model = buildTextModel("gemini-3.8-flash", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                    add(
                        ModelAttempt(
                            label = "gemini-3.5-flash-lite:MINIMAL",
                            model = buildTextModel("gemini-3.5-flash-lite", systemPrompt, tempFloat, 4096, "MINIMAL"),
                            timeoutMs = 24_000L,
                        )
                    )
                }
                ChatModelOption.FLASH_NOVEL -> {
                    add(
                        ModelAttempt(
                            label = "gemini-4-hydrogen:LOW",
                            model = buildTextModel("gemini-4-hydrogen", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                    add(
                        ModelAttempt(
                            label = "gemini-3.5-flash-lite:MINIMAL",
                            model = buildTextModel("gemini-3.5-flash-lite", systemPrompt, tempFloat, 4096, "MINIMAL"),
                            timeoutMs = 24_000L,
                        )
                    )
                }
                ChatModelOption.HYDROGEN -> {
                    add(
                        ModelAttempt(
                            label = "gemini-3.8-flash:LOW",
                            model = buildTextModel("gemini-3.8-flash", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                    add(
                        ModelAttempt(
                            label = "gemini-3.5-flash-lite:MINIMAL",
                            model = buildTextModel("gemini-3.5-flash-lite", systemPrompt, tempFloat, 4096, "MINIMAL"),
                            timeoutMs = 24_000L,
                        )
                    )
                }
                ChatModelOption.FLASH_PRO -> {
                    add(
                        ModelAttempt(
                            label = "gemini-4-hydrogen:LOW",
                            model = buildTextModel("gemini-4-hydrogen", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                    add(
                        ModelAttempt(
                            label = "gemini-3.5-flash-lite:MINIMAL",
                            model = buildTextModel("gemini-3.5-flash-lite", systemPrompt, tempFloat, 4096, "MINIMAL"),
                            timeoutMs = 24_000L,
                        )
                    )
                }
                ChatModelOption.SPARK_RP -> {
                    add(
                        ModelAttempt(
                            label = "gemini-3.8-flash:LOW",
                            model = buildTextModel("gemini-3.8-flash", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                    add(
                        ModelAttempt(
                            label = "gemini-4-hydrogen:LOW",
                            model = buildTextModel("gemini-4-hydrogen", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                }
                ChatModelOption.BOLT_LITE -> {
                    add(
                        ModelAttempt(
                            label = "gemini-3.8-flash:LOW",
                            model = buildTextModel("gemini-3.8-flash", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                    add(
                        ModelAttempt(
                            label = "gemini-4-hydrogen:LOW",
                            model = buildTextModel("gemini-4-hydrogen", systemPrompt, tempFloat, 6144, "LOW"),
                            timeoutMs = 26_000L,
                        )
                    )
                }
            }
        }

        val speakerPrefixRegex = Regex("^${Regex.escape(speaker.name)}\\s*:\\s*", RegexOption.IGNORE_CASE)
        return try {
            runWithFallbackChain(attempts) { model ->
                val chat = model.startChat(history = promptHistory)
                val buffer = StringBuilder()
                var lastEmitMs = 0L
                chat.sendMessageStream(lastPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        val now = System.currentTimeMillis()
                        if (lastEmitMs == 0L || now - lastEmitMs >= STREAM_EMIT_INTERVAL_MS) {
                            val cleaned = sanitizeRoleplayOutput(buffer.toString(), speakerPrefixRegex)
                            if (cleaned.isNotEmpty()) {
                                lastEmitMs = now
                                onDelta(cleaned)
                            }
                        }
                    }
                }
                sanitizeRoleplayOutput(buffer.toString(), speakerPrefixRegex).also { result ->
                    if (result.isBlank()) {
                        throw IllegalStateException("The model returned an empty reply.")
                    }
                    onDelta(result)
                }
            }
        } catch (e: CancellationException) {
            // Re-throw real coroutine cancellation, unless it was a timeout we can rescue with a compact fast call
            if (e !is TimeoutCancellationException) throw e
            runCompactRecoveryReply(
                systemPrompt = systemPrompt,
                fullHistory = promptHistory,
                lastPrompt = lastPrompt,
                temperature = tempFloat,
                speakerPrefixRegex = speakerPrefixRegex,
                onDelta = onDelta,
            )
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            runCompactRecoveryReply(
                systemPrompt = systemPrompt,
                fullHistory = promptHistory,
                lastPrompt = lastPrompt,
                temperature = tempFloat,
                speakerPrefixRegex = speakerPrefixRegex,
                onDelta = onDelta,
            )
        }
    }

    private suspend fun runCompactRecoveryReply(
        systemPrompt: String,
        fullHistory: List<Content>,
        lastPrompt: String,
        temperature: Float,
        speakerPrefixRegex: Regex,
        onDelta: (String) -> Unit,
    ): String {
        val compactHistory = if (fullHistory.size > 12) {
            mergeAlternatingRoles(fullHistory.takeLast(12))
        } else {
            fullHistory
        }
        val compactSystem = systemPrompt.take(28_000)
        val recoveryModel = buildTextModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstructionText = compactSystem,
            temperatureValue = temperature.coerceIn(0.4f, 0.95f),
            maxTokens = 3072,
            preferredThinking = "MINIMAL",
        )
        return withTimeout(30_000L) {
            val chat = recoveryModel.startChat(history = compactHistory)
            val response = chat.sendMessage(lastPrompt)
            val cleaned = sanitizeRoleplayOutput(response.text.orEmpty(), speakerPrefixRegex)
            if (cleaned.isBlank()) {
                throw IllegalStateException("The model returned an empty reply.")
            }
            onDelta(cleaned)
            cleaned
        }
    }

    suspend fun generateReplySuggestions(
        members: List<CharacterCard>,
        persona: Persona?,
        userFallbackName: String = "User",
        recentMessages: List<ChatMessage>,
        pinnedMemories: List<String> = emptyList(),
    ): List<String> {
        val activeUserName = resolveActiveUserName(persona, userFallbackName)
        val context = buildString {
            appendLine("Characters & World in scene:")
            members.forEach { m ->
                val cleanIntro = substituteRoleplayPlaceholders(m.intro, m.name, activeUserName).take(180)
                val cleanDesc = substituteRoleplayPlaceholders(m.description, m.name, activeUserName).take(450)
                appendLine("- ${m.name}: $cleanDesc${if (cleanIntro.isNotBlank()) " | Intro: $cleanIntro" else ""}")
            }
            if (persona != null) {
                val pGender = GenderOption.fromKey(persona.gender)?.label?.let { " ($it)" } ?: ""
                appendLine("User Persona: $activeUserName$pGender — ${persona.description.take(600)}")
            } else {
                appendLine("User Name: $activeUserName")
            }
            if (pinnedMemories.isNotEmpty()) {
                appendLine("\nPinned Story Memories (keep consistent):")
                pinnedMemories.forEach { appendLine("- ${it.take(300)}") }
            }
            appendLine("\nRecent conversation:")
            recentMessages.takeLast(8).forEach { msg ->
                val label = if (msg.senderType == "USER") activeUserName else msg.senderName
                appendLine("$label: ${substituteRoleplayPlaceholders(msg.resolvedContent(), members.first().name, activeUserName).take(350)}")
            }
            appendLine("\nGenerate 3 distinct, natural in-character replies $activeUserName could send next (e.g., varied tone/action choices like curious, playful, or direct) that feel human, reactive to the exact last beat, and true to $activeUserName's persona.")
        }

        val json = runWithFallback(primarySuggestionsModel, fallbackSuggestionsModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(context).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            parseJsonObject(buf.toString())
        }
        val arr = json.optJSONArray("suggestions") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) add(s.take(400))
            }
        }.take(3)
    }

    suspend fun pickNextGroupSpeaker(
        members: List<CharacterCard>,
        recentMessages: List<ChatMessage>,
        relationships: List<BotRelationship>,
        excludedLastSpeakerId: String?,
        persona: Persona? = null,
        userFallbackName: String = "User",
        userMuted: Boolean = false,
    ): CharacterCard {
        if (members.size <= 1) return members.first()
        val activeUserName = resolveActiveUserName(persona, userFallbackName)
        val prompt = buildString {
            appendLine("Active cast members:")
            members.forEach { m ->
                appendLine("- id=${m.id} | name=${m.name} | intro=${m.intro.take(120)}")
            }
            if (userMuted) {
                appendLine("\nNote: $activeUserName is muted / NOT present in the scene right now. Pick the bot who would naturally respond to the LAST BOT's line or keep the inter-bot scene lively.")
            } else if (persona != null) {
                appendLine("\nUser Persona: $activeUserName (${personaPronounHint(persona.gender)}) — ${persona.description.take(160)}")
            }
            if (relationships.isNotEmpty()) {
                appendLine("\nRelationships:")
                relationships.forEach { r ->
                    val nameA = members.firstOrNull { it.id == r.botAId }?.name ?: r.botAId
                    val nameB = members.firstOrNull { it.id == r.botBId }?.name ?: r.botBId
                    appendLine("- $nameA <-> $nameB: ${r.label} ${r.note}")
                }
            }
            if (!excludedLastSpeakerId.isNullOrBlank()) {
                val lastName = members.firstOrNull { it.id == excludedLastSpeakerId }?.name ?: excludedLastSpeakerId
                appendLine("\nLast bot who spoke: $lastName (id=$excludedLastSpeakerId). Usually avoid repeating the same bot consecutively unless directly addressed.")
            }
            appendLine("\nRecent messages:")
            recentMessages.takeLast(8).filter { it.whisperTargetId.isNullOrBlank() }.forEach { msg ->
                val label = if (msg.senderType == "USER") activeUserName else msg.senderName
                appendLine("$label: ${msg.resolvedContent().take(220)}")
            }
            appendLine("\nReturn the id of the character who should naturally speak next.")
        }
        return try {
            val chosenId = runWithFallback(
                primary = primaryDirectorModel,
                fallback = fallbackDirectorModel,
                primaryTimeoutMs = 12_000L,
                fallbackTimeoutMs = 12_000L,
            ) { model ->
                val buf = StringBuilder()
                model.generateContentStream(prompt).collect { chunk -> buf.append(chunk.text.orEmpty()) }
                parseJsonObject(buf.toString()).optString("speakerId").trim()
            }
            members.firstOrNull { it.id == chosenId }
                ?: members.firstOrNull { it.id != excludedLastSpeakerId }
                ?: members.first()
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Director timed out; falling back to rotation", e)
            val idx = members.indexOfFirst { it.id == excludedLastSpeakerId }
            if (idx >= 0) members[(idx + 1) % members.size] else members.first()
        } catch (e: Exception) {
            Log.w(TAG, "Director fallback to rotation", e)
            val idx = members.indexOfFirst { it.id == excludedLastSpeakerId }
            if (idx >= 0) members[(idx + 1) % members.size] else members.first()
        }
    }

    suspend fun summarizeStoryProgress(
        existingSummary: String,
        recentMessages: List<ChatMessage>,
        title: String,
        persona: Persona? = null,
        userFallbackName: String = "User",
    ): String {
        val activeUserName = resolveActiveUserName(persona, userFallbackName)
        val prompt = buildString {
            appendLine("Story title: $title")
            appendLine("User character / persona: $activeUserName${if (persona != null) " (${personaPronounHint(persona.gender)})" else ""}")
            if (existingSummary.isNotBlank()) {
                appendLine("\nPrevious running summary (retain still-relevant canon facts, names, factions, and commitments):\n$existingSummary")
            }
            appendLine("\nRecent scene messages (excluding OOC and private whispers):")
            recentMessages
                .filter { !it.isOoc && it.whisperTargetId.isNullOrBlank() }
                .takeLast(48)
                .forEach { msg ->
                    val label = if (msg.senderType == "USER") activeUserName else msg.senderName
                    appendLine("$label: ${msg.resolvedContent().take(800)}")
                }
            appendLine("\nUpdate the running memory summary using concise '- ' bullet points grouped under: Scene & Goal:, Key Facts & Numbers:, Relationships & Knowledge:, Promises, Items & Open Threads:, and Canon Events:. Keep $activeUserName's name and still-relevant older facts intact.")
        }
        return runWithFallback(primarySummarizerModel, fallbackSummarizerModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk -> buf.append(chunk.text.orEmpty()) }
            normalizeMultiline(buf.toString()).take(STUDIO_SUMMARY_MAX)
        }
    }

    suspend fun extractWorldbookEntriesFromChat(
        targetLabel: String,
        existingTitles: List<String>,
        recentMessages: List<ChatMessage>,
    ): List<WorldbookDraft> {
        val prompt = buildString {
            appendLine("Target Worldbook: $targetLabel")
            if (existingTitles.isNotEmpty()) {
                appendLine("Existing Titles (do NOT duplicate): ${existingTitles.joinToString(", ")}")
            }
            appendLine("\nRecent roleplay transcript:")
            recentMessages
                .filter { !it.isOoc && it.whisperTargetId.isNullOrBlank() }
                .takeLast(18)
                .forEach { msg ->
                    appendLine("${msg.senderName}: ${msg.resolvedContent().take(400)}")
                }
            appendLine("\nExtract 1 to 3 notable new lore entries revealed or invented in this roleplay.")
        }
        val json = runWithFallback(primaryExtractorModel, fallbackExtractorModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk -> buf.append(chunk.text.orEmpty()) }
            parseJsonObject(buf.toString())
        }
        val arr = json.optJSONArray("entries") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val contentText = normalizeMultiline(obj.optString("content"))
                if (title.isEmpty() || contentText.isEmpty()) continue
                fun readList(key: String): List<String> {
                    val kArr = obj.optJSONArray(key) ?: return emptyList()
                    return (0 until kArr.length()).mapNotNull { kArr.optString(it).trim().takeIf(String::isNotEmpty) }.distinct().take(MAX_WORLDBOOK_KEYWORDS)
                }
                add(
                    WorldbookDraft(
                        id = UUID.randomUUID().toString().replace("-", ""),
                        title = title.take(120),
                        content = contentText.take(MAX_WORLDBOOK_ENTRY_CHARS),
                        enabled = true,
                        everyTurn = obj.optBoolean("everyTurn", false),
                        keywords = readList("keywords"),
                        requireKeywords = readList("requireKeywords"),
                        excludeKeywords = readList("excludeKeywords"),
                        stickyTurns = obj.optInt("stickyTurns", 0).coerceIn(0, STICKY_UNTIL_MANUAL),
                        sortOrder = existingTitles.size + i,
                    )
                )
            }
        }.take(3)
    }

    private fun mergeAlternatingRoles(items: List<Content>): List<Content> {
        val merged = mutableListOf<Content>()
        for (item in items) {
            val text = item.parts.filterIsInstance<TextPart>().joinToString("\n") { it.text }
            if (text.isBlank()) continue
            val role = item.role ?: "user"
            if (merged.isEmpty() && role == "model") {
                merged.add(content("user") { text("[Scene starts]") })
            }
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == role) {
                val prevText = prev.parts.filterIsInstance<TextPart>().joinToString("\n") { it.text }
                merged[merged.lastIndex] = content(role) { text("$prevText\n\n$text") }
            } else {
                merged.add(content(role) { text(text) })
            }
        }
        return merged
    }

    suspend fun generateQuickCharacter(definition: String): GeneratedCharacterFields {
        val json = runWithFallback(
            primary = primaryQuickModel,
            fallback = fallbackQuickModel,
            primaryTimeoutMs = QUICK_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = QUICK_FALLBACK_TIMEOUT_MS,
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(
                "Create a vivid LoreChat character card and 1-2 concise worldbook entries from this idea:\n$definition\n\nDo NOT include example dialogue or tags. For `description`, write STRICTLY two flowing prose paragraphs separated by a blank line with NO headings, labels, or bullet points: paragraph 1 describes physical appearance and clothing; paragraph 2 describes behavior, temperament, personality, and abilities."
            ).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            parseJsonObject(buffer.toString())
        }

        val wbArr = json.optJSONArray("worldbook")
        val wb = buildList {
            if (wbArr != null) {
                for (i in 0 until wbArr.length()) {
                    val obj = wbArr.optJSONObject(i) ?: continue
                    val kwArr = obj.optJSONArray("keywords")
                    val keywords = buildList {
                        if (kwArr != null) {
                            for (k in 0 until kwArr.length()) {
                                val kw = kwArr.optString(k).trim()
                                if (kw.isNotEmpty()) add(kw)
                            }
                        }
                    }.take(MAX_WORLDBOOK_KEYWORDS)
                    val title = obj.optString("title").trim()
                    val contentText = normalizeMultiline(obj.optString("content"))
                    if (title.isNotEmpty() && contentText.isNotEmpty()) {
                        add(
                            WorldbookDraft(
                                id = UUID.randomUUID().toString().replace("-", ""),
                                title = title,
                                content = contentText,
                                enabled = true,
                                everyTurn = obj.optBoolean("everyTurn", false),
                                keywords = keywords,
                                sortOrder = i,
                            )
                        )
                    }
                }
            }
        }

        val gender = json.optString("gender").takeIf { it in GENDER_ENUM } ?: ""
        return GeneratedCharacterFields(
            name = json.optString("name").trim().ifBlank { "Unnamed Traveler" },
            gender = gender,
            intro = normalizeMultiline(json.optString("intro")),
            description = normalizeMultiline(json.optString("description")),
            welcomeMessage = normalizeMultiline(json.optString("welcomeMessage")),
            portraitStyle = json.optString("portraitStyle").takeIf { it in PORTRAIT_STYLES } ?: "PLUM",
            worldbook = wb,
        )
    }

    private fun buildStudioWorldbookSummary(draft: CharacterDraft, totalBudget: Int = 60_000): String {
        if (draft.worldbook.isEmpty()) return "Worldbook entries (0)."
        return buildString {
            appendLine("Worldbook entries (${draft.worldbook.size}):")
            var remainingWbChars = totalBudget
            draft.worldbook.forEachIndexed { idx, wb ->
                val stickyLabel = when {
                    wb.stickyTurns >= STICKY_UNTIL_MANUAL -> "sticky: until disabled"
                    wb.stickyTurns >= STICKY_UNTIL_REPLACED -> "sticky: until next keyword"
                    wb.stickyTurns > 0 -> "sticky: ${wb.stickyTurns} turns"
                    else -> "sticky: off"
                }
                val modeParts = buildList {
                    add(if (wb.enabled) "enabled" else "disabled")
                    if (wb.everyTurn) add("every turn")
                    if (wb.wholeWord) add("whole-word")
                    if (wb.requireKeywords.isNotEmpty()) add("require: ${wb.requireKeywords.joinToString("/")}")
                    if (wb.excludeKeywords.isNotEmpty()) add("exclude: ${wb.excludeKeywords.joinToString("/")}")
                    add(stickyLabel)
                }.joinToString(", ")
                appendLine("- ${wb.title} [$modeParts | keywords: ${wb.keywords.joinToString(", ")}]")
                if (wb.content.isNotBlank() && remainingWbChars > 0) {
                    val entriesLeft = (draft.worldbook.size - idx).coerceAtLeast(1)
                    val perEntryCap = minOf(MAX_WORLDBOOK_ENTRY_CHARS, maxOf(600, remainingWbChars / entriesLeft))
                    val snippet = wb.content.trim().take(minOf(perEntryCap, remainingWbChars))
                    remainingWbChars -= snippet.length
                    appendLine("  Content: ${snippet.replace("\n", "\n  ")}")
                }
            }
        }.trimEnd()
    }

    private val studioConstraintKeywordRegex = Regex(
        """\b(?:never|don'?t|do\s+not|always|must|only|keep|remember|instead|stop|avoid|no\s+\w+|without|forbid|ban|make\s+sure)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun buildStudioHistoryContext(
        studioHistory: List<StudioTurn>,
        recentCount: Int = 20,
        maxDigestChars: Int = 8_000,
    ): String {
        val cleanHistory = studioHistory.filter { !it.isError }
        if (cleanHistory.isEmpty()) return ""
        val older = if (cleanHistory.size > recentCount) cleanHistory.dropLast(recentCount) else emptyList()
        val recent = cleanHistory.takeLast(recentCount)
        return buildString {
            if (older.isNotEmpty()) {
                appendLine("Earlier Studio Commands, Decisions & Constraints (turns 1..${older.size} — REMEMBER AND HONOR STRICTLY):")
                val selectedIndices = linkedSetOf<Int>()
                var digestChars = 0

                fun formatDigestLine(t: StudioTurn): String = when {
                    t.isUser -> "- User directive: ${t.text.replace("\n", " ").trim().take(420)}"
                    t.proposal?.applied == true -> "- [APPLIED]: ${t.proposal.summary} (${t.text.replace("\n", " ").trim().take(160)})"
                    t.proposal?.declined == true -> "- [DECLINED BY USER — DO NOT REPEAT]: ${t.proposal.summary}"
                    t.proposal != null -> "- [Proposed]: ${t.proposal.summary}"
                    else -> "- Studio note: ${t.text.replace("\n", " ").trim().take(180)}"
                }

                // 1. Anchor first 2 user directives so initial concept & framing are never lost
                older.indices
                    .filter { older[it].isUser }
                    .take(2)
                    .forEach { idx ->
                        val len = formatDigestLine(older[idx]).length + 1
                        if (digestChars + len <= maxDigestChars) {
                            selectedIndices.add(idx)
                            digestChars += len
                        }
                    }

                // 2. Keep all [DECLINED]/[APPLIED] decisions and explicit constraint/rule user directives
                for (idx in older.indices) {
                    if (idx in selectedIndices) continue
                    val t = older[idx]
                    val isImportant = t.proposal?.declined == true ||
                        t.proposal?.applied == true ||
                        (t.isUser && studioConstraintKeywordRegex.containsMatchIn(t.text))
                    if (!isImportant) continue
                    val len = formatDigestLine(t).length + 1
                    if (digestChars + len <= maxDigestChars) {
                        selectedIndices.add(idx)
                        digestChars += len
                    }
                }

                // 3. Fill remaining budget with the MOST RECENT older turns so newer context isn't dropped
                for (idx in older.indices.reversed()) {
                    if (idx in selectedIndices) continue
                    val len = formatDigestLine(older[idx]).length + 1
                    if (digestChars + len <= maxDigestChars) {
                        selectedIndices.add(idx)
                        digestChars += len
                    }
                }

                selectedIndices.sorted().forEach { idx ->
                    appendLine(formatDigestLine(older[idx]))
                }
                appendLine()
            }
            appendLine("Recent Studio conversation (last ${recent.size} turns):")
            recent.forEachIndexed { idx, t ->
                val statusTag = when {
                    t.proposal?.applied == true -> " [APPLIED proposal: ${t.proposal.summary}]"
                    t.proposal?.declined == true -> " [DECLINED proposal — do not repeat unwanted direction: ${t.proposal.summary}]"
                    t.proposal != null -> " [Pending proposal: ${t.proposal.summary}]"
                    else -> ""
                }
                val perTurnCap = if (idx >= recent.size - 4) 4_500 else 1_800
                val body = t.text.take(perTurnCap)
                appendLine(if (t.isUser) "User: $body" else "Studio: $body$statusTag")
            }
        }.trimEnd()
    }

    suspend fun askStudioForField(
        fieldName: String,
        draft: CharacterDraft,
        extraPrompt: String = "",
        studioHistory: List<StudioTurn> = emptyList(),
    ): String {
        val hasGuidance = extraPrompt.isNotBlank()
        val hasHistory = studioHistory.isNotEmpty()
        val preferSmart = hasGuidance || hasHistory || fieldName in setOf(
            "Description",
            "Must-Do Rules",
            "Limitations",
            "Intro",
            "Welcome message",
            "Example dialogue",
        )
        val primary = buildTextModel(
            modelName = if (preferSmart) "gemini-4-hydrogen" else "gemini-3.5-flash-lite",
            temperatureValue = if (fieldName == "Name") 0.85f else 0.65f,
            maxTokens = if (fieldName == "Name") 1024 else 6144,
            preferredThinking = "LOW",
        )
        val midFallback = buildTextModel(
            modelName = "gemini-3.8-flash",
            temperatureValue = if (fieldName == "Name") 0.85f else 0.65f,
            maxTokens = if (fieldName == "Name") 1024 else 6144,
            preferredThinking = "LOW",
        )
        val fallback = buildTextModel(
            modelName = if (preferSmart) "gemini-3.5-flash-lite" else "gemini-4-hydrogen",
            temperatureValue = if (fieldName == "Name") 0.85f else 0.65f,
            maxTokens = if (fieldName == "Name") 1024 else 6144,
            preferredThinking = "LOW",
        )
        val genderLine = GenderOption.fromKey(draft.gender)?.label?.let { "Gender: $it\n" } ?: ""
        val extraRule = when (fieldName) {
            "Name" -> "Return ONLY ONE memorable name/title matching the bot's concept (person name OR world/league/setting title), 1 to 60 characters. No quotes, no explanation, no bullet list, no trailing punctuation."
            "Tags" -> "Pick 3 to 5 comma-separated tags chosen ONLY from this exact list: ${CHARACTER_TAGS.joinToString(", ")}"
            "Intro" -> "Write the scene/setting intro before the first reply (up to $CHAR_INTRO_MAX chars). If the bot is a person, set the immediate location, mood, and encounter setup. If the bot is a world, sports league, organization, narrator, or simulator (or the user/history requests world framing), establish the overarching world/league premise, active state, atmosphere, and {{user}}'s entry point. Use clean line breaks."
            "Description" -> "Write strictly two flowing prose paragraphs separated by one blank line with NO headings, NO labels, and NO bullet points (up to $CHAR_DESC_MAX chars). If the bot is a person/character, Paragraph 1 defines physical appearance, stature, face/marks, and attire, and Paragraph 2 defines behavior, temperament, personality, motivations, and abilities. If the bot is a non-person (world, sports league, organization, narrator, simulator, or game) OR the user/earlier history asks to describe the world/league/setting rather than a person, Paragraph 1 defines its overview, structure, scope, and key components, and Paragraph 2 defines its atmosphere, dynamics, rules, and stakes — NEVER invent a physical human body!"
            "Must-Do Rules" -> "Write crisp, enforceable positive rules telling the chatbot what it MUST ALWAYS make sure to do (the opposite of Limitations — e.g., always use the exact matching offense/defense roster from the Worldbook, track scores/positions accurately, maintain specific habits or tone). Format as concise '- ' bullet lines (up to $CHAR_DIRECTIVES_MAX chars) tailored specifically to this character or world."
            "Limitations" -> "Write crisp, enforceable negative rules telling the chatbot what NOT to do (habits, forbidden behaviors, clichés, out-of-character mistakes, spoilers, or never controlling/speaking for {{user}}). Format as concise '- ' bullet lines (up to $CHAR_LIMITATIONS_MAX chars) tailored specifically to this character or world."
            "Example dialogue" -> "Write 2 to 3 distinct example exchanges (up to $CHAR_EXAMPLE_MAX chars) formatted strictly as:\nUser: ...\nBot: ...\nseparated by a single line containing --- (\\n\\n---\\n\\n). Mix single *asterisks* for brief actions/scene narration and \"quotes\" for spoken dialogue. You may use {{user}}. If the bot is a world, league, or narrator rather than a single person, show User: taking an action/decision and Bot: responding as the living world/narrator with realistic consequences and NPC/league reactions."
            "Welcome message" -> "Write an engaging opening message (up to $CHAR_WELCOME_MAX chars) with blank lines between beats, single *asterisks* for actions/scene beats, and \"quotes\" for spoken dialogue. You may use {{user}}. If the bot is a world, sports league, or narrator rather than a single person, open the scene/world/broadcast dynamically for {{user}} rather than speaking as one random person unless a specific host/announcer fits."
            else -> "Use clean line breaks between beats and rich, evocative detail grounded in the draft."
        }
        val wbSummary = buildStudioWorldbookSummary(draft, totalBudget = 12_000)
        val historyBlock = buildStudioHistoryContext(studioHistory, recentCount = 20)
        val guidanceBlock = if (hasGuidance) {
            "\nUSER'S DIRECT ORDER / EXTRA GUIDANCE (OBEY COMPLETELY AND PRIORITIZE ABOVE ALL):\n${extraPrompt.trim().take(8000)}\n"
        } else {
            ""
        }
        val prompt = """
            You are LoreChat Studio writing or revising the "$fieldName" field for an AI roleplay bot.
            CRITICAL INSTRUCTIONS:
            1. Follow EVERY requirement in USER'S DIRECT ORDER / EXTRA GUIDANCE and remember constraints/preferences from Earlier Studio Commands & Conversation.
            2. Respect `[DECLINED]` proposals in Studio history — do NOT repeat rejected directions.
            3. Automatically adapt between CHARACTER/PERSON mode vs WORLD/LEAGUE/SETTING/NARRATOR mode based on the draft, Studio history, and user guidance.
            4. If the user asks to ADD to this field, preserve all existing content and integrate/append cleanly. If they ask for a surgical tweak ("keep X, change Y"), preserve compatible existing canon details verbatim. If they ask for a full rewrite, rewrite cleanly.

            Current Bot Draft:
            Name: ${draft.name.ifBlank { "(not chosen yet)" }}
            $genderLine
            Current Intro: ${draft.intro.take(CHAR_INTRO_MAX).ifBlank { "(empty)" }}
            Current Description: ${draft.description.take(CHAR_DESC_MAX).ifBlank { "(empty)" }}
            Current Must-Do Rules (What TO ALWAYS do): ${draft.directives.take(CHAR_DIRECTIVES_MAX).ifBlank { "(empty)" }}
            Current Limitations (What NOT to do): ${draft.limitations.take(CHAR_LIMITATIONS_MAX).ifBlank { "(empty)" }}
            Current Welcome Message: ${draft.welcomeMessage.take(CHAR_WELCOME_MAX).ifBlank { "(empty)" }}
            Current Example Dialogue: ${draft.exampleDialogue.take(CHAR_EXAMPLE_MAX).ifBlank { "(empty)" }}
            Current Tags: ${draft.tags.joinToString(", ").ifBlank { "(empty)" }}
            $wbSummary
            ${if (historyBlock.isNotBlank()) "\n$historyBlock\n" else ""}
            $guidanceBlock
            FORMAT RULE: $extraRule
            Return ONLY the final text for "$fieldName" (no preamble, no markdown code fences, no labels).
        """.trimIndent()
        return runWithFallbackChain(
            attempts = listOf(
                ModelAttempt("field-primary", primary, 32_000L),
                ModelAttempt("field-flash", midFallback, 28_000L),
                ModelAttempt("field-fallback", fallback, 26_000L),
            ),
        ) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            normalizeMultiline(buf.toString()).also {
                if (it.isBlank()) throw IllegalStateException("Studio returned an empty response for $fieldName.")
            }
        }
    }

    suspend fun askStudioForWorldbookEntry(
        draft: CharacterDraft,
        hint: String,
        studioHistory: List<StudioTurn> = emptyList(),
    ): WorldbookDraft {
        val useSmart = hint.isNotBlank() || studioHistory.isNotEmpty()
        val historyBlock = buildStudioHistoryContext(studioHistory, recentCount = 16)
        val prompt = buildString {
            appendLine("Bot Name: ${draft.name.ifBlank { "(unnamed)" }}")
            appendLine("Intro: ${draft.intro.take(CHAR_INTRO_MAX).ifBlank { "(empty)" }}")
            appendLine("Description: ${draft.description.take(CHAR_DESC_MAX).ifBlank { "(empty)" }}")
            if (draft.welcomeMessage.isNotBlank()) {
                appendLine("Welcome Message: ${draft.welcomeMessage.take(4000)}")
            }
            if (draft.worldbook.isNotEmpty()) {
                appendLine("Existing Worldbook entries (do NOT duplicate; stay consistent):")
                draft.worldbook.take(30).forEach { wb ->
                    appendLine("- ${wb.title}: ${wb.content.replace("\n", " ").take(240)}")
                }
            }
            if (historyBlock.isNotBlank()) {
                appendLine("\n$historyBlock")
            }
            appendLine("\nUSER ORDER / LORE HINT: ${hint.trim().ifBlank { "Add an intriguing faction, location, rule system, team, relic, or lore dossier that deepens this bot's world." }}")
            appendLine("\nCreate ONE NEW advanced structured worldbook lore entry with clear headers ending in ':', blank lines, and '- ' bullet points. Strictly obey the user's hint and remember earlier Studio commands/lore rules.")
        }
        val json = runWithFallbackChain(
            attempts = if (useSmart) {
                listOf(
                    ModelAttempt("wb-hydrogen", smartWbModel, 32_000L),
                    ModelAttempt("wb-flash", fallbackWbModel, 28_000L),
                    ModelAttempt("wb-lite", primaryWbModel, 26_000L),
                )
            } else {
                listOf(
                    ModelAttempt("wb-lite", primaryWbModel, 28_000L),
                    ModelAttempt("wb-flash", fallbackWbModel, 28_000L),
                )
            },
        ) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk -> buf.append(chunk.text.orEmpty()) }
            parseJsonObject(buf.toString())
        }
        val kwArr = json.optJSONArray("keywords")
        val kws = buildList {
            if (kwArr != null) {
                for (i in 0 until kwArr.length()) {
                    val kw = kwArr.optString(i).trim()
                    if (kw.isNotEmpty()) add(kw)
                }
            }
        }.distinct().take(MAX_WORLDBOOK_KEYWORDS)
        return WorldbookDraft(
            id = UUID.randomUUID().toString().replace("-", ""),
            title = json.optString("title").trim().ifBlank { "New Lore Entry" }.take(120),
            content = normalizeMultiline(json.optString("content")).take(MAX_WORLDBOOK_ENTRY_CHARS),
            enabled = true,
            everyTurn = json.optBoolean("everyTurn", false),
            keywords = kws,
            sortOrder = draft.worldbook.size,
        )
    }

    private fun parseJsonObject(raw: String): JSONObject {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (cleaned.isEmpty()) {
            throw IllegalStateException("AI returned an empty response. Please try again.")
        }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
        return JSONObject(slice)
    }

    suspend fun sendStudioMessage(
        userPrompt: String,
        currentDraft: CharacterDraft,
        studioHistory: List<StudioTurn>,
        studioMode: StudioMode = StudioMode.BALANCED,
        onStage: (StudioStage) -> Unit = {},
    ): StudioReplyResult {
        val startedAtMs = System.currentTimeMillis()
        fun elapsedMs(): Long = System.currentTimeMillis() - startedAtMs

        onStage(StudioStage.REVIEWING_DRAFT)
        val analysis = analyzeStudioIntent(userPrompt, currentDraft, studioHistory)
        val requestedFields = analysis.requestedFields
        val forbiddenFields = analysis.forbiddenFields
        val isWholeBotRequest = analysis.isWholeBotRequest
        val isFollowUpOrder = analysis.isFollowUpOrder
        val isClearEditOrder = analysis.isClearEditOrder
        val targetHintList = requestedFields.joinToString(", ") { it.jsonKey }
        val forbiddenHintList = forbiddenFields.joinToString(", ") { it.jsonKey }
        val needsFullWorldbook = isWholeBotRequest ||
            analysis.isPureQuestion ||
            StudioTargetField.WORLDBOOK in requestedFields ||
            analysis.matchedWorldbookTitles.isNotEmpty() ||
            requestedFields.isEmpty()
        val wbBudget = when {
            studioMode == StudioMode.FAST && !needsFullWorldbook -> 6_000
            studioMode == StudioMode.FAST -> 14_000
            needsFullWorldbook -> 32_000
            else -> 10_000
        }
        val historyRecentCount = when (studioMode) {
            StudioMode.FAST -> 14
            StudioMode.BALANCED -> 20
            StudioMode.DEEP -> 24
        }
        val digestBudget = when (studioMode) {
            StudioMode.FAST -> 5_000
            StudioMode.BALANCED -> 7_500
            StudioMode.DEEP -> 9_000
        }
        val includeTagsCatalog = isWholeBotRequest ||
            StudioTargetField.TAGS in requestedFields ||
            (!isClearEditOrder && requestedFields.isEmpty())
        val wbSummary = buildStudioWorldbookSummary(currentDraft, totalBudget = wbBudget)
        val historyBlock = buildStudioHistoryContext(studioHistory, recentCount = historyRecentCount, maxDigestChars = digestBudget)
        val contextSummary = buildString {
            appendLine("Active Studio Mode: ${studioMode.label} (${studioMode.subtitle})")
            appendLine("Current bot/character draft:")
            appendLine("Name: ${currentDraft.name.ifBlank { "(empty)" }}")
            appendLine("Gender: ${currentDraft.gender.ifBlank { "(empty)" }}")
            appendLine("Portrait Style: ${currentDraft.portraitStyle}")
            appendLine("Intro:\n${currentDraft.intro.take(CHAR_INTRO_MAX).ifBlank { "(empty)" }}")
            appendLine("\nDescription:\n${currentDraft.description.take(CHAR_DESC_MAX).ifBlank { "(empty)" }}")
            appendLine("\nMust-Do Rules (What TO ALWAYS do):\n${currentDraft.directives.take(CHAR_DIRECTIVES_MAX).ifBlank { "(empty)" }}")
            appendLine("\nLimitations (What NOT to do):\n${currentDraft.limitations.take(CHAR_LIMITATIONS_MAX).ifBlank { "(empty)" }}")
            appendLine("\nWelcome Message:\n${currentDraft.welcomeMessage.take(CHAR_WELCOME_MAX).ifBlank { "(empty)" }}")
            appendLine("\nExample Dialogue:\n${currentDraft.exampleDialogue.take(CHAR_EXAMPLE_MAX).ifBlank { "(empty)" }}")
            appendLine("\nTags: ${currentDraft.tags.joinToString(", ").ifBlank { "(empty)" }}")
            if (includeTagsCatalog) {
                appendLine("Allowed platform tags: ${CHARACTER_TAGS.joinToString(", ")}")
            }
            appendLine(wbSummary)
            if (historyBlock.isNotBlank()) {
                appendLine()
                appendLine(historyBlock)
            }
            appendLine("\nLatest user request (${userPrompt.length} chars):\n$userPrompt")
            appendLine()
            appendLine("TASK EXECUTION CLASSIFIER:")
            if (analysis.isPureQuestion) {
                appendLine("- Detected Mode: ANSWER (question / feedback / explanation / brainstorm) — DO NOT propose edits.")
                appendLine("- Set intent=\"ANSWER\", requestType=\"QUESTION\" (or CRITIQUE/BRAINSTORM), targetFields=[], hasProposal=false.")
                appendLine("- Leave ALL edit fields omitted and give a sharp, structured answer in reply.")
            } else if (isClearEditOrder) {
                appendLine("- Detected Mode: EDIT (${analysis.editActionLabel}) — execute immediately without asking permission.")
                if (isWholeBotRequest) {
                    appendLine("- Scope: FULL BOT creation/build — populate ALL core JSON fields (name, gender, intro, description, welcomeMessage, exampleDialogue, tags, portraitStyle).")
                } else if (targetHintList.isNotBlank()) {
                    appendLine("- Target JSON fields to modify ONLY: $targetHintList")
                    if (analysis.strictTargetOnly) {
                        appendLine("- STRICT TARGET LOCK: Leave every field NOT listed above completely omitted.")
                    }
                } else if (isFollowUpOrder) {
                    appendLine("- Scope: FOLLOW-UP EXECUTION — turn the idea/edit just discussed in the previous assistant message into actual JSON field diffs right now.")
                }
                if (forbiddenHintList.isNotBlank()) {
                    appendLine("- FORBIDDEN / DO NOT TOUCH: $forbiddenHintList (MUST remain omitted!)")
                }
                if (analysis.matchedWorldbookTitles.isNotEmpty()) {
                    appendLine("- Existing Worldbook entry referenced (set replacesTitle to update in place): ${analysis.matchedWorldbookTitles.joinToString(", ")}")
                }
                appendLine("- Edit instruction: ${analysis.editStyleGuidance}")
                appendLine("- Return intent=\"EDIT\", hasProposal=true, and output the COMPLETE updated text directly inside the JSON fields (never only in reply).")
            } else {
                appendLine("- Detected Mode: AUTO — decide carefully whether this is a pure ANSWER (question, critique, feedback, ideas) or a concrete EDIT request.")
                if (forbiddenHintList.isNotBlank()) {
                    appendLine("- FORBIDDEN / DO NOT TOUCH: $forbiddenHintList (MUST remain omitted if editing!)")
                }
                appendLine("- If asking a question or seeking ideas/feedback without asking to change the bot, set intent=\"ANSWER\", hasProposal=false, targetFields=[].")
            }
        }

        // Distinct model families per chain so a slow/overloaded model fails over to a different backend
        val studioAttempts = when (studioMode) {
            StudioMode.FAST -> listOf(
                ModelAttempt("studio-fast", fastStudioModel, 26_000L),
                ModelAttempt("studio-flash", flashStudioFallbackModel, 28_000L),
                ModelAttempt("studio-balanced", balancedStudioModel, 30_000L),
            )
            StudioMode.BALANCED -> listOf(
                ModelAttempt("studio-balanced", balancedStudioModel, 32_000L),
                ModelAttempt("studio-flash", flashStudioFallbackModel, 28_000L),
                ModelAttempt("studio-lite", fallbackStudioModel, 26_000L),
            )
            StudioMode.DEEP -> listOf(
                ModelAttempt("studio-deep", deepStudioModel, 38_000L),
                ModelAttempt("studio-flash", flashStudioFallbackModel, 28_000L),
                ModelAttempt("studio-lite", fallbackStudioModel, 26_000L),
            )
        }

        val json = try {
            runWithFallbackChain(studioAttempts) { model ->
                val buf = StringBuilder()
                var lastEmitted: StudioStage? = null
                model.generateContentStream(contextSummary).collect { chunk ->
                    val txt = chunk.text.orEmpty()
                    if (txt.isNotEmpty()) {
                        buf.append(txt)
                        val snapshot = buf.toString()
                        val nextStage = when {
                            snapshot.contains("\"worldbookEntries\"") -> StudioStage.WRITING_WORLDBOOK
                            STUDIO_INTENT_EDIT_REGEX.containsMatchIn(snapshot) ||
                                snapshot.contains("\"description\"") ||
                                snapshot.contains("\"directives\"") ||
                                snapshot.contains("\"limitations\"") ||
                                snapshot.contains("\"intro\"") ||
                                snapshot.contains("\"welcomeMessage\"") ||
                                snapshot.contains("\"exampleDialogue\"") -> StudioStage.CRAFTING_CHANGES
                            STUDIO_INTENT_ANSWER_REGEX.containsMatchIn(snapshot) ->
                                StudioStage.WRITING_ANSWER
                            snapshot.length > 16 -> StudioStage.DEVELOPING_IDEA
                            else -> null
                        }
                        if (nextStage != null && nextStage != lastEmitted) {
                            lastEmitted = nextStage
                            onStage(nextStage)
                        }
                    }
                }
                onStage(StudioStage.PARSING_DIFF)
                parseJsonObject(buf.toString())
            }
        } catch (e: TimeoutCancellationException) {
            // All 3 distinct model families already timed out — fail fast so the user can tap Retry / Try Fast
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Structured Studio models failed; trying plain JSON fallback", e)
            onStage(StudioStage.DEVELOPING_IDEA)
            withTimeout(28_000L) {
                val buf = StringBuilder()
                plainStudioFallbackModel.generateContentStream(contextSummary).collect { chunk ->
                    buf.append(chunk.text.orEmpty())
                }
                val raw = buf.toString().trim()
                onStage(StudioStage.PARSING_DIFF)
                try {
                    parseJsonObject(raw)
                } catch (_: Exception) {
                    if (raw.isBlank()) throw e
                    // Gracefully deliver the model's plain text reply in ANSWER mode instead of crashing
                    JSONObject().apply {
                        put("intent", "ANSWER")
                        put("hasProposal", false)
                        put("reply", raw)
                    }
                }
            }
        }
        var result = parseStudioReplyResult(json, currentDraft)

        // If user asked a pure question/critique/brainstorm, NEVER attach an unrequested diff card
        if (analysis.isPureQuestion) {
            return if (result.proposal != null) {
                result.copy(proposal = null, isAnswer = true)
            } else {
                result
            }
        }

        // Enforce explicit "do not touch" forbidden fields and strict single/target-field locks
        result = enforceProposalFieldLocks(
            result = result,
            requestedFields = requestedFields,
            forbiddenFields = forbiddenFields,
            strictTargetOnly = analysis.strictTargetOnly && !isWholeBotRequest && requestedFields.isNotEmpty(),
            allowWorldbook = isWholeBotRequest || StudioTargetField.WORLDBOOK in requestedFields,
            enforceWorldbookLock = !isWholeBotRequest && requestedFields.isNotEmpty() && StudioTargetField.WORLDBOOK !in requestedFields,
        )

        val initialMissing = missingRequestedFields(result.proposal, requestedFields)
        val replyClaimedMissingEdit = result.proposal == null && claimsEditInReply(result.replyText)
        if (((result.proposal == null && (isClearEditOrder || replyClaimedMissingEdit)) || initialMissing.isNotEmpty()) && elapsedMs() < 50_000L) {
            Log.w(TAG, "Missing requested edit fields=$initialMissing claimedEdit=$replyClaimedMissingEdit clearOrder=$isClearEditOrder; running targeted execution retry")
            onStage(StudioStage.CRAFTING_CHANGES)
            val missingLabelList = initialMissing.joinToString(", ") { it.jsonKey }
            val lockWorldbookNote = if (!isWholeBotRequest && StudioTargetField.WORLDBOOK !in requestedFields) {
                "- Do NOT modify or include `worldbookEntries` — the user did not ask to edit the worldbook."
            } else {
                ""
            }
            val forbiddenRetryNote = if (forbiddenHintList.isNotBlank()) {
                "- Do NOT touch or include: $forbiddenHintList."
            } else {
                ""
            }
            val retryPrompt = """
                $contextSummary

                CRITICAL CORRECTION:
                The user explicitly asked to update/create bot content${if (missingLabelList.isNotBlank()) " specifically for: $missingLabelList" else ""}, and your previous response left ${if (missingLabelList.isNotBlank()) "those JSON fields ($missingLabelList)" else "all edit JSON fields"} missing or unchanged.
                Execute the user's request completely right now:
                - Set "intent": "EDIT", "hasProposal": true, and "targetFields": [${if (missingLabelList.isNotBlank()) initialMissing.joinToString(", ") { "\"${it.jsonKey}\"" } else ""}].
                - Fill EVERY requested field directly in JSON (${if (missingLabelList.isNotBlank()) missingLabelList else "name, gender, intro, description, welcomeMessage, exampleDialogue, tags, portraitStyle, worldbookEntries"}).
                - Follow edit style strictly: ${analysis.editStyleGuidance}
                - Do NOT put the drafted field only inside "reply".
                $lockWorldbookNote
                $forbiddenRetryNote
            """.trimIndent()
            try {
                val retryJson = runWithFallbackChain(
                    attempts = listOf(
                        ModelAttempt("retry-flash", flashStudioFallbackModel, 26_000L),
                        ModelAttempt("retry-lite", fallbackStudioModel, 24_000L),
                    ),
                ) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(retryPrompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    onStage(StudioStage.PARSING_DIFF)
                    parseJsonObject(buf.toString())
                }
                val retryResult = enforceProposalFieldLocks(
                    result = parseStudioReplyResult(retryJson, currentDraft),
                    requestedFields = requestedFields,
                    forbiddenFields = forbiddenFields,
                    strictTargetOnly = analysis.strictTargetOnly && !isWholeBotRequest && requestedFields.isNotEmpty(),
                    allowWorldbook = isWholeBotRequest || StudioTargetField.WORLDBOOK in requestedFields,
                    enforceWorldbookLock = !isWholeBotRequest && requestedFields.isNotEmpty() && StudioTargetField.WORLDBOOK !in requestedFields,
                )
                if (retryResult.proposal != null) {
                    val merged = mergeProposals(
                        existing = result.proposal,
                        incoming = retryResult.proposal,
                        allowIncomingWorldbook = isWholeBotRequest || StudioTargetField.WORLDBOOK in requestedFields,
                        baseDraft = currentDraft,
                    )
                    if (merged != null) {
                        result = result.copy(
                            replyText = retryResult.replyText.ifBlank { result.replyText },
                            proposal = merged,
                            isAnswer = false,
                            analysisNotes = retryResult.analysisNotes.ifEmpty { result.analysisNotes },
                        )
                    }
                }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Targeted edit retry timed out; checking field-level fallback", e)
            } catch (e: Exception) {
                Log.w(TAG, "Targeted edit retry failed; checking field-level fallback", e)
            }
        }

        // Final guaranteed fallback for any explicitly requested field still missing after retry
        val stillMissing = missingRequestedFields(result.proposal, requestedFields)
        val fallbackTargets = stillMissing.filter {
            it in setOf(
                StudioTargetField.NAME,
                StudioTargetField.INTRO,
                StudioTargetField.DESCRIPTION,
                StudioTargetField.DIRECTIVES,
                StudioTargetField.LIMITATIONS,
                StudioTargetField.WELCOME_MESSAGE,
                StudioTargetField.EXAMPLE_DIALOGUE,
                StudioTargetField.TAGS,
                StudioTargetField.WORLDBOOK,
            )
        }
        if (fallbackTargets.isNotEmpty() && elapsedMs() < 65_000L) {
            onStage(StudioStage.CRAFTING_CHANGES)
            var workingProposal = result.proposal ?: StudioDiffProposal(
                summary = "",
                beforeSnapshot = currentDraft,
            )
            var repairedAny = false
            // Run independent field/worldbook repairs concurrently so multi-field recovery stays snappy.
            val repairs = coroutineScope {
                fallbackTargets.take(4).map { target ->
                    async {
                        if (target == StudioTargetField.WORLDBOOK) {
                            val generatedEntry = try {
                                onStage(StudioStage.WRITING_WORLDBOOK)
                                askStudioForWorldbookEntry(
                                    draft = currentDraft,
                                    hint = userPrompt,
                                    studioHistory = studioHistory,
                                )
                            } catch (e: CancellationException) {
                                if (e !is TimeoutCancellationException) throw e
                                currentCoroutineContext().ensureActive()
                                Log.w(TAG, "Worldbook fallback timed out", e)
                                null
                            } catch (e: Exception) {
                                Log.w(TAG, "Worldbook fallback failed", e)
                                null
                            }
                            target to generatedEntry
                        } else {
                            val fieldTitle = when (target) {
                                StudioTargetField.NAME -> "Name"
                                StudioTargetField.INTRO -> "Intro"
                                StudioTargetField.DESCRIPTION -> "Description"
                                StudioTargetField.DIRECTIVES -> "Must-Do Rules"
                                StudioTargetField.LIMITATIONS -> "Limitations"
                                StudioTargetField.WELCOME_MESSAGE -> "Welcome message"
                                StudioTargetField.EXAMPLE_DIALOGUE -> "Example dialogue"
                                StudioTargetField.TAGS -> "Tags"
                                else -> return@async target to null
                            }
                            val generated = try {
                                askStudioForField(
                                    fieldName = fieldTitle,
                                    draft = currentDraft,
                                    extraPrompt = userPrompt,
                                    studioHistory = studioHistory,
                                )
                            } catch (e: CancellationException) {
                                if (e !is TimeoutCancellationException) throw e
                                currentCoroutineContext().ensureActive()
                                Log.w(TAG, "Field-level fallback timed out for $fieldTitle", e)
                                null
                            } catch (e: Exception) {
                                Log.w(TAG, "Field-level fallback failed for $fieldTitle", e)
                                null
                            }?.let(::normalizeMultiline).orEmpty()
                            target to generated
                        }
                    }
                }.awaitAll()
            }
            for ((target, payload) in repairs) {
                if (target == StudioTargetField.WORLDBOOK) {
                    val generatedEntry = payload as? WorldbookDraft ?: continue
                    if (generatedEntry.content.isNotBlank()) {
                        repairedAny = true
                        workingProposal = workingProposal.copy(
                            worldbookEntries = workingProposal.worldbookEntries + generatedEntry,
                            worldbookReplacesTitles = workingProposal.worldbookReplacesTitles + "",
                        )
                    }
                    continue
                }
                val generated = payload as? String ?: continue
                if (generated.isBlank()) continue
                workingProposal = when (target) {
                    StudioTargetField.NAME -> {
                        val next = generated.lines().firstOrNull().orEmpty().trim().trim('"', '\'', '`', '*').take(60)
                        if (next.isNotBlank() && next != currentDraft.name.trim()) {
                            repairedAny = true
                            workingProposal.copy(name = next)
                        } else workingProposal
                    }
                    StudioTargetField.INTRO -> {
                        val next = generated.take(CHAR_INTRO_MAX)
                        if (next != normalizeMultiline(currentDraft.intro)) {
                            repairedAny = true
                            workingProposal.copy(intro = next)
                        } else workingProposal
                    }
                    StudioTargetField.DESCRIPTION -> {
                        val next = generated.take(CHAR_DESC_MAX)
                        if (next != normalizeMultiline(currentDraft.description)) {
                            repairedAny = true
                            workingProposal.copy(description = next)
                        } else workingProposal
                    }
                    StudioTargetField.DIRECTIVES -> {
                        val next = generated.take(CHAR_DIRECTIVES_MAX)
                        if (next != normalizeMultiline(currentDraft.directives)) {
                            repairedAny = true
                            workingProposal.copy(directives = next)
                        } else workingProposal
                    }
                    StudioTargetField.LIMITATIONS -> {
                        val next = generated.take(CHAR_LIMITATIONS_MAX)
                        if (next != normalizeMultiline(currentDraft.limitations)) {
                            repairedAny = true
                            workingProposal.copy(limitations = next)
                        } else workingProposal
                    }
                    StudioTargetField.WELCOME_MESSAGE -> {
                        val next = generated.take(CHAR_WELCOME_MAX)
                        if (next != normalizeMultiline(currentDraft.welcomeMessage)) {
                            repairedAny = true
                            workingProposal.copy(welcomeMessage = next)
                        } else workingProposal
                    }
                    StudioTargetField.EXAMPLE_DIALOGUE -> {
                        val next = generated.take(CHAR_EXAMPLE_MAX)
                        if (next != normalizeMultiline(currentDraft.exampleDialogue)) {
                            repairedAny = true
                            workingProposal.copy(exampleDialogue = next)
                        } else workingProposal
                    }
                    StudioTargetField.TAGS -> {
                        val parsedTags = generated.split(',', '\n', ';')
                            .map { it.trim().trim('"', '\'', '-', '•', '*') }
                            .filter { it.isNotEmpty() }
                            .mapNotNull { rawTag ->
                                val normalized = rawTag.replace(Regex("[-_]+"), " ").trim()
                                CHARACTER_TAGS.firstOrNull {
                                    it.equals(rawTag, ignoreCase = true) ||
                                        it.equals(normalized, ignoreCase = true)
                                }
                            }
                            .distinct()
                            .take(5)
                        if (parsedTags.isNotEmpty() &&
                            parsedTags.map { it.lowercase() }.toSet() != currentDraft.tags.map { it.lowercase() }.toSet()
                        ) {
                            repairedAny = true
                            workingProposal.copy(tags = parsedTags)
                        } else workingProposal
                    }
                    else -> workingProposal
                }
            }
            if (repairedAny) {
                val cleanFinal = workingProposal.copy(
                    summary = rebuildAccurateSummary(workingProposal, workingProposal.summary),
                    beforeSnapshot = currentDraft,
                )
                result = result.copy(
                    replyText = result.replyText.ifBlank {
                        "I drafted the requested updates below. Review the diff and tap Confirm & apply when you're ready."
                    },
                    proposal = cleanFinal,
                    isAnswer = false,
                )
            }
        }
        return result
    }

    private fun parseStudioReplyResult(
        json: JSONObject,
        currentDraft: CharacterDraft,
    ): StudioReplyResult {
        val intent = json.optString("intent").trim().uppercase()
        val hasProposalFlag = json.optBoolean("hasProposal", intent == "EDIT")

        val notes = json.optJSONArray("analysisNotes")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val note = arr.optString(i).trim()
                    if (note.isNotEmpty()) add(note.take(280))
                }
            }.distinct().take(4)
        } ?: emptyList()

        val tagsList = json.optJSONArray("tags")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val rawTag = arr.optString(i).trim()
                    if (rawTag.isEmpty()) continue
                    val normalized = rawTag.replace(Regex("[-_]+"), " ").trim()
                    val matched = CHARACTER_TAGS.firstOrNull {
                        it.equals(rawTag, ignoreCase = true) ||
                            it.equals(normalized, ignoreCase = true)
                    }
                    if (matched != null) add(matched)
                }
            }.distinct().take(5).ifEmpty { null }
        }?.takeIf { next ->
            next.map { it.lowercase() }.toSet() != currentDraft.tags.map { it.lowercase() }.toSet()
        }

        val wbPairs = json.optJSONArray("worldbookEntries")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim().take(120)
                    val body = normalizeMultiline(obj.optString("content")).take(MAX_WORLDBOOK_ENTRY_CHARS)
                    if (title.isEmpty() || body.isEmpty()) continue
                    var replaces = obj.optString("replacesTitle").takeIf { !obj.isNull("replacesTitle") }.orEmpty().trim()
                    val existingMatch = if (replaces.isNotEmpty()) {
                        currentDraft.worldbook.firstOrNull { it.title.equals(replaces, ignoreCase = true) }
                    } else {
                        currentDraft.worldbook.firstOrNull { it.title.equals(title, ignoreCase = true) }
                            ?.also { replaces = it.title }
                    }
                    val kws = obj.optJSONArray("keywords")?.let { kArr ->
                        (0 until kArr.length()).mapNotNull { kArr.optString(it).trim().takeIf(String::isNotEmpty) }.distinct().take(MAX_WORLDBOOK_KEYWORDS)
                    } ?: emptyList()
                    val sticky = if (obj.has("stickyTurns") && !obj.isNull("stickyTurns")) {
                        obj.optInt("stickyTurns", 0).coerceIn(0, STICKY_UNTIL_MANUAL)
                    } else {
                        0
                    }
                    val everyTurn = obj.optBoolean("everyTurn", false)
                    val wholeWord = obj.optBoolean("wholeWord", false)
                    val unchanged = existingMatch != null &&
                        existingMatch.title == title &&
                        normalizeMultiline(existingMatch.content) == body &&
                        existingMatch.everyTurn == everyTurn &&
                        existingMatch.wholeWord == wholeWord &&
                        existingMatch.stickyTurns == sticky &&
                        existingMatch.keywords.map { it.lowercase() }.toSet() == kws.map { it.lowercase() }.toSet()
                    if (unchanged) continue

                    add(
                        replaces to WorldbookDraft(
                            id = existingMatch?.id?.takeIf { it.isNotBlank() }
                                ?: UUID.randomUUID().toString().replace("-", ""),
                            title = title,
                            content = body,
                            enabled = true,
                            everyTurn = everyTurn,
                            keywords = kws,
                            wholeWord = wholeWord,
                            stickyTurns = sticky,
                            sortOrder = currentDraft.worldbook.size + i,
                        )
                    )
                }
            }
        } ?: emptyList()
        val wbList = wbPairs.map { it.second }
        val wbReplaces = wbPairs.map { it.first }

        val nameVal = json.optString("name")
            .takeIf { !json.isNull("name") && it.isNotBlank() }
            ?.trim()
            ?.take(60)
            ?.takeIf { it != currentDraft.name.trim() }
        val genderVal = json.optString("gender")
            .takeIf { !json.isNull("gender") && it.uppercase() in GENDER_ENUM }
            ?.uppercase()
            ?.takeIf { it != currentDraft.gender.uppercase() }
        val introVal = json.optString("intro")
            .takeIf { !json.isNull("intro") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(CHAR_INTRO_MAX)
            ?.takeIf { it != normalizeMultiline(currentDraft.intro) }
        val descVal = json.optString("description")
            .takeIf { !json.isNull("description") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(CHAR_DESC_MAX)
            ?.takeIf { it != normalizeMultiline(currentDraft.description) }
        val directivesVal = json.optString("directives")
            .takeIf { !json.isNull("directives") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(CHAR_DIRECTIVES_MAX)
            ?.takeIf { it != normalizeMultiline(currentDraft.directives) }
        val limitationsVal = json.optString("limitations")
            .takeIf { !json.isNull("limitations") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(CHAR_LIMITATIONS_MAX)
            ?.takeIf { it != normalizeMultiline(currentDraft.limitations) }
        val exVal = json.optString("exampleDialogue")
            .takeIf { !json.isNull("exampleDialogue") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(CHAR_EXAMPLE_MAX)
            ?.takeIf { it != normalizeMultiline(currentDraft.exampleDialogue) }
        val welcomeVal = json.optString("welcomeMessage")
            .takeIf { !json.isNull("welcomeMessage") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(CHAR_WELCOME_MAX)
            ?.takeIf { it != normalizeMultiline(currentDraft.welcomeMessage) }
        val styleVal = json.optString("portraitStyle")
            .takeIf { !json.isNull("portraitStyle") && it.uppercase() in PORTRAIT_STYLES }
            ?.uppercase()
            ?.takeIf { it != currentDraft.portraitStyle.uppercase() }

        val hasAnyChangedField = listOfNotNull(nameVal, genderVal, introVal, descVal, directivesVal, limitationsVal, exVal, welcomeVal, styleVal).isNotEmpty() ||
            tagsList != null ||
            wbList.isNotEmpty()

        // Rescue concrete edits even if the model accidentally set intent="ANSWER" or forgot hasProposal=true
        val isProposal = hasAnyChangedField
        val reply = normalizeMultiline(json.optString("reply"))
            .ifBlank {
                if (!isProposal) {
                    if (intent == "EDIT" || hasProposalFlag) {
                        "Everything you asked for already matches your current draft. Let me know what you'd like changed!"
                    } else {
                        "I reviewed your draft, though I didn't have enough detail to answer fully. Could you clarify what you'd like to know?"
                    }
                } else {
                    "I drafted the requested updates below. Review the diff and tap Confirm & apply when you're ready."
                }
            }

        if (!isProposal) {
            return StudioReplyResult(
                replyText = reply,
                proposal = null,
                isAnswer = true,
                analysisNotes = notes,
            )
        }

        val rawSummary = json.optString("summary")
            .takeIf { !json.isNull("summary") && it.isNotBlank() }
            .orEmpty()

        val initialProposal = StudioDiffProposal(
            summary = "",
            name = nameVal,
            gender = genderVal,
            intro = introVal,
            description = descVal,
            directives = directivesVal,
            limitations = limitationsVal,
            exampleDialogue = exVal,
            welcomeMessage = welcomeVal,
            tags = tagsList,
            portraitStyle = styleVal,
            worldbookEntries = wbList,
            worldbookReplacesTitles = wbReplaces,
            beforeSnapshot = currentDraft,
        )
        val proposal = initialProposal.copy(
            summary = rebuildAccurateSummary(initialProposal, rawSummary),
        )
        return StudioReplyResult(
            replyText = reply,
            proposal = proposal,
            isAnswer = false,
            analysisNotes = notes,
        )
    }

    private enum class StudioTargetField(val jsonKey: String) {
        NAME("name"),
        GENDER("gender"),
        INTRO("intro"),
        DESCRIPTION("description"),
        DIRECTIVES("directives"),
        LIMITATIONS("limitations"),
        WELCOME_MESSAGE("welcomeMessage"),
        EXAMPLE_DIALOGUE("exampleDialogue"),
        TAGS("tags"),
        PORTRAIT_STYLE("portraitStyle"),
        WORLDBOOK("worldbookEntries"),
    }

    private fun hasAnyCoreProposalField(p: StudioDiffProposal): Boolean =
        p.name != null ||
            p.gender != null ||
            p.intro != null ||
            p.description != null ||
            p.directives != null ||
            p.limitations != null ||
            p.welcomeMessage != null ||
            p.exampleDialogue != null ||
            p.tags != null ||
            p.portraitStyle != null

    private fun mergeProposals(
        existing: StudioDiffProposal?,
        incoming: StudioDiffProposal,
        allowIncomingWorldbook: Boolean,
        baseDraft: CharacterDraft,
    ): StudioDiffProposal? {
        val mergedWb = if (allowIncomingWorldbook && incoming.worldbookEntries.isNotEmpty()) {
            incoming.worldbookEntries
        } else {
            existing?.worldbookEntries.orEmpty()
        }
        val mergedReplaces = if (allowIncomingWorldbook && incoming.worldbookEntries.isNotEmpty()) {
            incoming.worldbookReplacesTitles
        } else {
            existing?.worldbookReplacesTitles.orEmpty()
        }
        val combined = StudioDiffProposal(
            summary = "",
            name = incoming.name ?: existing?.name,
            gender = incoming.gender ?: existing?.gender,
            intro = incoming.intro ?: existing?.intro,
            description = incoming.description ?: existing?.description,
            directives = incoming.directives ?: existing?.directives,
            limitations = incoming.limitations ?: existing?.limitations,
            exampleDialogue = incoming.exampleDialogue ?: existing?.exampleDialogue,
            welcomeMessage = incoming.welcomeMessage ?: existing?.welcomeMessage,
            tags = incoming.tags ?: existing?.tags,
            portraitStyle = incoming.portraitStyle ?: existing?.portraitStyle,
            worldbookEntries = mergedWb,
            worldbookReplacesTitles = mergedReplaces,
            beforeSnapshot = baseDraft,
        )
        if (!hasAnyCoreProposalField(combined) && combined.worldbookEntries.isEmpty()) return null
        return combined.copy(summary = rebuildAccurateSummary(combined, incoming.summary.ifBlank { existing?.summary.orEmpty() }))
    }

    private fun rebuildAccurateSummary(proposal: StudioDiffProposal, candidateRaw: String): String {
        val clean = candidateRaw.trim()
        val mentionsDesc = Regex("\\b(description|desc|bio|profile|overview)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsDirectives = Regex("\\b(must[-\\s]?do|directives?|requirements?|required\\s+rules?|do'?s)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsLimitations = Regex("\\b(limitations?|boundaries|restrictions?|constraints?|prohibitions?)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsIntro = Regex("\\b(intro|introduction|scene|setting)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsName = Regex("\\b(name|rename)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsWelcome = Regex("\\b(welcome|greeting|opening)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsDialogue = Regex("\\b(example|dialogue|conversation)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)

        val mismatch = (mentionsDesc && proposal.description == null) ||
            (mentionsDirectives && proposal.directives == null) ||
            (mentionsLimitations && proposal.limitations == null) ||
            (mentionsIntro && proposal.intro == null) ||
            (mentionsName && proposal.name == null) ||
            (mentionsWelcome && proposal.welcomeMessage == null) ||
            (mentionsDialogue && proposal.exampleDialogue == null)

        if (clean.isNotBlank() && !mismatch) {
            return clean
        }

        val parts = buildList {
            if (proposal.name != null) add("name")
            if (proposal.gender != null) add("gender")
            if (proposal.intro != null) add("intro")
            if (proposal.description != null) add("description")
            if (proposal.directives != null) add("must-do rules")
            if (proposal.limitations != null) add("limitations")
            if (proposal.welcomeMessage != null) add("welcome message")
            if (proposal.exampleDialogue != null) add("example dialogue")
            if (proposal.tags != null) add("tags")
            if (proposal.portraitStyle != null) add("portrait style")
            if (proposal.worldbookEntries.isNotEmpty()) add("${proposal.worldbookEntries.size} worldbook")
        }
        return if (parts.isEmpty()) {
            "Proposed updates"
        } else {
            "Update ${parts.joinToString(", ")}"
        }
    }

    private data class StudioIntentAnalysis(
        val isPureQuestion: Boolean,
        val isWholeBotRequest: Boolean,
        val isFollowUpOrder: Boolean,
        val isClearEditOrder: Boolean,
        val requestedFields: Set<StudioTargetField>,
        val forbiddenFields: Set<StudioTargetField>,
        val strictTargetOnly: Boolean,
        val matchedWorldbookTitles: List<String>,
        val editActionLabel: String,
        val editStyleGuidance: String,
    )

    private fun enforceProposalFieldLocks(
        result: StudioReplyResult,
        requestedFields: Set<StudioTargetField>,
        forbiddenFields: Set<StudioTargetField>,
        strictTargetOnly: Boolean,
        allowWorldbook: Boolean,
        enforceWorldbookLock: Boolean,
    ): StudioReplyResult {
        val original = result.proposal ?: return result
        val keepOnly = if (strictTargetOnly && requestedFields.isNotEmpty()) requestedFields else null

        fun allowField(field: StudioTargetField): Boolean {
            if (field in forbiddenFields) return false
            if (keepOnly != null && field !in keepOnly) return false
            return true
        }

        val allowWb = (allowWorldbook || !enforceWorldbookLock) && allowField(StudioTargetField.WORLDBOOK)
        val filtered = original.copy(
            name = original.name?.takeIf { allowField(StudioTargetField.NAME) },
            gender = original.gender?.takeIf { allowField(StudioTargetField.GENDER) },
            intro = original.intro?.takeIf { allowField(StudioTargetField.INTRO) },
            description = original.description?.takeIf { allowField(StudioTargetField.DESCRIPTION) },
            directives = original.directives?.takeIf { allowField(StudioTargetField.DIRECTIVES) },
            limitations = original.limitations?.takeIf { allowField(StudioTargetField.LIMITATIONS) },
            welcomeMessage = original.welcomeMessage?.takeIf { allowField(StudioTargetField.WELCOME_MESSAGE) },
            exampleDialogue = original.exampleDialogue?.takeIf { allowField(StudioTargetField.EXAMPLE_DIALOGUE) },
            tags = original.tags?.takeIf { allowField(StudioTargetField.TAGS) },
            portraitStyle = original.portraitStyle?.takeIf { allowField(StudioTargetField.PORTRAIT_STYLE) },
            worldbookEntries = if (allowWb) original.worldbookEntries else emptyList(),
            worldbookReplacesTitles = if (allowWb) original.worldbookReplacesTitles else emptyList(),
        )

        return if (hasAnyCoreProposalField(filtered) || filtered.worldbookEntries.isNotEmpty()) {
            result.copy(
                proposal = filtered.copy(summary = rebuildAccurateSummary(filtered, filtered.summary)),
            )
        } else {
            result.copy(proposal = null, isAnswer = true)
        }
    }

    private fun extractFieldsFromClause(clause: String): Set<StudioTargetField> {
        val text = clause.lowercase()
        return buildSet {
            if (Regex("""\b(?:description|desc|bio|profile|overview|backstory|personality|appearance|looks|outfit|attire|traits|abilities|powers)\b""").containsMatchIn(text)) {
                add(StudioTargetField.DESCRIPTION)
            }
            if (Regex("""\b(?:must[-\s]?do(?:\s+rules?)?|directives?|requirements?|required\s+rules?|do'?s|always\s+do|what\s+to\s+always\s+do)\b""").containsMatchIn(text)) {
                add(StudioTargetField.DIRECTIVES)
            }
            if (Regex("""\b(?:limitations?|boundaries|boundary|constraints?|restrictions?|prohibitions?|don'?ts|what\s+(?:not\s+to|never\s+to)\s+do)\b""").containsMatchIn(text)) {
                add(StudioTargetField.LIMITATIONS)
            }
            if (Regex("""\b(?:intro|introduction|opening scene|scene setup|hook|premise|setup|setting)\b""").containsMatchIn(text)) {
                add(StudioTargetField.INTRO)
            }
            if (Regex("""\b(?:name|title)\b""").containsMatchIn(text)) {
                add(StudioTargetField.NAME)
            }
            if (Regex("""\b(?:welcome(?:\s+message)?|greeting|opening message|opening line|first message|first reply|starter)\b""").containsMatchIn(text)) {
                add(StudioTargetField.WELCOME_MESSAGE)
            }
            if (Regex("""\b(?:example(?:\s+(?:dialogue|conversations?|chats?|lines?))?|sample\s+(?:chat|dialogue|lines?)|dialogue)\b""").containsMatchIn(text)) {
                add(StudioTargetField.EXAMPLE_DIALOGUE)
            }
            if (Regex("""\b(?:tags?|categories|category)\b""").containsMatchIn(text)) {
                add(StudioTargetField.TAGS)
            }
            if (Regex("""\b(?:gender|pronouns?)\b""").containsMatchIn(text)) {
                add(StudioTargetField.GENDER)
            }
            if (Regex("""\b(?:portrait\s*style|color\s*theme|accent\s*color|card\s*style|theme\s*color)\b""").containsMatchIn(text)) {
                add(StudioTargetField.PORTRAIT_STYLE)
            }
            if (Regex("""\b(?:worldbook|lorebook|world\s+info|lore|entr(?:y|ies)|dossier)\b""").containsMatchIn(text)) {
                add(StudioTargetField.WORLDBOOK)
            }
        }
    }

    private fun extractForbiddenFields(rawPrompt: String): Pair<Set<StudioTargetField>, String> {
        val negationRegex = Regex(
            """(?:,\s*|\s+)(?:(?:and|but)\s+)?(?:don'?t|do\s+not|without|never|no\s+need\s+to|leave|keep|skip|except(?:\s+for)?)\s+(?:touching|touch|changing|change|editing|edit|updating|update|modifying|modify|rewriting|rewrite|messing\s+with|altering|alter)?\s*([^.,;\n]{2,80})""",
            RegexOption.IGNORE_CASE,
        )
        val forbidden = mutableSetOf<StudioTargetField>()
        var stripped = rawPrompt
        negationRegex.findAll(rawPrompt).forEach { match ->
            val clause = match.groupValues[1]
            // Avoid mistaking "don't let him swear" / "never speak for me" (which are LIMITATIONS rules!) as forbidding edits to a field
            val isKeepAsIsPhrase = match.value.lowercase().let { v ->
                "don't touch" in v || "do not touch" in v || "without changing" in v ||
                    "without editing" in v || "without modifying" in v || "without rewriting" in v ||
                    "leave " in v && ("alone" in clause.lowercase() || "same" in clause.lowercase() || "as is" in clause.lowercase()) ||
                    "keep " in v && ("same" in clause.lowercase() || "as is" in clause.lowercase() || "unchanged" in clause.lowercase()) ||
                    "skip " in v || "except" in v || "no need to" in v
            }
            if (isKeepAsIsPhrase) {
                val found = extractFieldsFromClause(clause)
                if (found.isNotEmpty()) {
                    forbidden.addAll(found)
                    stripped = stripped.replace(match.value, " ")
                }
            }
        }
        return forbidden to stripped
    }

    private fun analyzeStudioIntent(
        rawPrompt: String,
        currentDraft: CharacterDraft,
        studioHistory: List<StudioTurn>,
    ): StudioIntentAnalysis {
        val trimmed = rawPrompt.trim()
        val (forbiddenFields, positivePrompt) = extractForbiddenFields(trimmed)
        val lower = positivePrompt.trim().lowercase()

        val pureQuestion = isPureQuestionPrompt(lower)
        val followUp = !pureQuestion && isFollowUpExecutionOrder(trimmed, studioHistory)
        val wholeBot = !pureQuestion && isFullBotCreationOrder(positivePrompt)

        val matchedWorldbookTitles = if (currentDraft.worldbook.isNotEmpty()) {
            currentDraft.worldbook
                .map { it.title.trim() }
                .filter { title -> title.length >= 3 && trimmed.contains(title, ignoreCase = true) }
                .distinct()
        } else {
            emptyList()
        }

        val detectedTargets = if (pureQuestion) {
            emptySet()
        } else {
            detectRequestedFields(positivePrompt, matchedWorldbookTitles.isNotEmpty()) - forbiddenFields
        }

        val hasOnlyOrJust = Regex("""\b(?:only|just|specifically)\b""", RegexOption.IGNORE_CASE).containsMatchIn(lower)
        val strictTargetOnly = !wholeBot && detectedTargets.isNotEmpty() && (hasOnlyOrJust || detectedTargets.size <= 3)

        val clearEdit = !pureQuestion && (wholeBot || followUp || detectedTargets.isNotEmpty() || isClearStudioEditOrder(positivePrompt))

        val isAdd = Regex("""\b(?:add|append|include|insert|attach|put\s+in|tuck\s+in|layer\s+in)\b""").containsMatchIn(lower)
        val isRemove = Regex("""\b(?:remove|delete|drop|cut|strip|take\s+out|get\s+rid\s+of|erase|clear)\b""").containsMatchIn(lower)
        val isFullRewrite = Regex("""\b(?:rewrite|rework|redo|overhaul|start\s+over|from\s+scratch|completely\s+change|replace\s+(?:the\s+|his\s+|her\s+|its\s+)?whole)\b""").containsMatchIn(lower)

        val (editLabel, editGuidance) = when {
            wholeBot -> "FULL_BOT_CREATE" to "Create all core fields completely and consistently from the user's concept."
            followUp -> "FOLLOW_UP_EXECUTE" to "Immediately execute the concrete change just discussed or offered in the previous assistant turn as real JSON field diffs."
            isRemove -> "REMOVE_FROM_FIELD" to "KEEP all other text verbatim and cleanly remove ONLY the detail(s) the user asked to remove."
            isAdd && !isFullRewrite -> "ADD_TO_FIELD" to "PRESERVE all existing text in the target field(s) and seamlessly add/integrate the new content without deleting existing details."
            isFullRewrite -> "FULL_REWRITE" to "Write a complete, polished rewrite of the requested field(s) honoring all instructions and prior canon."
            matchedWorldbookTitles.isNotEmpty() && StudioTargetField.WORLDBOOK in detectedTargets ->
                "WORLDBOOK_EDIT" to "Update the matched existing worldbook entry in place by setting replacesTitle exactly to its existing title. Preserve unrelated facts and do NOT touch other entries."
            else -> "SURGICAL_EDIT" to "Change ONLY what the user asked to change and preserve all compatible existing facts, names, numbers, and phrasing verbatim."
        }

        return StudioIntentAnalysis(
            isPureQuestion = pureQuestion,
            isWholeBotRequest = wholeBot,
            isFollowUpOrder = followUp,
            isClearEditOrder = clearEdit,
            requestedFields = detectedTargets,
            forbiddenFields = forbiddenFields,
            strictTargetOnly = strictTargetOnly,
            matchedWorldbookTitles = matchedWorldbookTitles,
            editActionLabel = editLabel,
            editStyleGuidance = editGuidance,
        )
    }

    private val studioOrderVerbRegex = Regex(
        """\b(?:make|create|build|generate|write|rewrite|change|edit|update|rename|set|swap|replace|revise|polish|improve|expand|shorten|tighten|fix|convert|turn|import|add|draft|craft|design|describe|focus|fill|finish|complete|include|append|insert|adjust|tweak|refine|rework|redo|modify|alter|switch|flesh|beef|punch|trim|cut|remove|delete|clear|reset|emphasize|highlight|reframe|tailor|adapt|apply|forbid|ban|stop|prevent)\b"""
    )

    private val feedbackOrBrainstormRegex = Regex(
        """\b(?:give\s+me|share|list|offer|brainstorm|suggest|recommend)\s+(?:\w+\s+){0,2}(?:feedback|advice|ideas?|suggestions?|tips?|thoughts?|critique|review|audit|pros?\s+and\s+cons?|summary|overview|list|options?|examples?)\b"""
    )

    private fun isPureQuestionPrompt(rawLower: String): Boolean {
        val text = rawLower.trim()
        if (text.isEmpty()) return false
        val withoutPunct = text.trimEnd('.', '!', '?').trim()

        // Explicit feedback / critique / brainstorm / explanation requests (even with NO '?')
        if (feedbackOrBrainstormRegex.containsMatchIn(text)) {
            return true
        }
        val pureRequestStarts = listOf(
            "what ", "what's ", "whats ", "why ", "why's ", "how ", "how's ", "who ", "when ", "where ", "which ",
            "is ", "are ", "does ", "do ", "did ", "has ", "have ",
            "tell me ", "explain ", "analyze ", "analyse ", "audit ", "review ", "critique ",
            "rate ", "score ", "evaluate ", "compare ", "check ", "spot ", "find ",
            "brainstorm ", "summarize ", "summarise ", "list ", "walk me through ",
        )

        // Polite action orders ("can you rename him", "could you add a limitation", "why don't you rewrite the intro") are NOT pure questions
        val politeOrderPrefix = Regex(
            """^(?:can|could|would|will|shall)\s+(?:you|we)\b|^why\s+don'?t\s+(?:you|we)\b|^how\s+about\b|^what\s+if\s+(?:you|we)\b|^should\s+we\b|^mind\s+(?:if|changing|updating|rewriting|adding|making)\b"""
        )
        val isPoliteExplanation = Regex(
            """^(?:can|could|would)\s+you\s+(?:please\s+)?(?:explain|tell\s+me|show\s+me|describe\s+what|review|critique|audit|rate|score|check|compare|list|summarize|summarise|analyze|analyse|brainstorm|suggest|give\s+me\s+(?:feedback|ideas|advice|tips|thoughts|options))\b"""
        ).containsMatchIn(text)
        if (isPoliteExplanation) return true

        if (politeOrderPrefix.containsMatchIn(text) && studioOrderVerbRegex.containsMatchIn(text)) {
            // Catch "how can I make X better?" / "what should I change in X?" (asking advice, NOT giving an order!)
            if (Regex("""\b(?:how\s+(?:can|should|do)\s+i|what\s+should\s+i|should\s+i|where\s+should\s+i|can\s+you\s+explain\s+how)\b""").containsMatchIn(text)) {
                return true
            }
            return false
        }

        // Explicit imperative edit clause overrides leading question words
        val explicitEditClause = Regex(
            """\b(?:please\s+)?(?:rename|rewrite|change|edit|update|create|add|replace|fix|expand|shorten|polish|set|delete|remove|convert|draft|generate|append|insert)\s+(?:the|its|his|her|their|this|my|a|an|that)\b"""
        )
        if (explicitEditClause.containsMatchIn(text) && !text.startsWith("what should i") && !text.startsWith("how should i") && !text.startsWith("how can i") && !text.startsWith("should i")) {
            return false
        }

        if (pureRequestStarts.any { withoutPunct.startsWith(it) }) {
            return true
        }
        return text.endsWith("?") && !studioOrderVerbRegex.containsMatchIn(text)
    }

    private fun isFollowUpExecutionOrder(rawPrompt: String, studioHistory: List<StudioTurn>): Boolean {
        if (studioHistory.none { !it.isUser }) return false
        val text = rawPrompt.trim().lowercase().trimEnd('.', '!', '?')
        if (text.length > 90) return false
        return Regex(
            """^(?:yes|yep|yeah|sure|ok|okay|bet|please|yes\s+please|ok\s+do\s+it|okay\s+do\s+it|do\s+it|do\s+that|go\s+ahead|apply\s+it|apply\s+that|apply\s+those|make\s+(?:it|that|those)(?:\s+changes?)?|use\s+that|use\s+option\s+\d+|put\s+that\s+in|save\s+that|now\s+do\s+it|try\s+again|redo\s+it|finish\s+it|complete\s+it|keep\s+going|actually\s+do\s+it|just\s+do\s+it|make\s+it\s+(?:longer|shorter|better|cooler|darker|warmer|funnier|richer|punchier|simpler|more\s+detailed|less\s+wordy)|more\s+detail|less\s+detail)$"""
        ).matches(text)
    }

    private fun claimsEditInReply(replyText: String): Boolean {
        val text = replyText.trim().lowercase()
        if (text.isEmpty()) return false
        return Regex(
            """\b(?:i'?ve\s+(?:updated|changed|renamed|rewritten|drafted|created|added|expanded|shortened|fixed|set|applied|adjusted|revised)|i\s+(?:updated|changed|renamed|rewritten|drafted|created|added|expanded|shortened|fixed|set|revised)|here(?:'s| is)\s+(?:the\s+|your\s+)?(?:updated|new|rewritten|revised|drafted)|tap\s+confirm|review\s+the\s+diff)\b"""
        ).containsMatchIn(text)
    }

    private fun isFullBotCreationOrder(rawPrompt: String): Boolean {
        val text = rawPrompt.trim().lowercase()
        if (isPureQuestionPrompt(text)) return false
        return Regex("""\b(?:create|make|build|generate|design|draft|craft|rework|redo)\s+(?:me\s+)?(?:a|an|this|the|new)?\s*(?:[\w'-]+\s+){0,5}(?:bot|character|rp|roleplay|simulator|sheet)\b""").containsMatchIn(text)
    }

    private fun detectRequestedFields(rawPrompt: String, matchedExistingWorldbook: Boolean = false): Set<StudioTargetField> {
        val text = rawPrompt.trim().lowercase()
        if (text.length < 4 || isPureQuestionPrompt(text)) return emptySet()
        val isImplicitLimitationOrder = Regex(
            """\b(?:make\s+sure\s+(?:it|he|she|they|the\s+bot)\s+(?:never|doesn'?t|does\s+not|won'?t)|stop\s+(?:it|him|her|them|the\s+bot)\s+from|don'?t\s+let\s+(?:it|him|her|them|the\s+bot)|no\s+godmodd?ing|never\s+(?:speak|act|control)\s+(?:for|as)\s+(?:me|the\s+user|\{\{user\}\})|tell\s+(?:the\s+|my\s+)?bot\s+(?:not\s+to|never\s+to|what\s+not\s+to)|forbid|ban\s+(?:it|him|her|them|the\s+bot))\b"""
        ).containsMatchIn(text)
        val isImplicitDirectiveOrder = Regex(
            """\b(?:make\s+sure\s+(?:it|he|she|they|the\s+bot)\s+(?:always|does|uses|follows|remembers|tracks|picks|keeps)|tell\s+(?:the\s+|my\s+)?bot\s+to\s+(?:always|make\s+sure))\b"""
        ).containsMatchIn(text)
        if (!isImplicitLimitationOrder &&
            !isImplicitDirectiveOrder &&
            !matchedExistingWorldbook &&
            !studioOrderVerbRegex.containsMatchIn(text) &&
            !text.startsWith("description") &&
            !text.startsWith("must-do") &&
            !text.startsWith("directives") &&
            !text.startsWith("limitations") &&
            !text.startsWith("intro") &&
            !text.startsWith("name") &&
            !text.startsWith("welcome") &&
            !text.startsWith("tags") &&
            !text.startsWith("worldbook")
        ) {
            return emptySet()
        }
        return buildSet {
            if (Regex("""\b(?:description|desc|bio|profile|overview|backstory|personality|appearance|looks|outfit|attire|traits|abilities|powers)\b""").containsMatchIn(text)) {
                add(StudioTargetField.DESCRIPTION)
            }
            if (isImplicitDirectiveOrder ||
                Regex("""\b(?:must[-\s]?do(?:\s+rules?)?|directives?|requirements?|required\s+rules?|do'?s|what\s+to\s+always\s+do)\b""").containsMatchIn(text)
            ) {
                add(StudioTargetField.DIRECTIVES)
            }
            if (isImplicitLimitationOrder ||
                Regex("""\b(?:limitations?|boundaries|boundary|constraints?|restrictions?|prohibitions?|don'?ts|what\s+(?:not\s+to|never\s+to)\s+do)\b""").containsMatchIn(text)
            ) {
                add(StudioTargetField.LIMITATIONS)
            }
            if (Regex("""\b(?:intro|introduction|opening scene|scene setup|hook|premise|setup)\b|\b(?:change|edit|update|write|rewrite|make|set|fix|expand|shorten|polish|tweak|adjust)\s+(?:the\s+|its\s+)?setting\b""").containsMatchIn(text)) {
                add(StudioTargetField.INTRO)
            }
            if (Regex("""\brename\b|\bcall\s+(?:it|him|her|them)\b|\b(?:change|edit|update|write|rewrite|make|set|fix|give|pick|choose|new|tweak|adjust)\s+(?:the\s+|a\s+|its\s+|his\s+|her\s+|their\s+|bot'?s?\s+|character'?s?\s+)?(?:name|title)\b|\b(?:bot'?s?|character'?s?)\s+(?:name|title)\s+(?:to|should\s+be|is)\b""").containsMatchIn(text)) {
                add(StudioTargetField.NAME)
            }
            if (Regex("""\b(?:welcome(?:\s+message)?|greeting|opening message|opening line|first message|first reply|starter)\b""").containsMatchIn(text)) {
                add(StudioTargetField.WELCOME_MESSAGE)
            }
            if (Regex("""\b(?:example(?:\s+(?:dialogue|conversations?|chats?|lines?))?|sample\s+(?:chat|dialogue|lines?)|dialogue|how\s+(?:he|she|they|it)\s+talks?)\b""").containsMatchIn(text)) {
                add(StudioTargetField.EXAMPLE_DIALOGUE)
            }
            if (Regex("""\b(?:tags?|categories|category)\b""").containsMatchIn(text)) {
                add(StudioTargetField.TAGS)
            }
            if (Regex("""\b(?:gender|pronouns?)\b""").containsMatchIn(text)) {
                add(StudioTargetField.GENDER)
            }
            if (Regex("""\b(?:portrait\s*style|color\s*theme|accent\s*color|card\s*style|theme\s*color)\b""").containsMatchIn(text)) {
                add(StudioTargetField.PORTRAIT_STYLE)
            }
            if (matchedExistingWorldbook ||
                Regex("""\b(?:worldbook|lorebook|world\s+info|lore|entr(?:y|ies)|dossier)\b|\b(?:add|create|make|write|build|generate|insert|append|include)\s+(?:\d+\s+|a\s+|an\s+|new\s+|more\s+|some\s+)?(?:factions?|teams?|rosters?|locations?|rules?|canon)\b""").containsMatchIn(text)
            ) {
                add(StudioTargetField.WORLDBOOK)
            }
        }
    }

    private fun missingRequestedFields(
        proposal: StudioDiffProposal?,
        requested: Set<StudioTargetField>,
    ): Set<StudioTargetField> {
        if (requested.isEmpty()) return emptySet()
        return requested.filter { field ->
            when (field) {
                StudioTargetField.NAME -> proposal?.name == null
                StudioTargetField.GENDER -> proposal?.gender == null
                StudioTargetField.INTRO -> proposal?.intro == null
                StudioTargetField.DESCRIPTION -> proposal?.description == null
                StudioTargetField.DIRECTIVES -> proposal?.directives == null
                StudioTargetField.LIMITATIONS -> proposal?.limitations == null
                StudioTargetField.WELCOME_MESSAGE -> proposal?.welcomeMessage == null
                StudioTargetField.EXAMPLE_DIALOGUE -> proposal?.exampleDialogue == null
                StudioTargetField.TAGS -> proposal?.tags == null
                StudioTargetField.PORTRAIT_STYLE -> proposal?.portraitStyle == null
                StudioTargetField.WORLDBOOK -> proposal?.worldbookEntries.isNullOrEmpty()
            }
        }.toSet()
    }

    private fun isClearStudioEditOrder(rawPrompt: String): Boolean {
        val text = rawPrompt.trim().lowercase()
        if (text.length < 5) return false
        if (isPureQuestionPrompt(text)) return false
        val targetRegex = Regex(
            """\b(?:bot|character|name|title|gender|pronouns?|intro|introduction|scene|setting|hook|premise|description|desc|bio|backstory|personality|appearance|looks|outfit|attire|traits|abilities|powers|must[-\s]?do(?:\s+rules?)?|directives?|requirements?|limitations?|boundaries|boundary|constraints?|restrictions?|prohibitions?|don'?ts|welcome|opening|greeting|starter|dialogue|example|sample|tags?|category|categories|portrait|style|color|theme|worldbook|lorebook|world\s+info|lore|entry|entries|factions?|teams?|rosters?|locations?|rules?|sheet|notes|it|this|that)\b"""
        )
        return studioOrderVerbRegex.containsMatchIn(text) && targetRegex.containsMatchIn(text)
    }
}
