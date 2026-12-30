package com.example.data

import org.json.JSONArray
import org.json.JSONObject

object StudioSessionCodec {
    private const val MAX_STORED_TURNS = 80
    private const val MAX_DRAFT_JSON_CHARS = 260_000
    private const val MAX_TURNS_JSON_CHARS = 640_000

    fun sanitizeSessionKey(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifBlank { "studio_default" }
    }

    fun encodeDraft(draft: CharacterDraft): String {
        var encoded = draftToJson(draft, includeBeforeSnapshots = true).toString()
        if (encoded.length <= MAX_DRAFT_JSON_CHARS) return encoded

        // Trim oversized worldbook entries gracefully using binary search to avoid O(N^2) JSON serialization
        if (draft.worldbook.isNotEmpty()) {
            var low = 0
            var high = draft.worldbook.size
            var best = ""
            while (low <= high) {
                val mid = (low + high) ushr 1
                val candidate = draftToJson(
                    draft.copy(worldbook = draft.worldbook.take(mid)),
                    includeBeforeSnapshots = true,
                ).toString()
                if (candidate.length <= MAX_DRAFT_JSON_CHARS) {
                    best = candidate
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            if (best.isNotEmpty()) return best
        }
        if (encoded.length <= MAX_DRAFT_JSON_CHARS) return encoded

        // Last resort: safely clip text fields inside JSON so it always parses cleanly
        val safeDraft = draft.copy(
            intro = draft.intro.take(8000),
            description = draft.description.take(20000),
            limitations = draft.limitations.take(8000),
            exampleDialogue = draft.exampleDialogue.take(10000),
            welcomeMessage = draft.welcomeMessage.take(10000),
            worldbook = emptyList(),
        )
        return draftToJson(safeDraft, includeBeforeSnapshots = false).toString()
    }

    fun decodeDraft(raw: String): CharacterDraft {
        if (raw.isBlank()) return CharacterDraft()
        return try {
            jsonToDraft(JSONObject(raw))
        } catch (_: Exception) {
            CharacterDraft()
        }
    }

    fun encodeTurns(turns: List<StudioTurn>): String {
        val trimmed = turns.takeLast(MAX_STORED_TURNS)
        fun serialize(list: List<StudioTurn>, includeBefore: Boolean, maxTextChars: Int? = null): String {
            val arr = JSONArray()
            list.forEach { turn ->
                val adjusted = if (maxTextChars != null && turn.text.length > maxTextChars) {
                    turn.copy(text = turn.text.take(maxTextChars))
                } else {
                    turn
                }
                val withProposal = if (!includeBefore && adjusted.proposal?.beforeSnapshot != null) {
                    adjusted.copy(proposal = adjusted.proposal.copy(beforeSnapshot = null))
                } else {
                    adjusted
                }
                arr.put(turnToJson(withProposal))
            }
            return arr.toString()
        }

        var encoded = serialize(trimmed, includeBefore = true)
        if (encoded.length <= MAX_TURNS_JSON_CHARS) return encoded

        // First strip heavy beforeSnapshot payloads from older turns before dropping messages
        encoded = serialize(trimmed, includeBefore = false)
        if (encoded.length <= MAX_TURNS_JSON_CHARS) return encoded

        // Drop oldest turns using binary search so we don't re-serialize 80 times on huge histories
        if (trimmed.size > 1) {
            var low = 1
            var high = trimmed.size - 1
            var best = ""
            while (low <= high) {
                val mid = (low + high) ushr 1
                val candidate = serialize(trimmed.drop(mid), includeBefore = false)
                if (candidate.length <= MAX_TURNS_JSON_CHARS) {
                    best = candidate
                    high = mid - 1
                } else {
                    low = mid + 1
                }
            }
            if (best.isNotEmpty()) return best
        }
        if (encoded.length <= MAX_TURNS_JSON_CHARS) return encoded

        // Final safeguard if a single massive turn still exceeds limit: keep valid JSON
        val lastOnly = trimmed.takeLast(1)
        val compact = serialize(lastOnly, includeBefore = false, maxTextChars = 20_000)
        return if (compact.length <= MAX_TURNS_JSON_CHARS) {
            compact
        } else {
            val bareLast = lastOnly.map { it.copy(proposal = null, text = it.text.take(10_000)) }
            serialize(bareLast, includeBefore = false)
        }
    }

    fun decodeTurns(raw: String): List<StudioTurn> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(jsonToTurn(obj))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun draftToJson(d: CharacterDraft, includeBeforeSnapshots: Boolean): JSONObject =
        JSONObject().apply {
            d.id?.let { put("id", it) }
            put("name", d.name)
            put("gender", d.gender)
            put("intro", d.intro)
            put("description", d.description)
            put("directives", d.directives)
            put("limitations", d.limitations)
            put("exampleDialogue", d.exampleDialogue)
            put("welcomeMessage", d.welcomeMessage)
            put("tags", JSONArray(d.tags))
            put("visibility", d.visibility.key)
            put("disallowGroupChat", d.disallowGroupChat)
            put("portraitStyle", d.portraitStyle)
            // Intentionally skip base64 portraitData/avatarData to keep Firestore docs compact & fast
            val wbArr = JSONArray()
            if (includeBeforeSnapshots) {
                d.worldbook.forEach { wbArr.put(worldbookToJson(it)) }
            }
            put("worldbook", wbArr)
        }

    private fun jsonToDraft(obj: JSONObject): CharacterDraft =
        CharacterDraft(
            id = obj.optString("id").takeIf { !obj.isNull("id") && it.isNotBlank() },
            name = obj.optString("name"),
            gender = obj.optString("gender"),
            intro = obj.optString("intro"),
            description = obj.optString("description"),
            directives = obj.optString("directives"),
            limitations = obj.optString("limitations"),
            exampleDialogue = obj.optString("exampleDialogue"),
            welcomeMessage = obj.optString("welcomeMessage"),
            tags = readStringList(obj.optJSONArray("tags")),
            visibility = VisibilityOption.fromKey(obj.optString("visibility")),
            disallowGroupChat = obj.optBoolean("disallowGroupChat", false),
            portraitStyle = obj.optString("portraitStyle").ifBlank { "EMBER" },
            worldbook = obj.optJSONArray("worldbook")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val wObj = arr.optJSONObject(i) ?: continue
                        add(jsonToWorldbook(wObj))
                    }
                }
            } ?: emptyList(),
        )

    private fun worldbookToJson(w: WorldbookDraft): JSONObject =
        JSONObject().apply {
            w.id?.let { put("id", it) }
            put("title", w.title)
            put("content", w.content)
            put("enabled", w.enabled)
            put("everyTurn", w.everyTurn)
            put("keywords", JSONArray(w.keywords))
            put("requireKeywords", JSONArray(w.requireKeywords))
            put("excludeKeywords", JSONArray(w.excludeKeywords))
            put("wholeWord", w.wholeWord)
            put("stickyTurns", w.stickyTurns)
            put("sortOrder", w.sortOrder)
        }

    private fun jsonToWorldbook(obj: JSONObject): WorldbookDraft =
        WorldbookDraft(
            id = obj.optString("id").takeIf { !obj.isNull("id") && it.isNotBlank() },
            title = obj.optString("title"),
            content = obj.optString("content"),
            enabled = obj.optBoolean("enabled", true),
            everyTurn = obj.optBoolean("everyTurn", false),
            keywords = readStringList(obj.optJSONArray("keywords")),
            requireKeywords = readStringList(obj.optJSONArray("requireKeywords")),
            excludeKeywords = readStringList(obj.optJSONArray("excludeKeywords")),
            wholeWord = obj.optBoolean("wholeWord", false),
            stickyTurns = obj.optInt("stickyTurns", 0).coerceIn(0, STICKY_UNTIL_MANUAL),
            sortOrder = obj.optInt("sortOrder", 0),
        )

    private fun proposalToJson(p: StudioDiffProposal): JSONObject =
        JSONObject().apply {
            put("summary", p.summary)
            p.name?.let { put("name", it) }
            p.gender?.let { put("gender", it) }
            p.intro?.let { put("intro", it) }
            p.description?.let { put("description", it) }
            p.directives?.let { put("directives", it) }
            p.limitations?.let { put("limitations", it) }
            p.exampleDialogue?.let { put("exampleDialogue", it) }
            p.welcomeMessage?.let { put("welcomeMessage", it) }
            p.tags?.let { put("tags", JSONArray(it)) }
            p.portraitStyle?.let { put("portraitStyle", it) }
            val wbArr = JSONArray()
            p.worldbookEntries.forEach { wbArr.put(worldbookToJson(it)) }
            put("worldbookEntries", wbArr)
            if (p.worldbookReplacesTitles.isNotEmpty()) {
                put("worldbookReplacesTitles", JSONArray(p.worldbookReplacesTitles))
            }
            p.beforeSnapshot?.let { put("beforeSnapshot", draftToJson(it, includeBeforeSnapshots = false)) }
            put("applied", p.applied)
            put("declined", p.declined)
        }

    private fun jsonToProposal(obj: JSONObject): StudioDiffProposal =
        StudioDiffProposal(
            summary = obj.optString("summary").ifBlank { "Proposed updates" },
            name = obj.optString("name").takeIf { obj.has("name") && !obj.isNull("name") },
            gender = obj.optString("gender").takeIf { obj.has("gender") && !obj.isNull("gender") },
            intro = obj.optString("intro").takeIf { obj.has("intro") && !obj.isNull("intro") },
            description = obj.optString("description").takeIf { obj.has("description") && !obj.isNull("description") },
            directives = obj.optString("directives").takeIf { obj.has("directives") && !obj.isNull("directives") },
            limitations = obj.optString("limitations").takeIf { obj.has("limitations") && !obj.isNull("limitations") },
            exampleDialogue = obj.optString("exampleDialogue").takeIf { obj.has("exampleDialogue") && !obj.isNull("exampleDialogue") },
            welcomeMessage = obj.optString("welcomeMessage").takeIf { obj.has("welcomeMessage") && !obj.isNull("welcomeMessage") },
            tags = if (obj.has("tags") && !obj.isNull("tags")) readStringList(obj.optJSONArray("tags")) else null,
            portraitStyle = obj.optString("portraitStyle").takeIf { obj.has("portraitStyle") && !obj.isNull("portraitStyle") },
            worldbookEntries = obj.optJSONArray("worldbookEntries")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val wObj = arr.optJSONObject(i) ?: continue
                        add(jsonToWorldbook(wObj))
                    }
                }
            } ?: emptyList(),
            worldbookReplacesTitles = readStringListAllowEmpty(obj.optJSONArray("worldbookReplacesTitles")),
            beforeSnapshot = obj.optJSONObject("beforeSnapshot")?.let(::jsonToDraft),
            applied = obj.optBoolean("applied", false),
            declined = obj.optBoolean("declined", false),
        )

    private fun turnToJson(t: StudioTurn): JSONObject =
        JSONObject().apply {
            put("id", t.id)
            put("isUser", t.isUser)
            put("text", t.text)
            t.proposal?.let { put("proposal", proposalToJson(it)) }
            put("thinkingSteps", JSONArray(t.thinkingSteps))
            if (t.analysisNotes.isNotEmpty()) {
                put("analysisNotes", JSONArray(t.analysisNotes))
            }
            if (t.modeLabel.isNotBlank()) {
                put("modeLabel", t.modeLabel)
            }
            if (t.isError) {
                put("isError", true)
            }
            if (t.retryPrompt.isNotBlank()) {
                put("retryPrompt", t.retryPrompt)
            }
        }

    private fun jsonToTurn(obj: JSONObject): StudioTurn =
        StudioTurn(
            id = obj.optString("id"),
            isUser = obj.optBoolean("isUser", false),
            text = obj.optString("text"),
            proposal = obj.optJSONObject("proposal")?.let(::jsonToProposal),
            thinkingSteps = readStringList(obj.optJSONArray("thinkingSteps")),
            analysisNotes = readStringList(obj.optJSONArray("analysisNotes")),
            modeLabel = obj.optString("modeLabel"),
            isError = obj.optBoolean("isError", false),
            retryPrompt = obj.optString("retryPrompt"),
        )

    private fun readStringListAllowEmpty(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                add(arr.optString(i))
            }
        }
    }

    private fun readStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotEmpty()) add(s)
            }
        }
    }
}
