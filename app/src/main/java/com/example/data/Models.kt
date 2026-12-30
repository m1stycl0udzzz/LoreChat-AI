package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import java.util.UUID

data class TagCategory(
    val name: String,
    val tags: List<String>,
)

val TAG_CATEGORIES: List<TagCategory> = listOf(
    TagCategory(
        name = "Genre & Setting",
        tags = listOf(
            "Romance", "Dark Romance", "Drama", "Fantasy", "Urban Fantasy",
            "Sci-Fi", "Cyberpunk", "Space Opera", "Adventure", "Mystery",
            "Supernatural", "Paranormal", "Horror", "Crime", "Noir",
            "Slice of life", "Comedy", "School", "College", "Coming of Age",
            "Conflict", "Roleplay", "RPG", "Historical", "Medieval",
            "Victorian", "Post-Apocalyptic", "Sports", "Action", "Thriller",
            "Isekai", "Mythology", "Steampunk", "Western", "Military",
        ),
    ),
    TagCategory(
        name = "Personality",
        tags = listOf(
            "Playful", "Loyal", "Possessive", "Emotional", "Kind",
            "Protective", "Secretive", "Affectionate", "Teasing", "Shy",
            "Gentle", "Strong-willed", "Introverted", "Extroverted", "Seductive",
            "Manipulative", "Arrogant", "Hostile", "Intelligent", "Dominant",
            "Submissive", "Jealous", "Witty", "Stoic", "Chaotic",
            "Tsundere", "Yandere", "Kuudere", "Charming", "Sarcastic",
            "Flirtatious", "Clingy", "Cold", "Warm", "Brooding",
        ),
    ),
    TagCategory(
        name = "Dynamic & Role",
        tags = listOf(
            "Love Interest", "Potential Love", "Friendship", "Best Friend", "Childhood Friend",
            "Stranger", "Enemy", "Rival", "Roommate", "Neighbor",
            "Spouse", "Romantic Partner", "Girlfriend", "Boyfriend", "Ex",
            "Protector", "Captor", "Forbidden Love", "Mentor", "Student",
            "Hero", "Villain", "Anti-Hero", "Boss", "Coworker",
            "Royalty", "Knight", "Bodyguard", "Detective", "Mage",
            "Vampire", "Werewolf", "Demon", "Angel", "Android",
            "Family", "Parent", "Sibling", "Young Adult", "CEO",
        ),
    ),
    TagCategory(
        name = "Tone & Tropes",
        tags = listOf(
            "Slow Burn", "Enemies to Lovers", "Friends to Lovers", "Found Family", "Fake Dating",
            "Forced Proximity", "Hurt / Comfort", "Angst", "Fluff", "Wholesome",
            "Grumpy x Sunshine", "Second Chance", "Secret Identity", "Age Gap", "Opposites Attract",
            "Soulmates", "Time Travel", "Amnesia", "Redemption Arc", "BL", "GL",
        ),
    ),
)

val CHARACTER_TAGS: List<String> = TAG_CATEGORIES.flatMap { it.tags }.distinct()

val PORTRAIT_STYLES = listOf("EMBER", "TEAL", "GOLD", "PLUM", "ROSE", "INDIGO")

enum class GenderOption(val key: String, val label: String, val symbol: String) {
    MALE("MALE", "Male", "♂"),
    FEMALE("FEMALE", "Female", "♀"),
    OTHER("OTHER", "Other", "⚧");

    companion object {
        fun fromKey(raw: String?): GenderOption? =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) }
    }
}

enum class PortraitStyle(val key: String, val letter: String, val label: String) {
    EMBER("EMBER", "E", "Ember"),
    TEAL("TEAL", "T", "Teal"),
    GOLD("GOLD", "G", "Gold"),
    PLUM("PLUM", "P", "Plum"),
    ROSE("ROSE", "R", "Rose"),
    INDIGO("INDIGO", "I", "Indigo"),
    CUSTOM("CUSTOM", "C", "Photo");

    companion object {
        fun fromKey(raw: String): PortraitStyle =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: PLUM
    }
}

