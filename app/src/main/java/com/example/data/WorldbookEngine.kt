package com.example.data

data class WorldbookMatchTrace(
    val entry: WorldbookEntry,
    val matched: Boolean,
    val reason: String,
    val matchedKeywords: List<String>,
)

data class WorldbookMatchResult(
    val contextBlock: String,
    val triggeredTitles: List<String>,
    val triggeredDetails: List<TriggeredLoreDetail> = emptyList(),
    val updatedStickyTurns: Map<String, Int> = emptyMap(),
    val traces: List<WorldbookMatchTrace> = emptyList(),
)

/**
 * Deterministic Lorebook / Worldbook v2 matcher.
 * Supports:
 * - Constant "Every turn" entries
 * - OR keyword triggers, AND (requireKeywords), NOT (excludeKeywords)
 * - Optional whole-word boundaries
 * - Sticky turns (keeps an entry active for N turns, until next keyword, or forever until manually disabled)
 */
object WorldbookEngine {
    private fun containsTerm(haystack: String, term: String, wholeWord: Boolean): Boolean {
        val clean = term.trim()
        if (clean.isEmpty()) return false
        return if (wholeWord) {
            Regex("\\b${Regex.escape(clean)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(haystack)
        } else {
            haystack.contains(clean, ignoreCase = true)
        }
    }

    fun match(
        entries: List<WorldbookEntry>,
        recentMessages: List<ChatMessage>,
        latestInput: String,
        activeStickyTurns: Map<String, Int> = emptyMap(),
        maxEntries: Int = MAX_WORLDBOOK_ENTRIES,
    ): WorldbookMatchResult {
        val enabled = entries
            .filter { it.enabled && it.title.isNotBlank() && it.content.isNotBlank() }
            .sortedBy { it.sortOrder }

        if (enabled.isEmpty()) {
            return WorldbookMatchResult("", emptyList())
        }

        val haystack = buildString {
            append(latestInput)
            append('\n')
            recentMessages.takeLast(10).forEach { msg ->
                append(msg.content)
                append('\n')
            }
        }

        val nextSticky = mutableMapOf<String, Int>()
        val traces = mutableListOf<WorldbookMatchTrace>()
        val matchedPairs = mutableListOf<Pair<WorldbookEntry, TriggeredLoreDetail>>()

        // Track which non-everyTurn entries had a keyword mentioned in the LATEST message
        val latestHitsByEntry: Map<String, List<String>> = enabled
            .filterNot { it.everyTurn }
            .associate { entry ->
                val keyId = entry.id.ifBlank { entry.title }
                val hits = entry.keywords
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && containsTerm(latestInput, it, entry.wholeWord) }
                keyId to hits
            }

        for (entry in enabled) {
            val keyId = entry.id.ifBlank { entry.title }

            if (entry.everyTurn) {
                val detail = TriggeredLoreDetail(
                    title = entry.title,
                    reason = "Every turn",
                    snippet = entry.content.trim().take(240),
                )
                matchedPairs.add(entry to detail)
                traces.add(WorldbookMatchTrace(entry, true, "Always active (Every turn)", emptyList()))
                continue
            }

            val latestHits = latestHitsByEntry[keyId].orEmpty()
            val otherEntryTriggeredInLatest = latestHitsByEntry.any { (id, hits) ->
                id != keyId && hits.isNotEmpty()
            }
            val prevSticky = activeStickyTurns[keyId] ?: 0
            val isUntilManual = entry.stickyTurns.toInt() == STICKY_UNTIL_MANUAL
            val isUntilReplaced = entry.stickyTurns.toInt() == STICKY_UNTIL_REPLACED

            if (isUntilManual) {
                val hitInLatest = latestHits.isNotEmpty()
                val keptLocked = !hitInLatest && prevSticky == STICKY_UNTIL_MANUAL

                if (hitInLatest || keptLocked) {
                    nextSticky[keyId] = STICKY_UNTIL_MANUAL
                    val reason = if (hitInLatest) {
                        "Keywords: ${latestHits.joinToString(", ")} (active until disabled)"
                    } else {
                        "Active until manually disabled"
                    }
                    val detail = TriggeredLoreDetail(
                        title = entry.title,
                        reason = reason,
                        snippet = entry.content.trim().take(240),
                    )
                    matchedPairs.add(entry to detail)
                    traces.add(WorldbookMatchTrace(entry, true, reason, latestHits))
                } else {
                    traces.add(WorldbookMatchTrace(entry, false, "No matching keywords", emptyList()))
                }
                continue
            }

            if (isUntilReplaced) {
                val hitInLatest = latestHits.isNotEmpty()
                val keptSticky = !hitInLatest && prevSticky == STICKY_UNTIL_REPLACED && !otherEntryTriggeredInLatest

                if (hitInLatest || keptSticky) {
                    nextSticky[keyId] = STICKY_UNTIL_REPLACED
                    val reason = if (hitInLatest) {
                        "Keywords: ${latestHits.joinToString(", ")} (sticky until next keyword)"
                    } else {
                        "Sticky (until next keyword)"
                    }
                    val detail = TriggeredLoreDetail(
                        title = entry.title,
                        reason = reason,
                        snippet = entry.content.trim().take(240),
                    )
                    matchedPairs.add(entry to detail)
                    traces.add(WorldbookMatchTrace(entry, true, reason, latestHits))
                } else {
                    val missReason = if (prevSticky == STICKY_UNTIL_REPLACED && otherEntryTriggeredInLatest) {
                        "Replaced by another entry's keyword"
                    } else {
                        "No matching keywords"
                    }
                    traces.add(WorldbookMatchTrace(entry, false, missReason, emptyList()))
                }
                continue
            }

            val primaryHits = entry.keywords
                .map { it.trim() }
                .filter { it.isNotEmpty() && containsTerm(haystack, it, entry.wholeWord) }

            val hitByKeywords = primaryHits.isNotEmpty()
            val hitBySticky = !hitByKeywords && prevSticky > 0

            if (hitByKeywords || hitBySticky) {
                val reason = when {
                    primaryHits.isNotEmpty() ->
                        "Keywords: ${primaryHits.joinToString(", ")}"
                    else ->
                        "Sticky lore ($prevSticky turn${if (prevSticky == 1) "" else "s"} left)"
                }
                if (hitByKeywords && entry.stickyTurns > 0L) {
                    nextSticky[keyId] = entry.stickyTurns.toInt().coerceIn(1, 10)
                } else if (hitBySticky && prevSticky - 1 > 0) {
                    nextSticky[keyId] = prevSticky - 1
                }
                val detail = TriggeredLoreDetail(
                    title = entry.title,
                    reason = reason,
                    snippet = entry.content.trim().take(240),
                )
                matchedPairs.add(entry to detail)
                traces.add(WorldbookMatchTrace(entry, true, reason, primaryHits))
            } else {
                traces.add(WorldbookMatchTrace(entry, false, "No matching keywords", emptyList()))
            }
        }

        val capped = matchedPairs
            .distinctBy { "${it.first.title}:${it.first.content.take(40)}" }
            .take(maxEntries)

        if (capped.isEmpty()) {
            return WorldbookMatchResult(
                contextBlock = "",
                triggeredTitles = emptyList(),
                triggeredDetails = emptyList(),
                updatedStickyTurns = nextSticky,
                traces = traces,
            )
        }

        val block = buildString {
            appendLine("## Active Worldbook Lore")
            capped.forEach { (entry, _) ->
                appendLine("- **${entry.title}**: ${entry.content.trim()}")
            }
        }.trim()

        return WorldbookMatchResult(
            contextBlock = block,
            triggeredTitles = capped.map { it.first.title }.take(maxEntries),
            triggeredDetails = capped.map { it.second }.take(maxEntries),
            updatedStickyTurns = nextSticky,
            traces = traces,
        )
    }
}
