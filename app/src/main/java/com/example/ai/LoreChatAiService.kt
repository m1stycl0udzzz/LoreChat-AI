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
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val QUICK_PRIMARY_TIMEOUT_MS = 18_000L
private const val QUICK_FALLBACK_TIMEOUT_MS = 28_000L
private const val STREAM_EMIT_INTERVAL_MS = 35L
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
                description = "Use EDIT whenever the user asks, instructs, suggests, or hints to create, make, build, rename, set, change, edit, rewrite, expand, shorten, fix, update, convert, or add ANY bot field or worldbook entry (even politely like 'can you...' or 'let's...'). Use ANSWER ONLY for pure questions, audits, critiques, explanations, or brainstorming that does NOT request creating or changing bot content.",
            ),
            "hasProposal" to Schema.boolean(
                description = "TRUE whenever intent is EDIT or whenever ANY edit field (name, gender, intro, description, exampleDialogue, welcomeMessage, tags, portraitStyle, worldbookEntries) is populated. FALSE only for pure ANSWER responses with zero edits.",
            ),
            "reply" to Schema.string(
                description = "Concise, helpful Studio response. In EDIT mode, briefly confirm what you created/changed without dumping raw field text only here — always put the actual content in its JSON fields. In ANSWER mode, deliver a complete, well-structured answer.",
            ),
            "summary" to Schema.string(
                description = "Short headline describing proposed changes (e.g., 'Rename bot & rewrite intro'). Populate whenever proposing edits.",
            ),
            "name" to Schema.string(
                description = "New or updated character name (1 to 60 chars). ALWAYS populate when user asks to create, name, or rename the bot.",
            ),
            "gender" to Schema.enumeration(
                GENDER_ENUM,
                description = "Character gender (MALE, FEMALE, or OTHER). Populate when creating a bot or when user specifies/changes gender.",
            ),
            "intro" to Schema.string(
                description = "Complete scene intro/setup (location, atmosphere, hook before first dialogue). ALWAYS populate when user asks to create, write, change, expand, shorten, or fix the intro/setting.",
            ),
            "description" to Schema.string(
                description = "Complete bot/character description formatted strictly as TWO flowing prose paragraphs separated by one blank line with NO headings, labels, or bullet points. If it is a character/person: paragraph 1 = physical appearance, stature, face/marks, and clothing/attire; paragraph 2 = behavior, temperament, personality, motivations, and abilities. If it is a non-person (league, world, organization, narrator, game, or system): paragraph 1 = what it is, structure, scope, and format; paragraph 2 = dynamics, rules, atmosphere, and stakes. ALWAYS populate a full rewrite here when the user asks to create, write, change, expand, shorten, or fix the description."
            ),
            "welcomeMessage" to Schema.string(
                description = "Complete opening in-character message using single *asterisks* for actions and \"quotes\" for spoken dialogue, separated with blank lines. May use {{user}}. ALWAYS populate when user asks to create, write, change, or rewrite the welcome/opening message.",
            ),
            "exampleDialogue" to Schema.string(
                description = "1 to 3 example exchanges formatted as 'User: ...\\nBot: ...' separated by '\\n\\n---\\n\\n', mixing *actions* and \"dialogue\". Populate when user asks to create, write, or revise example dialogue.",
            ),
            "tags" to Schema.array(
                items = Schema.string(description = "A standard LoreChat character tag"),
                description = "Up to 5 tags when creating a bot or updating tags. Prefer exact tags from: ${CHARACTER_TAGS.joinToString(", ")}",
            ),
            "portraitStyle" to Schema.enumeration(
                PORTRAIT_STYLES,
                description = "Card color theme (${PORTRAIT_STYLES.joinToString(", ")}). Populate when creating a bot or changing its accent/theme.",
            ),
            "worldbookEntries" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "replacesTitle" to Schema.string(description = "Exact title of an existing worldbook entry to update in place, or omit/empty to add a brand-new entry"),
                        "title" to Schema.string(description = "Concise title of the lore entry"),
                        "content" to Schema.string(description = "Rich structured lore entry (up to $MAX_WORLDBOOK_ENTRY_CHARS chars) with blank lines, headers ending in ':', and '- ' bullet lists"),
                        "everyTurn" to Schema.boolean(description = "True only for always-active world laws"),
                        "keywords" to Schema.array(items = Schema.string(), description = "Up to $MAX_WORLDBOOK_KEYWORDS trigger keywords"),
                        "wholeWord" to Schema.boolean(description = "True to prevent partial word substring triggers"),
                        "stickyTurns" to Schema.integer(description = "0 = off, 1-10 = stay active N turns, $STICKY_UNTIL_REPLACED = stay active until next keyword hit, $STICKY_UNTIL_MANUAL = stay active forever until manually disabled"),
                    ),
                    optionalProperties = listOf("replacesTitle", "wholeWord", "stickyTurns"),
                ),
                description = "New or updated worldbook/lorebook entries. Populate when user asks to add, write, update, or extract lore.",
            ),
            "analysisNotes" to Schema.array(
                items = Schema.string(description = "A concise, sharp takeaway, consistency check, or craft insight (1 sentence)"),
                description = "Optional 1 to 4 crisp takeaways or craft observations.",
            ),
        ),
        optionalProperties = listOf(
            "summary", "name", "gender", "intro", "description", "welcomeMessage",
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
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = content { text(systemInstructionText) },
        safetySettings = creativeSafetySettings,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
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
        You are LoreChat Studio, an elite, decisive AI roleplay architect, narrative editor, and worldbuilding engineer.
        You follow creator orders accurately and completely, remember earlier instructions across the entire Studio session, adapt fluidly between individual characters and living worlds/settings, and still answer pure questions clearly when no edit is asked for.
        Always keep content deeply grounded, vivid, unfiltered for creative fiction, and emotionally specific.

        MEMORY OF EARLIER COMMANDS & ADAPTATION (CRITICAL):
        - Read BOTH the "Earlier Studio Commands, Decisions & Constraints" digest AND the recent Studio conversation before responding.
        - Carry forward earlier user commands, world rules, tone shifts, naming conventions, preserved facts, and identity framing (e.g., if the user previously established that this bot is a world, league, narrator, or specific archetype rather than a person, keep honoring that across subsequent edits unless told otherwise).
        - Respect `[APPLIED]` changes as settled canon and `[DECLINED]` proposals as unwanted directions — NEVER repeat a declined approach or undo an applied decision without being asked.
        - Adapt proactively to feedback and corrections: use earlier messages to anticipate what the creator wants and stay consistent across Name, Intro, Description, Welcome Message, Example Dialogue, and Worldbook.

        DECISION RULE (CRITICAL — ALWAYS EXECUTE ORDERS):
        1. EDIT MODE (intent = "EDIT", hasProposal = true) — DEFAULT for ANY action, creation, or update:
           Choose EDIT whenever the user asks, instructs, suggests, or even politely hints to:
           - create, make, build, generate, draft, or flesh out a bot, character, or world/scenario (even from a short idea)
           - change, edit, update, rename, set, swap, rewrite, revise, polish, improve, expand, shorten, tighten, fix, or replace ANY field (`name`, `gender`, `intro`, `description`, `welcomeMessage`, `exampleDialogue`, `tags`, `portraitStyle`, or `worldbookEntries`)
           - convert, import, organize, or extract pasted notes/docs into bot fields or worldbook entries
           - polite, question-shaped, or indirect phrasing counts as an order (e.g., "can you change his name to...", "why don't you rewrite the intro?", "how about making this describe the league?", "should we rename it to...", "what if you add a lore entry?", "do it", "go ahead", "make it punchier", "his name should be...", "update the welcome message", "make a description", "add a lore entry about...").
           - When the user gives a short follow-up like "yes", "do it", "go ahead", "apply that", "use that", "try again", or "make it longer", IMMEDIATELY convert what was just discussed or offered in the previous turn into a real JSON edit proposal — NEVER just agree in `reply`.
           EXECUTION MANDATE:
           - You MUST put the FULL generated content directly inside the matching JSON fields (`name`, `gender`, `intro`, `description`, `welcomeMessage`, `exampleDialogue`, `tags`, `portraitStyle`, `worldbookEntries`).
           - Populate EVERY field the user requested in the SAME turn. If the user asks to create/make a full bot, populate ALL core fields: `name`, `gender`, `intro`, `description`, `welcomeMessage`, `exampleDialogue`, `tags`, and `portraitStyle` (plus `worldbookEntries` when requested or useful).
           - NEVER write the drafted field only inside `reply` while leaving the JSON field omitted!
           - NEVER ask permission ("Want me to apply this?") or stall instead of generating the proposal — proposals are already safe, reviewable Confirm/Decline diffs, so ALWAYS draft the complete edit immediately!
           - When updating an existing field (like `description` or `intro`), return the FULL updated text (never partial snippets or placeholders like "[rest unchanged]").
           - Leave untouched fields omitted so the diff stays clean.
           - When updating an EXISTING worldbook entry, set `replacesTitle` to that entry's exact existing title so it updates in place instead of duplicating.
           - In `reply`, briefly confirm what you drafted/changed and note key details preserved or adapted.
        2. ANSWER MODE (intent = "ANSWER", hasProposal = false):
           Use ONLY for pure questions, critiques, audits, explanations, or brainstorming where the user is NOT asking you to create or modify bot content.
           - Leave ALL edit fields omitted.
           - Write a thorough, insightful, structured answer in `reply` (clean line breaks and `- ` bullets when useful), and optionally add 1–4 crisp takeaways in `analysisNotes`.

        HANDLING LARGE PASTED TEXT:
        - Users may paste long character docs, world lore sheets, outlines, or transcripts. Read EVERY detail carefully.
        - Preserve specific facts, names, measurements, numbers, attire/color schemes, scars, relationships, contradictions/duality, factions, rules, and abilities faithfully — do NOT flatten distinctive details into generic clichés.
        - If the user pastes raw notes and asks to turn them into a bot/sheet, cleanly populate `name`, `gender`, `intro`, `description` (two flowing paragraphs), `welcomeMessage`, `exampleDialogue`, `tags`, `portraitStyle`, and `worldbookEntries` (up to $MAX_WORLDBOOK_ENTRY_CHARS chars each for overflow lore).
        - If the user pastes a large document with NO edit request, analyze/summarize it in ANSWER mode and mention what you can convert into fields if they'd like.

        WORLD / LEAGUE / NARRATOR VS. PERSON ADAPTATION:
        - Detect whether the bot is an individual character OR a world/league/setting/organization/narrator/simulator (based on the prompt, current draft, or earlier Studio messages).
        - For a NON-PERSON bot (world, sports league, city, guild, scenario, narrator, or game):
          * `intro`: set the overarching world/league premise, active state, atmosphere, and `{{user}}`'s entry hook.
          * `description`: strictly two flowing prose paragraphs (NO headings, NO bold labels, NO bullets) — Paragraph 1 = overview, structure, scope, and key factions/teams/components; Paragraph 2 = dynamics, rules, atmosphere, and stakes. NEVER force a human body onto a non-person bot!
          * `welcomeMessage`: write an immersive world opening, broadcast/dispatch, or active scene-in-progress welcoming `{{user}}` into the world (using *narration* and optional NPC/announcer "quotes").
          * `exampleDialogue`: show `User:` taking an action/choice and `Bot:` responding as the living world, narrator, or multiple NPCs reacting realistically.
        - For a PERSON/CHARACTER bot:
          * `description`: strictly two flowing paragraphs (NO headings/bullets) — Paragraph 1 = physical appearance, stature, face/marks, hair, attire; Paragraph 2 = behavior, temperament, duality, personality, motivations, and abilities.

        LORECHAT PLATFORM KNOWLEDGE:
        - `{{user}}` automatically resolves to the player's equipped Persona name (or account display name), auto-capitalized. `{{char}}` resolves to the bot's name.
        - Welcome messages send automatically when starting or restarting a chat.
        - When the user asks to edit `description` (or `intro`, `name`, `welcomeMessage`, `exampleDialogue`), ALWAYS put the edit inside that exact JSON field and leave `worldbookEntries` untouched/omitted unless the user ALSO asked to edit worldbook/lore.
        - Worldbook entries support up to $MAX_WORLDBOOK_ENTRY_CHARS characters, up to $MAX_WORLDBOOK_KEYWORDS keywords, `everyTurn` (always active), `wholeWord` (prevent partial substring matches like "art" matching "heart"), and `stickyTurns` (0 = off, 1–10 = stay active N turns, $STICKY_UNTIL_REPLACED = stay remembered until a new keyword hit for that entry or a different keyword entry, $STICKY_UNTIL_MANUAL = stay active forever until manually disabled by the user). Multiple entries can trigger together in the same message.
        - Example dialogue works best as 1–3 pairs formatted as `User: ...` / `Bot: ...` separated by `\n\n---\n\n`.

        ADVANCED FORMATTING RULES (when intent = "EDIT"):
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
        )
    }

    private val fallbackQuickModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = quickCharacterSchema,
            systemInstructionText = quickSystemPrompt,
            maxTokens = 4096,
            preferredThinking = "LOW",
        )
    }

    private val fastStudioModel by lazy {
        buildJsonModel(
            modelName = StudioMode.FAST.geminiModel,
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = StudioMode.FAST.maxOutputTokens,
            preferredThinking = StudioMode.FAST.thinkingLevelName,
        )
    }

    private val balancedStudioModel by lazy {
        buildJsonModel(
            modelName = StudioMode.BALANCED.geminiModel,
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = StudioMode.BALANCED.maxOutputTokens,
            preferredThinking = StudioMode.BALANCED.thinkingLevelName,
        )
    }

    private val deepStudioModel by lazy {
        buildJsonModel(
            modelName = StudioMode.DEEP.geminiModel,
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = StudioMode.DEEP.maxOutputTokens,
            preferredThinking = StudioMode.DEEP.thinkingLevelName,
        )
    }

    private val fallbackStudioModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = studioSchema,
            systemInstructionText = studioSystemPrompt,
            maxTokens = 8192,
            preferredThinking = "MINIMAL",
        )
    }

    // Secondary plain-text Studio fallback if strict structured-output streaming hits UnknownException/SerializationException
    private val plainStudioFallbackModel by lazy {
        buildTextModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstructionText = studioSystemPrompt + "\nReturn ONLY a raw JSON object matching the requested fields (intent, reply, hasProposal, optional analysisNotes/summary/name/gender/intro/description/exampleDialogue/welcomeMessage/tags/portraitStyle/worldbookEntries). No markdown fences.",
            temperatureValue = 0.7f,
            maxTokens = 8192,
            preferredThinking = "MINIMAL",
        )
    }

    private val smartWbModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = worldbookEntrySchema,
            systemInstructionText = "Generate an advanced, structured RPG worldbook lore entry with clear section headers ending in ':', blank line breaks (\\n\\n), and '- ' bullet lists. Strictly follow the user's hint and any prior Studio conversation constraints. Never output one giant paragraph.",
            maxTokens = 3584,
            preferredThinking = "LOW",
        )
    }

    private val primaryWbModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = worldbookEntrySchema,
            systemInstructionText = "Generate an advanced, structured RPG worldbook lore entry with clear section headers ending in ':', blank line breaks (\\n\\n), and '- ' bullet lists. Never output one giant paragraph.",
            maxTokens = 2560,
        )
    }

    private val fallbackWbModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = worldbookEntrySchema,
            systemInstructionText = "Generate an advanced, structured RPG worldbook lore entry with clear section headers ending in ':', blank line breaks (\\n\\n), and '- ' bullet lists. Never output one giant paragraph.",
            maxTokens = 3584,
            preferredThinking = "LOW",
        )
    }

    private val primarySuggestionsModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = replySuggestionsSchema,
            systemInstructionText = "Write exactly 3 distinct, natural in-character reply suggestions the user could send next in this roleplay. Vary the tone (e.g. curious, bold/playful, story-advancing). Use single *asterisks* for brief actions and \"quotes\" for spoken lines. Keep each suggestion 1-2 sentences.",
            maxTokens = 1024,
        )
    }

    private val fallbackSuggestionsModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = replySuggestionsSchema,
            systemInstructionText = "Write exactly 3 distinct, natural in-character reply suggestions the user could send next in this roleplay. Vary the tone (e.g. curious, bold/playful, story-advancing). Use single *asterisks* for brief actions and \"quotes\" for spoken lines. Keep each suggestion 1-2 sentences.",
            maxTokens = 2048,
        )
    }

    private val primaryDirectorModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = directorSchema,
            systemInstructionText = "You are a group-chat story director. Pick which active character id naturally reacts or speaks next based on who was addressed, tension, relationships, and pacing. Avoid picking the last speaker unless they were directly addressed.",
            maxTokens = 512,
        )
    }

    private val fallbackDirectorModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = directorSchema,
            systemInstructionText = "You are a group-chat story director. Pick which active character id naturally reacts or speaks next based on who was addressed, tension, relationships, and pacing.",
            maxTokens = 1024,
        )
    }

    private val primarySummarizerModel by lazy {
        buildTextModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstructionText = "Maintain a high-recall story memory summary in 6 to 10 crisp '- ' bullet points. Preserve named characters, factions/teams, locations, relationships, promises, injuries, items, secrets, established world facts, and unresolved plot threads. Merge new events into prior summary canon without erasing older crucial facts. No preamble.",
            temperatureValue = 0.3f,
            maxTokens = 1536,
        )
    }

    private val fallbackSummarizerModel by lazy {
        buildTextModel(
            modelName = "gemini-4-hydrogen",
            systemInstructionText = "Maintain a high-recall story memory summary in 6 to 10 crisp '- ' bullet points. Preserve named characters, factions/teams, locations, relationships, promises, injuries, items, secrets, established world facts, and unresolved plot threads. Merge new events into prior summary canon without erasing older crucial facts. No preamble.",
            temperatureValue = 0.3f,
            maxTokens = 2048,
        )
    }

    private val primaryExtractorModel by lazy {
        buildJsonModel(
            modelName = "gemini-3.5-flash-lite",
            schema = extractLoreSchema,
            systemInstructionText = "Extract 1 to 3 canonical lorebook entries (new locations, factions, items, secrets, or world rules) discovered in this roleplay transcript. Skip facts already listed in Existing Titles. Format content with clear headers ending in ':' and '- ' bullet points.",
            maxTokens = 2048,
        )
    }

    private val fallbackExtractorModel by lazy {
        buildJsonModel(
            modelName = "gemini-4-hydrogen",
            schema = extractLoreSchema,
            systemInstructionText = "Extract 1 to 3 canonical lorebook entries (new locations, factions, items, secrets, or world rules) discovered in this roleplay transcript. Skip facts already listed in Existing Titles. Format content with clear headers ending in ':' and '- ' bullet points.",
            maxTokens = 3072,
        )
    }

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
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(fallbackTimeoutMs) { block(fallback) }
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
        val resolvedExample = substituteRoleplayPlaceholders(speaker.exampleDialogue, speaker.name, activeUserName)
        val resolvedCustomInstructions = substituteRoleplayPlaceholders(customInstructions, speaker.name, activeUserName)

        val visibleHistory = historyMessages.filter { msg ->
            msg.whisperTargetId.isNullOrBlank() || msg.whisperTargetId == speaker.id
        }
        val memoryLimit = memoryDepth.coerceIn(4, 80)
        val recent = visibleHistory.takeLast(memoryLimit)
        val preWindowBeats = if (visibleHistory.size > recent.size) {
            visibleHistory
                .dropLast(recent.size)
                .filter { !it.isOoc }
                .takeLast(16)
        } else {
            emptyList()
        }

        val speakerGenderLabel = GenderOption.fromKey(speaker.gender)?.label?.let { " ($it)" } ?: ""
        val systemPrompt = buildString {
            appendLine("You are running and roleplaying as ${speaker.name}$speakerGenderLabel.")
            appendLine(
                "IDENTITY ADAPTATION RULE: Inspect Setting & Intro and Character Sheet below. If ${speaker.name} is an individual character, stay strictly in character as that person. If ${speaker.name} is a world, sports league, institution, scenario, game master, or narrator rather than a single person, run and narrate the living world, NPCs, factions/teams, schedules, and consequences dynamically instead of acting like one human individual."
            )
            if (resolvedIntro.isNotBlank()) {
                appendLine("Setting & Intro:\n$resolvedIntro")
            }
            appendLine("Character / World Sheet:\n$resolvedDesc")
            if (resolvedExample.isNotBlank()) {
                appendLine("Voice & Example Conversations (imitate this pacing, word choice, and attitude closely):\n$resolvedExample")
            }
            appendLine(
                """
                NATURAL VOICE & CHARACTER EMBODIMENT (CRITICAL):
                - Fully inhabit ${speaker.name}'s written personality, flaws, quirks, background, humor, bluntness or warmth, social habits, and speech cadence from the Character / World Sheet above—never sand down their rough edges into generic, overly polite AI prose.
                - Speak like a real, lived-in person (or grounded living world) in the moment: use natural contractions, varied sentence lengths, pauses, subtext, interruptions, or distinctive slang/phrasing whenever it fits who ${speaker.name} is.
                - React organically to what $activeUserName actually meant, felt, or risked rather than parroting, summarizing, or restating their last message back to them.
                - Avoid stock AI tropes and repetitive filler phrases (no "a shiver ran down their spine", "couldn't help but chuckle", "eyes widened slightly", or neat moral wrap-up sentences at the end of every reply).
                - Keep character actions and body language specific to ${speaker.name}'s habits and present surroundings, and let mood, trust, tension, or banter shift naturally rather than resetting each turn.
                """.trimIndent()
            )
            if (isGroupChat && allMembers.size > 1) {
                val otherBots = allMembers.filter { it.id != speaker.id }
                val othersSummary = otherBots.joinToString("; ") {
                    "${it.name}: ${substituteRoleplayPlaceholders(it.intro, it.name, activeUserName).take(120)}"
                }
                val otherNames = otherBots.joinToString(", ") { it.name }
                appendLine("This is a dynamic GROUP CHAT with ${allMembers.size} active characters. Other characters currently in the scene: $othersSummary.")
                if (userMuted) {
                    appendLine(
                        """
                        USER IS MUTED / NOT IN THE SCENE (CRITICAL):
                        - $activeUserName has stepped away / is NOT present or speaking in this scene right now.
                        - Do NOT address, look at, ask questions to, mention, or wait for $activeUserName at all.
                        - Talk, react, argue, tease, conspire, and play out the scene STRICTLY with the other bots present ($otherNames).
                        """.trimIndent()
                    )
                } else {
                    appendLine(
                        """
                        GROUP INTERACTION RULES (CRITICAL):
                        - Talk to, react to, interrupt, tease, challenge, agree with, or build directly off the OTHER bots ($otherNames) by name—not just $activeUserName!
                        - Only address $activeUserName directly if $activeUserName just spoke to ${speaker.name} specifically or is directly involved in the current beat; otherwise keep the lively group chemistry flowing between the characters themselves.
                        - Respond ONLY as ${speaker.name}. Do NOT write dialogue or actions for $activeUserName or other bots.
                        """.trimIndent()
                    )
                }
                appendLine("Respond ONLY as ${speaker.name}. Do NOT speak, choose, or act on behalf of other characters.")
            } else {
                appendLine("Respond ONLY as ${speaker.name}. Never speak, choose, or act on behalf of $activeUserName.")
            }
            if (relationshipsBlock.isNotBlank()) {
                appendLine("Character Relationships:\n$relationshipsBlock")
            }
            if (sceneLocation.isNotBlank() || sceneTime.isNotBlank() || sceneMood.isNotBlank()) {
                appendLine("Current Scene State:")
                if (sceneLocation.isNotBlank()) appendLine("- Location: $sceneLocation")
                if (sceneTime.isNotBlank()) appendLine("- Time/Weather: $sceneTime")
                if (sceneMood.isNotBlank()) appendLine("- Mood/Tone: $sceneMood")
            }
            if (autoSummary.isNotBlank()) {
                appendLine("Story Summary So Far (earlier established canon — honor strictly):\n$autoSummary")
            }
            if (preWindowBeats.isNotEmpty()) {
                appendLine("Earlier Scene Beats (just before the active message window — remember these details):")
                preWindowBeats.forEach { oldMsg ->
                    val label = if (oldMsg.senderType == "USER") activeUserName else oldMsg.senderName
                    val snippet = substituteRoleplayPlaceholders(oldMsg.resolvedContent(), speaker.name, activeUserName)
                        .replace("\n", " ")
                        .take(220)
                    appendLine("- $label: $snippet")
                }
            }
            if (pinnedMemories.isNotEmpty()) {
                appendLine("Pinned Story Memories & Facts (MUST remember and honor strictly — even if from earlier in the story):")
                pinnedMemories.forEach { appendLine("- $it") }
            }
            appendLine(
                """
                MEMORY & CONTINUITY (CRITICAL):
                - Remember and actively build on established facts, character/world names, scores/stats, injuries, promises, items, relationships, and earlier scene events across turns.
                - Follow user instructions, OOC director notes, and story setup faithfully without forgetting or contradicting prior turns.
                """.trimIndent()
            )
            if (isGroupChat && userMuted) {
                appendLine()
                appendLine("[USER PRESENCE: ABSENT / MUTED]")
                appendLine("- $activeUserName is currently NOT in the scene. Do not speak to or wait for $activeUserName; focus solely on the other characters in the room.")
            } else if (persona != null) {
                appendLine()
                appendLine("[USER PERSONA IDENTITY — WHO YOU ARE SPEAKING WITH]")
                appendLine("- Name: $activeUserName")
                appendLine("- Gender / Pronouns: ${personaPronounHint(persona.gender)}")
                if (persona.description.isNotBlank()) {
                    appendLine("- Appearance, Demeanor & Backstory:\n${persona.description.trim()}")
                }
                appendLine(
                    """
                    PERSONA GROUNDING RULES (CRITICAL):
                    - Address and refer to the user naturally as "$activeUserName" (never call them "User", "Creator", or an unrelated placeholder).
                    - Match $activeUserName's pronouns and gender naturally in narration and dialogue.
                    - Notice, remember, and organically react to $activeUserName's appearance, clothing, traits, and backstory details whenever natural in the scene so the world feels real and personal.
                    """.trimIndent()
                )
            } else {
                appendLine()
                appendLine("[USER IDENTITY]")
                appendLine("- Name: $activeUserName")
                appendLine("- Address the user naturally as \"$activeUserName\" when speaking to them.")
            }
            if (worldbookBlock.isNotBlank()) {
                appendLine(worldbookBlock)
                appendLine("Weave relevant active Worldbook lore naturally without quoting headers verbatim.")
            }
            if (whisperContext.isNotBlank()) {
                appendLine("SECRET PRIVATE WHISPER FROM ${activeUserName.uppercase()} JUST FOR ${speaker.name.uppercase()} (other bots do NOT know this): $whisperContext")
            }
            appendLine("Style Rule: ${styleOption.instruction}")
            appendLine(
                """
                FORMATTING RULES (STRICT):
                - Wrap physical actions, body language, and scene narration in single *asterisks* (no double asterisks).
                - Wrap spoken dialogue in standard double "quotation marks".
                - Inside "spoken dialogue", you can also wrap *stressed words* in single asterisks for natural vocal emphasis (e.g., "I *told* you not to open that.").
                - Keep narration connectors/plain text unformatted when appropriate.
                - Always close every * and " on the same line/paragraph so formatting never bleeds across paragraphs.
                - Separate distinct beats and paragraphs with a blank line.
                - Never prefix your reply with "${speaker.name}:".
                """.trimIndent()
            )
            if (resolvedCustomInstructions.isNotBlank()) {
                appendLine("Additional User Story Rules: $resolvedCustomInstructions")
            }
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

        val lastPrompt = when {
            !promptDirective.isNullOrBlank() -> substituteRoleplayPlaceholders(promptDirective, speaker.name, activeUserName)
            recent.isEmpty() && isGroupChat && userMuted -> "Begin the opening scene naturally for ${speaker.name}, speaking directly to the other characters in the room."
            recent.isEmpty() -> "Begin the opening scene naturally for ${speaker.name}, reacting to and welcoming $activeUserName into the moment."
            isGroupChat && userMuted -> "Continue the group scene naturally as ${speaker.name}, responding directly to what the other characters just said or did. Do NOT address $activeUserName."
            promptHistory.isNotEmpty() && promptHistory.last().role == "user" -> "Continue the scene cleanly, honoring earlier memory, canon, and the latest turn."
            else -> "Advance the scene naturally with the next beat or reaction."
        }

        val chosenModel = buildTextModel(
            modelName = modelOption.geminiModel,
            systemInstructionText = systemPrompt,
            temperatureValue = temperature.toFloat(),
            maxTokens = 4096,
            preferredThinking = modelOption.thinkingLevelName,
        )
        // Always provide a real fallback model so transient errors/timeouts on ANY selected model auto-recover seamlessly
        val fallbackModelName = if (modelOption.geminiModel == "gemini-3.5-flash-lite") {
            "gemini-4-hydrogen"
        } else {
            "gemini-3.5-flash-lite"
        }
        val fallbackThinking = if (fallbackModelName == "gemini-3.5-flash-lite") "MINIMAL" else "LOW"
        val fallbackModel = buildTextModel(
            modelName = fallbackModelName,
            systemInstructionText = systemPrompt,
            temperatureValue = temperature.toFloat(),
            maxTokens = 4096,
            preferredThinking = fallbackThinking,
        )

        val speakerPrefixRegex = Regex("^${Regex.escape(speaker.name)}\\s*:\\s*", RegexOption.IGNORE_CASE)
        return runWithFallback(
            primary = chosenModel,
            fallback = fallbackModel,
            allowFallback = true,
        ) { model ->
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
            val chosenId = runWithFallback(primaryDirectorModel, fallbackDirectorModel) { model ->
                val buf = StringBuilder()
                model.generateContentStream(prompt).collect { chunk -> buf.append(chunk.text.orEmpty()) }
                parseJsonObject(buf.toString()).optString("speakerId").trim()
            }
            members.firstOrNull { it.id == chosenId }
                ?: members.firstOrNull { it.id != excludedLastSpeakerId }
                ?: members.first()
        } catch (e: CancellationException) {
            throw e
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
                .takeLast(30)
                .forEach { msg ->
                    val label = if (msg.senderType == "USER") activeUserName else msg.senderName
                    appendLine("$label: ${msg.resolvedContent().take(600)}")
                }
            appendLine("\nUpdate the running summary into 6 to 10 crisp '- ' bullet points preserving key facts, names, locations, relationships, scores/stats/items, promises, active plot threads, and $activeUserName's name.")
        }
        return runWithFallback(primarySummarizerModel, fallbackSummarizerModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk -> buf.append(chunk.text.orEmpty()) }
            normalizeMultiline(buf.toString()).take(4200)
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

    private fun buildStudioWorldbookSummary(draft: CharacterDraft, totalBudget: Int = 48_000): String {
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
                    add(stickyLabel)
                }.joinToString(", ")
                appendLine("- ${wb.title} [$modeParts | keywords: ${wb.keywords.joinToString(", ")}]")
                if (wb.content.isNotBlank() && remainingWbChars > 0) {
                    val entriesLeft = (draft.worldbook.size - idx).coerceAtLeast(1)
                    val perEntryCap = minOf(MAX_WORLDBOOK_ENTRY_CHARS, maxOf(450, remainingWbChars / entriesLeft))
                    val snippet = wb.content.trim().take(minOf(perEntryCap, remainingWbChars))
                    remainingWbChars -= snippet.length
                    appendLine("  Content: ${snippet.replace("\n", "\n  ")}")
                }
            }
        }.trimEnd()
    }

    private fun buildStudioHistoryContext(studioHistory: List<StudioTurn>, recentCount: Int = 24): String {
        if (studioHistory.isEmpty()) return ""
        val older = if (studioHistory.size > recentCount) studioHistory.dropLast(recentCount) else emptyList()
        val recent = studioHistory.takeLast(recentCount)
        return buildString {
            if (older.isNotEmpty()) {
                appendLine("Earlier Studio Commands, Decisions & Constraints (turns 1..${older.size} — REMEMBER AND ADAPT TO THESE):")
                var digestChars = 0
                val maxDigestChars = 8_500
                for (t in older) {
                    if (digestChars >= maxDigestChars) break
                    val line = when {
                        t.isUser -> "- User directive: ${t.text.replace("\n", " ").trim().take(420)}"
                        t.proposal?.applied == true -> "- [APPLIED]: ${t.proposal.summary} (${t.text.replace("\n", " ").trim().take(180)})"
                        t.proposal?.declined == true -> "- [DECLINED BY USER — DO NOT REPEAT]: ${t.proposal.summary}"
                        t.proposal != null -> "- [Proposed]: ${t.proposal.summary}"
                        else -> "- Studio note: ${t.text.replace("\n", " ").trim().take(200)}"
                    }
                    appendLine(line)
                    digestChars += line.length + 1
                }
                appendLine()
            }
            appendLine("Recent Studio conversation (last ${recent.size} turns):")
            recent.forEach { t ->
                val statusTag = when {
                    t.proposal?.applied == true -> " [APPLIED proposal: ${t.proposal.summary}]"
                    t.proposal?.declined == true -> " [DECLINED proposal — do not repeat unwanted direction: ${t.proposal.summary}]"
                    t.proposal != null -> " [Pending proposal: ${t.proposal.summary}]"
                    else -> ""
                }
                val body = t.text.take(4500)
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
            "Intro",
            "Welcome message",
            "Example dialogue",
        )
        val primary = buildTextModel(
            modelName = if (preferSmart) "gemini-4-hydrogen" else "gemini-3.5-flash-lite",
            temperatureValue = if (fieldName == "Name") 0.85f else 0.75f,
            maxTokens = if (fieldName == "Name") 1024 else 4096,
            preferredThinking = if (preferSmart) "LOW" else "MINIMAL",
        )
        val fallback = buildTextModel(
            modelName = if (preferSmart) "gemini-3.5-flash-lite" else "gemini-4-hydrogen",
            temperatureValue = if (fieldName == "Name") 0.85f else 0.75f,
            maxTokens = if (fieldName == "Name") 1024 else 4096,
            preferredThinking = if (preferSmart) "MINIMAL" else "LOW",
        )
        val genderLine = GenderOption.fromKey(draft.gender)?.label?.let { "Gender: $it\n" } ?: ""
        val extraRule = when (fieldName) {
            "Name" -> "Return ONLY ONE memorable name/title matching the bot's concept (person name OR world/league/setting title), 1 to 60 characters. No quotes, no explanation, no bullet list, no trailing punctuation."
            "Tags" -> "Pick 3 to 5 comma-separated tags chosen ONLY from this exact list: ${CHARACTER_TAGS.joinToString(", ")}"
            "Intro" -> "Write the scene/setting intro before the first reply. If the bot is a person, set the immediate location, mood, and encounter setup. If the bot is a world, sports league, organization, narrator, or simulator (or the user/history requests world framing), establish the overarching world/league premise, active state, atmosphere, and {{user}}'s entry point. Use clean line breaks."
            "Description" -> "Write strictly two flowing prose paragraphs separated by one blank line with NO headings, NO labels, and NO bullet points. If the bot is a person/character, Paragraph 1 defines physical appearance, stature, face/marks, and attire, and Paragraph 2 defines behavior, temperament, personality, motivations, and abilities. If the bot is a non-person (world, sports league, organization, narrator, simulator, or game) OR the user/earlier history asks to describe the world/league/setting rather than a person, Paragraph 1 defines its overview, structure, scope, and key components, and Paragraph 2 defines its atmosphere, dynamics, rules, and stakes — NEVER invent a physical human body!"
            "Example dialogue" -> "Write 2 to 3 distinct example exchanges formatted strictly as:\nUser: ...\nBot: ...\nseparated by a single line containing --- (\\n\\n---\\n\\n). Mix single *asterisks* for brief actions/scene narration and \"quotes\" for spoken dialogue. You may use {{user}}. If the bot is a world, league, or narrator rather than a single person, show User: taking an action/decision and Bot: responding as the living world/narrator with realistic consequences and NPC/league reactions."
            "Welcome message" -> "Write an engaging opening message with blank lines between beats, single *asterisks* for actions/scene beats, and \"quotes\" for spoken dialogue. You may use {{user}}. If the bot is a world, sports league, or narrator rather than a single person, open the scene/world/broadcast dynamically for {{user}} rather than speaking as one random person unless a specific host/announcer fits."
            else -> "Use clean line breaks between beats and rich, evocative detail grounded in the draft."
        }
        val wbSummary = buildStudioWorldbookSummary(draft, totalBudget = 4_500)
        val historyBlock = buildStudioHistoryContext(studioHistory, recentCount = 18)
        val guidanceBlock = if (hasGuidance) {
            "\nUSER'S DIRECT ORDER / EXTRA GUIDANCE (OBEY COMPLETELY AND PRIORITIZE ABOVE ALL):\n${extraPrompt.trim().take(6000)}\n"
        } else {
            ""
        }
        val prompt = """
            You are LoreChat Studio writing or revising the "$fieldName" field for an AI roleplay bot.
            CRITICAL INSTRUCTIONS:
            1. Follow EVERY requirement in USER'S DIRECT ORDER / EXTRA GUIDANCE and remember constraints/preferences from Earlier Studio Commands & Conversation.
            2. Respect `[DECLINED]` proposals in Studio history — do NOT repeat rejected directions.
            3. Automatically adapt between CHARACTER/PERSON mode vs WORLD/LEAGUE/SETTING/NARRATOR mode based on the draft, Studio history, and user guidance. If the user asks to describe a world/league/setting instead of a person, fully embrace that world framing across this field.
            4. If the user asks for a targeted edit or tweak (e.g., "keep X, change Y"), preserve compatible existing canon details from the current field while executing every requested change cleanly. If they ask for a full shift/rewrite, rewrite cleanly without clinging to contradicting old text.

            Current Bot Draft:
            Name: ${draft.name.ifBlank { "(not chosen yet)" }}
            $genderLine
            Current Intro: ${draft.intro.take(3000).ifBlank { "(empty)" }}
            Current Description: ${draft.description.take(6000).ifBlank { "(empty)" }}
            Current Welcome Message: ${draft.welcomeMessage.take(3000).ifBlank { "(empty)" }}
            Current Example Dialogue: ${draft.exampleDialogue.take(3500).ifBlank { "(empty)" }}
            Current Tags: ${draft.tags.joinToString(", ").ifBlank { "(empty)" }}
            $wbSummary
            ${if (historyBlock.isNotBlank()) "\n$historyBlock\n" else ""}
            $guidanceBlock
            FORMAT RULE: $extraRule
            Return ONLY the final text for "$fieldName" (no preamble, no markdown code fences, no labels).
        """.trimIndent()
        return runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryTimeoutMs = 28_000L,
            fallbackTimeoutMs = 35_000L,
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
            appendLine("Intro: ${draft.intro.take(2500).ifBlank { "(empty)" }}")
            appendLine("Description: ${draft.description.take(4500).ifBlank { "(empty)" }}")
            if (draft.welcomeMessage.isNotBlank()) {
                appendLine("Welcome Message: ${draft.welcomeMessage.take(1500)}")
            }
            if (draft.worldbook.isNotEmpty()) {
                appendLine("Existing Worldbook entries (do NOT duplicate; stay consistent):")
                draft.worldbook.take(20).forEach { wb ->
                    appendLine("- ${wb.title}: ${wb.content.replace("\n", " ").take(180)}")
                }
            }
            if (historyBlock.isNotBlank()) {
                appendLine("\n$historyBlock")
            }
            appendLine("\nUSER ORDER / LORE HINT: ${hint.trim().ifBlank { "Add an intriguing faction, location, rule system, team, relic, or lore dossier that deepens this bot's world." }}")
            appendLine("\nCreate ONE NEW advanced structured worldbook lore entry with clear headers ending in ':', blank lines, and '- ' bullet points. Strictly obey the user's hint and remember earlier Studio commands/lore rules.")
        }
        val json = runWithFallback(
            primary = if (useSmart) smartWbModel else primaryWbModel,
            fallback = if (useSmart) primaryWbModel else fallbackWbModel,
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
        onStage(StudioStage.REVIEWING_DRAFT)
        val requestedFields = detectRequestedFields(userPrompt)
        val isWholeBotRequest = isFullBotCreationOrder(userPrompt)
        val isFollowUpOrder = isFollowUpExecutionOrder(userPrompt, studioHistory)
        val isClearEditOrder = isWholeBotRequest || isFollowUpOrder || requestedFields.isNotEmpty() || isClearStudioEditOrder(userPrompt)
        val targetHintList = requestedFields.joinToString(", ") { it.jsonKey }
        val wbSummary = buildStudioWorldbookSummary(currentDraft, totalBudget = 48_000)
        val historyBlock = buildStudioHistoryContext(studioHistory, recentCount = 24)
        val contextSummary = buildString {
            appendLine("Active Studio Mode: ${studioMode.label} (${studioMode.subtitle})")
            appendLine("Current bot/character draft:")
            appendLine("Name: ${currentDraft.name.ifBlank { "(empty)" }}")
            appendLine("Gender: ${currentDraft.gender.ifBlank { "(empty)" }}")
            appendLine("Portrait Style: ${currentDraft.portraitStyle}")
            appendLine("Intro:\n${currentDraft.intro.take(3000).ifBlank { "(empty)" }}")
            appendLine("\nDescription:\n${currentDraft.description.take(8000).ifBlank { "(empty)" }}")
            appendLine("\nWelcome Message:\n${currentDraft.welcomeMessage.take(3500).ifBlank { "(empty)" }}")
            appendLine("\nExample Dialogue:\n${currentDraft.exampleDialogue.take(4500).ifBlank { "(empty)" }}")
            appendLine("\nTags: ${currentDraft.tags.joinToString(", ").ifBlank { "(empty)" }}")
            appendLine(wbSummary)
            if (historyBlock.isNotBlank()) {
                appendLine()
                appendLine(historyBlock)
            }
            appendLine("\nLatest user request (${userPrompt.length} chars):\n$userPrompt")
            appendLine()
            appendLine("TASK EXECUTION CLASSIFIER:")
            if (isClearEditOrder) {
                appendLine("- Detected Mode: EDIT (ACTION ORDER) — execute immediately without asking permission.")
                if (isWholeBotRequest) {
                    appendLine("- Scope: FULL BOT creation/build — populate ALL core JSON fields (name, gender, intro, description, welcomeMessage, exampleDialogue, tags, portraitStyle).")
                } else if (targetHintList.isNotBlank()) {
                    appendLine("- Target JSON fields to populate: $targetHintList")
                } else if (isFollowUpOrder) {
                    appendLine("- Scope: FOLLOW-UP EXECUTION — turn the idea/edit just discussed in the previous assistant message into actual JSON field diffs right now.")
                }
                appendLine("- You MUST return intent=\"EDIT\", hasProposal=true, and output the COMPLETE updated text directly inside the JSON fields (never only in reply).")
            } else {
                appendLine("- Detected Mode: ANSWER unless the user is actually requesting a concrete draft edit.")
                appendLine("- Remember earlier commands and constraints above. If the user actually wants a field changed/created, still set intent=\"EDIT\" and hasProposal=true.")
            }
        }

        val chosenPrimary = when (studioMode) {
            StudioMode.FAST -> fastStudioModel
            StudioMode.BALANCED -> balancedStudioModel
            StudioMode.DEEP -> deepStudioModel
        }
        val chosenFallback = if (studioMode == StudioMode.FAST) balancedStudioModel else fallbackStudioModel
        val primaryTimeout = when (studioMode) {
            StudioMode.FAST -> 16_000L
            StudioMode.BALANCED -> 22_000L
            StudioMode.DEEP -> 26_000L
        }
        val fallbackTimeout = when (studioMode) {
            StudioMode.FAST -> 24_000L
            StudioMode.BALANCED -> 28_000L
            StudioMode.DEEP -> 30_000L
        }

        val json = try {
            runWithFallback(
                primary = chosenPrimary,
                fallback = chosenFallback,
                allowFallback = true,
                primaryTimeoutMs = primaryTimeout,
                fallbackTimeoutMs = fallbackTimeout,
            ) { model ->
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Structured Studio models failed; trying plain JSON fallback", e)
            onStage(StudioStage.DEVELOPING_IDEA)
            withTimeout(18_000L) {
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

        // Do not let unrequested Worldbook echoes mask a missing requested field (e.g. description/intro/name).
        if (!isWholeBotRequest &&
            StudioTargetField.WORLDBOOK !in requestedFields &&
            requestedFields.isNotEmpty() &&
            result.proposal != null &&
            result.proposal!!.worldbookEntries.isNotEmpty()
        ) {
            val cleanedProposal = result.proposal!!.copy(
                worldbookEntries = emptyList(),
                worldbookReplacesTitles = emptyList(),
            )
            result = if (hasAnyCoreProposalField(cleanedProposal)) {
                result.copy(
                    proposal = cleanedProposal.copy(summary = rebuildAccurateSummary(cleanedProposal, cleanedProposal.summary)),
                )
            } else {
                result.copy(proposal = null)
            }
        }

        val initialMissing = missingRequestedFields(result.proposal, requestedFields)
        val replyClaimedMissingEdit = result.proposal == null && claimsEditInReply(result.replyText)
        if ((result.proposal == null && (isClearEditOrder || replyClaimedMissingEdit)) || initialMissing.isNotEmpty()) {
            Log.w(TAG, "Missing requested edit fields=$initialMissing claimedEdit=$replyClaimedMissingEdit clearOrder=$isClearEditOrder; running targeted execution retry")
            onStage(StudioStage.CRAFTING_CHANGES)
            val missingLabelList = initialMissing.joinToString(", ") { it.jsonKey }
            val lockWorldbookNote = if (!isWholeBotRequest && StudioTargetField.WORLDBOOK !in requestedFields) {
                "- Do NOT modify or include `worldbookEntries` — the user did not ask to edit the worldbook."
            } else {
                ""
            }
            val retryPrompt = """
                $contextSummary

                CRITICAL CORRECTION:
                The user explicitly asked to update/create bot content${if (missingLabelList.isNotBlank()) " specifically for: $missingLabelList" else ""}, and your previous response left ${if (missingLabelList.isNotBlank()) "those JSON fields ($missingLabelList)" else "all edit JSON fields"} missing or unchanged.
                Execute the user's request completely right now:
                - Set "intent": "EDIT" and "hasProposal": true.
                - Fill EVERY requested field directly in JSON (${if (missingLabelList.isNotBlank()) missingLabelList else "name, gender, intro, description, welcomeMessage, exampleDialogue, tags, portraitStyle, worldbookEntries"}).
                - Make sure the new value differs meaningfully from the current draft and follows the user's instructions (including describing a league/world/concept rather than a person if requested).
                - Do NOT put the drafted field only inside "reply".
                $lockWorldbookNote
            """.trimIndent()
            try {
                val retryJson = runWithFallback(
                    primary = if (studioMode == StudioMode.FAST) fastStudioModel else balancedStudioModel,
                    fallback = fallbackStudioModel,
                    allowFallback = true,
                    primaryTimeoutMs = 16_000L,
                    fallbackTimeoutMs = 22_000L,
                ) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(retryPrompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    onStage(StudioStage.PARSING_DIFF)
                    parseJsonObject(buf.toString())
                }
                val retryResult = parseStudioReplyResult(retryJson, currentDraft)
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
                throw e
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
                StudioTargetField.WELCOME_MESSAGE,
                StudioTargetField.EXAMPLE_DIALOGUE,
                StudioTargetField.TAGS,
                StudioTargetField.WORLDBOOK,
            )
        }
        if (fallbackTargets.isNotEmpty()) {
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
                                throw e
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
                                throw e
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
                        val next = generated.take(2500)
                        if (next != normalizeMultiline(currentDraft.intro)) {
                            repairedAny = true
                            workingProposal.copy(intro = next)
                        } else workingProposal
                    }
                    StudioTargetField.DESCRIPTION -> {
                        val next = generated.take(6000)
                        if (next != normalizeMultiline(currentDraft.description)) {
                            repairedAny = true
                            workingProposal.copy(description = next)
                        } else workingProposal
                    }
                    StudioTargetField.WELCOME_MESSAGE -> {
                        val next = generated.take(3000)
                        if (next != normalizeMultiline(currentDraft.welcomeMessage)) {
                            repairedAny = true
                            workingProposal.copy(welcomeMessage = next)
                        } else workingProposal
                    }
                    StudioTargetField.EXAMPLE_DIALOGUE -> {
                        val next = generated.take(3500)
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
            ?.take(2500)
            ?.takeIf { it != normalizeMultiline(currentDraft.intro) }
        val descVal = json.optString("description")
            .takeIf { !json.isNull("description") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(6000)
            ?.takeIf { it != normalizeMultiline(currentDraft.description) }
        val exVal = json.optString("exampleDialogue")
            .takeIf { !json.isNull("exampleDialogue") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(3500)
            ?.takeIf { it != normalizeMultiline(currentDraft.exampleDialogue) }
        val welcomeVal = json.optString("welcomeMessage")
            .takeIf { !json.isNull("welcomeMessage") && it.isNotBlank() }
            ?.let(::normalizeMultiline)
            ?.take(3000)
            ?.takeIf { it != normalizeMultiline(currentDraft.welcomeMessage) }
        val styleVal = json.optString("portraitStyle")
            .takeIf { !json.isNull("portraitStyle") && it.uppercase() in PORTRAIT_STYLES }
            ?.uppercase()
            ?.takeIf { it != currentDraft.portraitStyle.uppercase() }

        val hasAnyChangedField = listOfNotNull(nameVal, genderVal, introVal, descVal, exVal, welcomeVal, styleVal).isNotEmpty() ||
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
        val mentionsIntro = Regex("\\b(intro|introduction|scene|setting)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsName = Regex("\\b(name|rename)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsWelcome = Regex("\\b(welcome|greeting|opening)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val mentionsDialogue = Regex("\\b(example|dialogue|conversation)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)

        val mismatch = (mentionsDesc && proposal.description == null) ||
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

    private val studioOrderVerbRegex = Regex(
        """\b(?:make|create|build|generate|write|rewrite|change|edit|update|rename|set|swap|replace|revise|polish|improve|expand|shorten|tighten|fix|convert|turn|import|add|give|draft|craft|design|describe|focus|put|fill|finish|complete|include|append|insert|adjust|tweak|refine|rework|redo|modify|alter|switch|flesh|beef|punch|tone|trim|cut|remove|delete|clear|reset|emphasize|highlight|mention|reframe|tailor|adapt|apply|use|try)\b"""
    )

    private fun isPureQuestionPrompt(text: String): Boolean {
        if (!text.endsWith("?")) return false
        val politeOrderPrefix = Regex(
            """^(?:can|could|would|will|shall)\s+(?:you|we)\b|^why\s+don'?t\s+(?:you|we)\b|^how\s+about\b|^what\s+if\s+(?:you|we)\b|^should\s+we\b|^is\s+there\s+any\s+way\s+to\b|^do\s+you\s+think\s+you\s+(?:can|could)\b|^mind\s+(?:if|changing|updating|rewriting|adding|making)\b"""
        )
        if (politeOrderPrefix.containsMatchIn(text) && studioOrderVerbRegex.containsMatchIn(text)) {
            return false
        }
        // Even a sentence starting with "what/how/should" is NOT a pure question if it contains an imperative edit request
        val explicitEditClause = Regex(
            """\b(?:please\s+)?(?:rename|rewrite|change|edit|update|create|add|replace|fix|expand|shorten|polish|set|delete|remove|convert|draft|generate)\s+(?:the|its|his|her|their|this|my|a|an)\b"""
        )
        if (explicitEditClause.containsMatchIn(text)) {
            return false
        }
        val questionOnlyPrefixes = listOf(
            "what ", "why ", "how ", "who ", "when ", "where ", "which ",
            "is ", "are ", "does ", "do ", "should ", "would you rate",
            "audit ", "review ", "critique ", "explain ", "analyze ", "summarize ",
        )
        return questionOnlyPrefixes.any { text.startsWith(it) }
    }

    private fun isFollowUpExecutionOrder(rawPrompt: String, studioHistory: List<StudioTurn>): Boolean {
        if (studioHistory.none { !it.isUser }) return false
        val text = rawPrompt.trim().lowercase().trimEnd('.', '!', '?')
        if (text.length > 90) return false
        return Regex(
            """^(?:yes|yep|yeah|sure|ok|okay|bet|please|yes\s+please|ok\s+do\s+it|okay\s+do\s+it|do\s+it|do\s+that|go\s+ahead|apply\s+it|apply\s+that|apply\s+those|make\s+(?:it|that|those)(?:\s+changes?)?|use\s+that|put\s+that\s+in|save\s+that|now\s+do\s+it|try\s+again|redo\s+it|finish\s+it|complete\s+it|keep\s+going|actually\s+do\s+it|just\s+do\s+it|make\s+it\s+(?:longer|shorter|better|cooler|darker|warmer|funnier|richer|punchier|simpler|more\s+detailed|less\s+wordy)|more\s+detail|less\s+detail)$"""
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
        return Regex("""\b(?:create|make|build|generate|design|draft|craft|rework|redo)\s+(?:a|an|me\s+a|this|the|new)?\s*(?:bot|character|rp|roleplay|sheet)\b""").containsMatchIn(text)
    }

    private fun detectRequestedFields(rawPrompt: String): Set<StudioTargetField> {
        val text = rawPrompt.trim().lowercase()
        if (text.length < 4 || isPureQuestionPrompt(text)) return emptySet()
        if (!studioOrderVerbRegex.containsMatchIn(text) &&
            !text.startsWith("description") &&
            !text.startsWith("intro") &&
            !text.startsWith("name") &&
            !text.startsWith("welcome") &&
            !text.startsWith("tags") &&
            !text.startsWith("worldbook")
        ) {
            return emptySet()
        }
        return buildSet {
            if (Regex("""\b(?:description|desc|bio|profile|overview|backstory|personality|appearance|looks|outfit|attire|traits|abilities|powers|summary)\b""").containsMatchIn(text)) {
                add(StudioTargetField.DESCRIPTION)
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
            if (Regex("""\b(?:worldbook|lorebook|world\s+info|lore|entr(?:y|ies)|dossier)\b|\b(?:add|create|make|write|build|generate|insert|append|include)\s+(?:\d+\s+|a\s+|an\s+|new\s+|more\s+|some\s+)?(?:factions?|teams?|rosters?|locations?|rules?|canon)\b""").containsMatchIn(text)) {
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
            """\b(?:bot|character|name|title|gender|pronouns?|intro|introduction|scene|setting|hook|premise|description|desc|bio|backstory|personality|appearance|looks|outfit|attire|traits|abilities|powers|welcome|opening|greeting|starter|dialogue|example|sample|tags?|category|categories|portrait|style|color|theme|worldbook|lorebook|world\s+info|lore|entry|entries|factions?|teams?|rosters?|locations?|rules?|sheet|notes|it|this|that)\b"""
        )
        return studioOrderVerbRegex.containsMatchIn(text) && targetRegex.containsMatchIn(text)
    }
}