enum class ChatModelOption(
    val key: String,
    val label: String,
    val subtitle: String,
    val geminiModel: String,
    val badge: String,
    val thinkingLevelName: String,
) {
    BOLT_LITE(
        key = "BOLT_LITE",
        label = "Bolt Lite",
        subtitle = "Instant replies for brisk back-and-forth",
        geminiModel = "gemini-3.5-flash-lite",
        badge = "Instant",
        thinkingLevelName = "MINIMAL",
    ),
    SPARK_RP(
        key = "SPARK_RP",
        label = "Spark RP",
        subtitle = "Quick replies with stronger character continuity",
        geminiModel = "gemini-3.5-flash-lite",
        badge = "Fast",
        thinkingLevelName = "LOW",
    ),
    HYDROGEN(
        key = "HYDROGEN",
        label = "Hydrogen",
        subtitle = "Balanced prose, nuance & rich memory",
        geminiModel = "gemini-4-hydrogen",
        badge = "Balanced",
        thinkingLevelName = "LOW",
    ),
    HYDROGEN_STORY(
        key = "HYDROGEN_STORY",
        label = "Hydrogen Story",
        subtitle = "Deeper pacing, subtext & layered emotion",
        geminiModel = "gemini-4-hydrogen",
        badge = "Narrative",
        thinkingLevelName = "MEDIUM",
    ),
    FLASH_PRO(
        key = "FLASH_PRO",
        label = "Flash 3.8",
        subtitle = "Expressive scenes & sharper lore recall",
        geminiModel = "gemini-3.8-flash",
        badge = "Expressive",
        thinkingLevelName = "LOW",
    ),
    FLASH_NOVEL(
        key = "FLASH_NOVEL",
        label = "Flash 3.8 Novel",
        subtitle = "Cinematic storytelling for dramatic arcs",
        geminiModel = "gemini-3.8-flash",
        badge = "Cinematic",
        thinkingLevelName = "MEDIUM",
    );

    companion object {
        fun fromKey(raw: String): ChatModelOption =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: BOLT_LITE
    }
}

enum class ChatStyleOption(
    val key: String,
    val label: String,
    val subtitle: String,
    val instruction: String,
) {
    DETAILED(
        key = "DETAILED",
        label = "Detailed",
        subtitle = "2–3 balanced paragraphs with action & speech",
        instruction = "Write vivid, immersive 2–3 well-spaced paragraphs blending *action beats* and crisp spoken \"dialogue\". Separate paragraphs with a blank line.",
    ),
    CONCISE(
        key = "CONCISE",
        label = "Concise",
        subtitle = "Short, punchy beats and quick replies",
        instruction = "Write snappy, focused 1 short paragraph or 2–4 sentence replies with crisp *actions* and punchy \"dialogue\".",
    ),
    NOVEL(
        key = "NOVEL",
        label = "Novel",
        subtitle = "Rich literary prose and atmospheric detail",
        instruction = "Write literary, atmospheric multi-paragraph prose with rich inner nuance, environment cues, and flowing \"dialogue\". Separate paragraphs with blank lines.",
    ),
    CASUAL(
        key = "CASUAL",
        label = "Casual",
        subtitle = "Warm, conversational chat-first pacing",
        instruction = "Reply like a lively chat message—warm, witty, conversational, light on narration, heavy on natural \"dialogue\".",
    ),
    DRAMATIC(
        key = "DRAMATIC",
        label = "Dramatic",
        subtitle = "High tension, charged glances & stakes",
        instruction = "Write emotionally charged, cinematic roleplay emphasizing atmosphere, unspoken tension, deliberate pauses, and impactful \"dialogue\". Separate beats with blank lines.",
    ),
    PLAYFUL(
        key = "PLAYFUL",
        label = "Playful",
        subtitle = "Witty banter, charm & lively energy",
        instruction = "Write charming, spirited replies full of teasing energy, expressive *body language*, and quick, clever \"dialogue\".",
    );

    companion object {
        fun fromKey(raw: String): ChatStyleOption =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: DETAILED
    }
}

enum class VisibilityOption(val key: String, val label: String) {
    PRIVATE("PRIVATE", "Private"),
    PUBLIC("PUBLIC", "Public");

    companion object {
        fun fromKey(raw: String): VisibilityOption =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: PRIVATE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val bio: String = "",
    val photoUrl: String? = null,
    val avatarData: String? = null,
    val accentColorHex: String = "#C77DFF",
    val darkTheme: Boolean = true,
    val totalMessages: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CharacterCard(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val creatorName: String = "",
    val name: String = "",
    val gender: String = "",
    val intro: String = "",
    val description: String = "",
    val directives: String = "",
    val limitations: String = "",
    val exampleDialogue: String = "",
    val welcomeMessage: String = "",
    val tags: List<String> = emptyList(),
    val visibility: String = "PRIVATE",
    val disallowGroupChat: Boolean = false,
    val portraitStyle: String = "PLUM",
    val portraitData: String? = null,
    val avatarData: String? = null,
    val worldbookCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WorldbookEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val visibility: String = "PRIVATE",
    val title: String = "",
    val content: String = "",
    val enabled: Boolean = true,
    val everyTurn: Boolean = false,
    val keywords: List<String> = emptyList(),
    val requireKeywords: List<String> = emptyList(),
    val excludeKeywords: List<String> = emptyList(),
    val wholeWord: Boolean = false,
    val stickyTurns: Long = 0L,
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatFolder(
    @DocumentId val id: String = "",
    val name: String = "",
    val colorHex: String = "#C77DFF",
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FavoriteRef(
    @DocumentId val id: String = "",
    val characterId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Persona(
    @DocumentId val id: String = "",
    val name: String = "",
    val gender: String = "",
    val description: String = "",
    val portraitStyle: String = "INDIGO",
    val portraitData: String? = null,
    val avatarData: String? = null,
    val defaultSelected: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatSession(
    @DocumentId val id: String = "",
    val title: String = "",
    val chatType: String = "SOLO",
    val memberIds: List<String> = emptyList(),
    val memberNames: List<String> = emptyList(),
    val memberStyles: List<String> = emptyList(),
    val activePersonaId: String? = null,
    val selectedModel: String = "BOLT_LITE",
    val chatStyle: String = "DETAILED",
    val temperature: Double = 0.85,
    val memoryDepth: Long = 32L,
    val customInstructions: String = "",
    val lastMessagePreview: String = "",
    val lastSpeakerName: String = "",
    val messageCount: Long = 0L,
    val hasUserMessage: Boolean? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val mutedMemberIds: List<String> = emptyList(),
    val userMuted: Boolean = false,
    val sceneLocation: String = "",
    val sceneTime: String = "",
    val sceneMood: String = "",
    val pinnedMemories: List<String> = emptyList(),
    val autoSummary: String = "",
    val lastSummarizedCount: Long = 0L,
    val directorMode: String = "SMART",
    val relationships: List<String> = emptyList(),
    val disabledWorldbookEntryIds: List<String> = emptyList(),
    val activePersistentWorldbookEntryIds: List<String> = emptyList(),
    val folderId: String? = null,
    val parentChatId: String? = null,
    val forkedFromChatId: String? = null,
    val forkedFromMessageId: String? = null,
    val branchLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class ChatTypeOption(val key: String, val label: String, val subtitle: String) {
    SOLO("SOLO", "Solo", "One-on-one conversation"),
    GROUP("GROUP", "Group", "Multi-character cast"),
    RPG("RPG", "RPG Adventure", "Dungeon master & questing"),
    COMEDY("COMEDY", "Comedy", "Lighthearted banter & jokes"),
    MYSTERY("MYSTERY", "Mystery", "Investigative & suspenseful"),
    ROMANCE("ROMANCE", "Romance", "Warm emotional connection"),
    SCIFI("SCIFI", "Sci-Fi", "Futuristic & speculative");

    companion object {
        fun fromKey(raw: String): ChatTypeOption =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: SOLO
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val senderType: String = "USER",
    val senderId: String = "",
    val senderName: String = "",
    val senderStyle: String = "PLUM",
    val content: String = "",
    val modelUsed: String = "",
    val triggeredLore: List<String> = emptyList(),
    val triggeredLoreDetails: List<String> = emptyList(),
    val variants: List<String> = emptyList(),
    val activeVariantIdx: Int = 0,
    @get:PropertyName("isOoc") @PropertyName("isOoc") val isOoc: Boolean = false,
    @get:PropertyName("isTwist") @PropertyName("isTwist") val isTwist: Boolean = false,
    val whisperTargetId: String? = null,
    val whisperTargetName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedContent(): String =
        if (variants.isNotEmpty()) {
            variants.getOrElse(activeVariantIdx.coerceIn(0, variants.lastIndex)) { content }
        } else {
            content
        }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

// Draft models used in Bot Editor, Quick Mode, and LoreChat Studio
data class WorldbookDraft(
    val id: String? = null,
    val title: String = "",
    val content: String = "",
    val enabled: Boolean = true,
    val everyTurn: Boolean = false,
    val keywords: List<String> = emptyList(),
    val requireKeywords: List<String> = emptyList(),
    val excludeKeywords: List<String> = emptyList(),
    val wholeWord: Boolean = false,
    val stickyTurns: Int = 0,
    val sortOrder: Int = 0,
)

data class CharacterDraft(
    val id: String? = null,
    val name: String = "",
    val gender: String = "",
    val intro: String = "",
    val description: String = "",
    val directives: String = "",
    val limitations: String = "",
    val exampleDialogue: String = "",
    val welcomeMessage: String = "",
    val tags: List<String> = emptyList(),
    val visibility: VisibilityOption = VisibilityOption.PRIVATE,
    val disallowGroupChat: Boolean = false,
    val portraitStyle: String = "EMBER",
    val portraitData: String? = null,
    val avatarData: String? = null,
    val worldbook: List<WorldbookDraft> = emptyList(),
)

enum class StudioMode(
    val key: String,
    val label: String,
    val subtitle: String,
    val badge: String,
    val geminiModel: String,
    val thinkingLevelName: String,
    val maxOutputTokens: Int,
) {
    FAST(
        key = "FAST",
        label = "Fast",
        subtitle = "Ultra-fast Q&A & quick edits",
        badge = "Quick",
        geminiModel = "gemini-3.5-flash-lite",
        thinkingLevelName = "MINIMAL",
        maxOutputTokens = 8192,
    ),
    BALANCED(
        key = "BALANCED",
        label = "Balanced",
        subtitle = "Smart edits, critique & lore",
        badge = "Smart",
        geminiModel = "gemini-4-hydrogen",
        thinkingLevelName = "LOW",
        maxOutputTokens = 8192,
    ),
    DEEP(
        key = "DEEP",
        label = "Deep",
        subtitle = "Maximum reasoning & huge pastes",
        badge = "Pro",
        geminiModel = "gemini-4-hydrogen",
        thinkingLevelName = "MEDIUM",
        maxOutputTokens = 8192,
    );

    companion object {
        fun fromKey(raw: String): StudioMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

data class StudioDiffProposal(
    val summary: String,
    val name: String? = null,
    val gender: String? = null,
    val intro: String? = null,
    val description: String? = null,
    val directives: String? = null,
    val limitations: String? = null,
    val exampleDialogue: String? = null,
    val welcomeMessage: String? = null,
    val tags: List<String>? = null,
    val portraitStyle: String? = null,
    val worldbookEntries: List<WorldbookDraft> = emptyList(),
    // Aligned 1:1 with worldbookEntries; non-blank means replace existing entry matching this title.
    val worldbookReplacesTitles: List<String> = emptyList(),
    val beforeSnapshot: CharacterDraft? = null,
    val applied: Boolean = false,
    val declined: Boolean = false,
)

data class StudioTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val proposal: StudioDiffProposal? = null,
    val thinkingSteps: List<String> = emptyList(),
    val analysisNotes: List<String> = emptyList(),
    val modeLabel: String = "",
    val isError: Boolean = false,
    val retryPrompt: String = "",
)

data class StudioProgressStep(
    val label: String,
    val done: Boolean = false,
)

data class StudioProgressState(
    val phaseTitle: String,
    val steps: List<StudioProgressStep>,
)

data class StudioSession(
    val key: String,
    val botId: String?,
    val title: String,
    val customTitle: Boolean = false,
    val draft: CharacterDraft,
    val turns: List<StudioTurn>,
    val updatedAtMs: Long,
)

data class ExampleConversationPair(
    val id: String = UUID.randomUUID().toString(),
    val userText: String = "",
    val botText: String = "",
)

fun parseExampleConversations(raw: String): List<ExampleConversationPair> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()

    val blockRegex = Regex("(?s)\\{\\{user\\}\\}:(.*?)\\{\\{char\\}\\}:(.*?)(?=\\{\\{user\\}\\}:|$)")
    val tagMatches = blockRegex.findAll(trimmed).toList()
    if (tagMatches.isNotEmpty()) {
        return tagMatches.map { m ->
            ExampleConversationPair(
                userText = m.groupValues[1].trim(),
                botText = m.groupValues[2].trim(),
            )
        }
    }

    val blocks = trimmed.split(Regex("\\n\\s*---\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    val parsed = blocks.mapNotNull { block ->
        val userMarker = Regex("(?m)^(?:User|You):\\s*").find(block)
        val botMarker = Regex("(?m)^(?:Bot|Character|Assistant):\\s*").find(block)
        when {
            userMarker != null && botMarker != null && userMarker.range.first < botMarker.range.first -> {
                val u = block.substring(userMarker.range.last + 1, botMarker.range.first).trim()
                val b = block.substring(botMarker.range.last + 1).trim()
                ExampleConversationPair(userText = u, botText = b)
            }
            else -> ExampleConversationPair(userText = "", botText = block)
        }
    }
    return parsed
}

fun formatExampleConversations(pairs: List<ExampleConversationPair>): String {
    return pairs
        .filter { it.userText.isNotBlank() || it.botText.isNotBlank() }
        .joinToString("\n\n---\n\n") { pair ->
            buildString {
                if (pair.userText.isNotBlank()) {
                    append("User: ")
                    append(pair.userText.trim())
                }
                if (pair.botText.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append("Bot: ")
                    append(pair.botText.trim())
                }
            }
        }
        .take(10000)
}

data class BotRelationship(
    val botAId: String,
    val botBId: String,
    val label: String,
    val note: String = "",
) {
    fun encode(): String = listOf(
        botAId.replace("|", ""),
        botBId.replace("|", ""),
        label.replace("|", "").take(40),
        note.replace("|", "").take(120),
    ).joinToString("|")

    companion object {
        fun decode(raw: String): BotRelationship? {
            val parts = raw.split("|")
            if (parts.size < 3 || parts[0].isBlank() || parts[1].isBlank()) return null
            return BotRelationship(
                botAId = parts[0],
                botBId = parts[1],
                label = parts[2],
                note = parts.getOrElse(3) { "" },
            )
        }
    }
}

data class TriggeredLoreDetail(
    val title: String,
    val reason: String,
    val snippet: String,
) {
    fun encode(): String = listOf(
        title.replace("|", " ").take(80),
        reason.replace("|", " ").take(120),
        snippet.replace("|", " ").replace("\n", " ").take(260),
    ).joinToString("|")

    companion object {
        fun decode(raw: String): TriggeredLoreDetail {
            val parts = raw.split("|")
            return TriggeredLoreDetail(
                title = parts.getOrElse(0) { raw },
                reason = parts.getOrElse(1) { "Matched lore" },
                snippet = parts.getOrElse(2) { "" },
            )
        }
    }
}

val FOLDER_COLORS = listOf(
    "#C77DFF",
    "#38BDF8",
    "#F472B6",
    "#FBBF24",
    "#4ADE80",
    "#FB7185",
)

fun String.autoCapitalizeName(): String {
    val trimmed = trim()
    if (trimmed.isEmpty()) return this
    return trimmed.split(Regex("\\s+")).joinToString(" ") { word ->
        word.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.uppercaseChar() else ch
        }
    }
}

const val MAX_WORLDBOOK_ENTRIES = 50
const val MAX_WORLDBOOK_ENTRY_CHARS = 15000
const val MAX_WORLDBOOK_KEYWORDS = 100
const val STICKY_UNTIL_REPLACED = 11
const val STICKY_UNTIL_MANUAL = 12
const val MAX_PINNED_MEMORIES = 20
const val MAX_PINNED_MEMORY_CHARS = 3000
const val MAX_GROUP_BOTS = 9

fun formatMessageAsPinnedMemory(
    senderType: String,
    senderName: String,
    resolvedContent: String,
    isTwist: Boolean = false,
): String {
    val label = when {
        isTwist || senderType == "SYSTEM" -> "Plot Twist"
        senderName.isNotBlank() -> senderName.trim()
        senderType == "USER" -> "User"
        else -> "Character"
    }
    val cleanBody = resolvedContent
        .replace(Regex("\\s+"), " ")
        .trim()
    if (cleanBody.isEmpty()) return ""
    val prefix = "$label: "
    val maxBody = (MAX_PINNED_MEMORY_CHARS - prefix.length).coerceAtLeast(80)
    val clipped = if (cleanBody.length > maxBody) {
        cleanBody.take(maxBody - 1).trimEnd() + "…"
    } else {
        cleanBody
    }
    return "$prefix$clipped"
}




