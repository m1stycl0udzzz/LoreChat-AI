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
    val clearedSnoozeEntryIds: Set<String> = emptySet(),
)

/**
 * Deterministic Lorebook / Worldbook v2 matcher.
 * Supports:
 * - Constant "Every turn" entries
 * - OR keyword triggers, AND (requireKeywords), NOT (excludeKeywords)
 * - Optional whole-word boundaries (fast zero-allocation scanner — no regex backtracking)
 * - Sticky turns (keeps an entry active for N turns, until next keyword, or forever until manually disabled)
 * - Snooze-until-next-keyword (suppresses old keyword matches until a fresh message mentions a keyword again)
 * - Total context character budget so huge 15,000-char entries never blow up prompt latency
 */
object WorldbookEngine {
    const val DEFAULT_MAX_CONTEXT_CHARS = 36_000
    private const val MIN_PARTIAL_ENTRY_CHARS = 600

    private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'

    private fun containsWholeWord(haystack: String, term: String): Boolean {
        val termLen = term.length
        val hayLen = haystack.length
        if (termLen == 0 || termLen > hayLen) return false
        var startIdx = 0
        while (startIdx <= hayLen - termLen) {
            val found = haystack.indexOf(term, startIdx, ignoreCase = true)
            if (found < 0) return false
            val beforeOk = found == 0 || !isWordChar(haystack[found - 1])
            val afterPos = found + termLen
            val afterOk = afterPos >= hayLen || !isWordChar(haystack[afterPos])
            if (beforeOk && afterOk) return true
            startIdx = found + 1
        }
        return false
    }

    private fun containsTerm(haystack: String, term: String, wholeWord: Boolean): Boolean {
        val clean = term.trim()
        if (clean.isEmpty() || haystack.isEmpty()) return false
        return if (wholeWord) {
            containsWholeWord(haystack, clean)
        } else {
            haystack.indexOf(clean, ignoreCase = true) >= 0
        }
    }

    private data class RankedMatch(
        val entry: WorldbookEntry,
        val detail: TriggeredLoreDetail,
        val priority: Int, // 0 = everyTurn, 1 = latest keyword hit, 2 = recent keyword hit, 3 = sticky
    )

    fun match(
        entries: List<WorldbookEntry>,
        recentMessages: List<ChatMessage>,
        latestInput: String,
        activeStickyTurns: Map<String, Int> = emptyMap(),
        maxEntries: Int = MAX_WORLDBOOK_ENTRIES,
        snoozedUntilMsgCount: Map<String, Int> = emptyMap(),
        hasFreshLatestInput: Boolean = true,
        maxTotalChars: Int = DEFAULT_MAX_CONTEXT_CHARS,
    ): WorldbookMatchResult {
        val enabled = entries
            .filter { it.enabled && it.title.isNotBlank() && it.content.isNotBlank() }
            .sortedBy { it.sortOrder }

        if (enabled.isEmpty()) {
            return WorldbookMatchResult("", emptyList())
        }

        val recentSlice = recentMessages.takeLast(12)
        val haystack = buildString(capacity = latestInput.length + 512) {
            append(latestInput)
            append('\n')
            recentSlice.forEach { msg ->
                append(msg.resolvedContent())
                append('\n')
            }
        }

        val snoozeHaystackCache = mutableMapOf<Int, String>()
        fun haystackAfterSnooze(snoozeCount: Int): String = snoozeHaystackCache.getOrPut(snoozeCount) {
            val freshMessages = if (snoozeCount <= recentMessages.size) {
                recentMessages.drop(snoozeCount).takeLast(12)
            } else {
                emptyList()
            }
            buildString {
                if (hasFreshLatestInput && latestInput.isNotBlank()) {
                    append(latestInput)
                    append('\n')
                }
                freshMessages.forEach { msg ->
                    append(msg.resolvedContent())
                    append('\n')
                }
            }
        }

        val nextSticky = mutableMapOf<String, Int>()
        val clearedSnooze = mutableSetOf<String>()
        val traces = mutableListOf<WorldbookMatchTrace>()
        val matchedRanked = mutableListOf<RankedMatch>()

        fun passesFilters(entry: WorldbookEntry, text: String): Pair<Boolean, String?> {
            val required = entry.requireKeywords
            if (required.isNotEmpty()) {
                val missing = required.mapNotNull { raw ->
                    val clean = raw.trim()
                    if (clean.isEmpty() || containsTerm(text, clean, entry.wholeWord)) null else clean
                }
                if (missing.isNotEmpty()) {
                    return false to "Missing required keyword: ${missing.joinToString(", ")}"
                }
            }
            val excluded = entry.excludeKeywords
            if (excluded.isNotEmpty()) {
                val hitExcluded = excluded.mapNotNull { raw ->
                    val clean = raw.trim()
                    if (clean.isNotEmpty() && containsTerm(text, clean, entry.wholeWord)) clean else null
                }
                if (hitExcluded.isNotEmpty()) {
                    return false to "Blocked by excluded keyword: ${hitExcluded.joinToString(", ")}"
                }
            }
            return true to null
        }

        val hasLatest = hasFreshLatestInput && latestInput.isNotBlank()
        // Track which non-everyTurn entries had a keyword mentioned in the LATEST message
        val latestHitsByEntry: Map<String, List<String>> = enabled
            .filterNot { it.everyTurn }
            .associate { entry ->
                val keyId = entry.id.ifBlank { entry.title }
                val hits = if (hasLatest) {
                    entry.keywords.mapNotNull { raw ->
                        val clean = raw.trim()
                        if (clean.isNotEmpty() && containsTerm(latestInput, clean, entry.wholeWord)) clean else null
                    }
                } else {
                    emptyList()
                }
                keyId to hits
            }

        for (entry in enabled) {
            val keyId = entry.id.ifBlank { entry.title }

            if (entry.everyTurn) {
                val (allowed, filterMiss) = passesFilters(entry, haystack)
                if (!allowed) {
                    traces.add(WorldbookMatchTrace(entry, false, filterMiss ?: "Filtered out", emptyList()))
                    continue
                }
                val detail = TriggeredLoreDetail(
                    title = entry.title,
                    reason = "Every turn",
                    snippet = entry.content.trim().take(240),
                )
                matchedRanked.add(RankedMatch(entry, detail, priority = 0))
                traces.add(WorldbookMatchTrace(entry, true, "Always active (Every turn)", emptyList()))
                continue
            }

            val snoozeCount = snoozedUntilMsgCount[keyId]
            val isSnoozed = snoozeCount != null
            val entryHaystack = if (isSnoozed) haystackAfterSnooze(snoozeCount!!) else haystack

            val (allowed, filterMiss) = passesFilters(entry, entryHaystack)
            if (!allowed) {
                traces.add(WorldbookMatchTrace(entry, false, filterMiss ?: "Filtered out", emptyList()))
                continue
            }

            val latestHits = latestHitsByEntry[keyId].orEmpty()
            val freshHitsAfterSnooze = if (isSnoozed) {
                entry.keywords.mapNotNull { raw ->
                    val clean = raw.trim()
                    if (clean.isNotEmpty() && containsTerm(entryHaystack, clean, entry.wholeWord)) clean else null
                }
            } else {
                emptyList()
            }

            if (isSnoozed) {
                if (freshHitsAfterSnooze.isEmpty()) {
                    traces.add(WorldbookMatchTrace(entry, false, "Disabled until next keyword", emptyList()))
                    continue
                } else {
                    clearedSnooze.add(keyId)
                }
            }

            val otherEntryTriggeredInLatest = latestHitsByEntry.any { (id, hits) ->
                id != keyId && hits.isNotEmpty()
            }
            val prevSticky = if (isSnoozed) 0 else (activeStickyTurns[keyId] ?: 0)
            val isUntilManual = entry.stickyTurns.toInt() == STICKY_UNTIL_MANUAL
            val isUntilReplaced = entry.stickyTurns.toInt() == STICKY_UNTIL_REPLACED

            if (isUntilManual) {
                val hitInLatest = latestHits.isNotEmpty() || (isSnoozed && freshHitsAfterSnooze.isNotEmpty())
                val keptLocked = !hitInLatest && prevSticky == STICKY_UNTIL_MANUAL

                if (hitInLatest || keptLocked) {
                    nextSticky[keyId] = STICKY_UNTIL_MANUAL
                    val shownHits = if (latestHits.isNotEmpty()) latestHits else freshHitsAfterSnooze
                    val reason = if (hitInLatest) {
                        "Keywords: ${shownHits.joinToString(", ")} (active until disabled)"
                    } else {
                        "Active until manually disabled"
                    }
                    val detail = TriggeredLoreDetail(
                        title = entry.title,
                        reason = reason,
                        snippet = entry.content.trim().take(240),
                    )
                    matchedRanked.add(RankedMatch(entry, detail, priority = if (hitInLatest) 1 else 3))
                    traces.add(WorldbookMatchTrace(entry, true, reason, shownHits))
                } else {
                    traces.add(WorldbookMatchTrace(entry, false, "No matching keywords", emptyList()))
                }
                continue
            }

            if (isUntilReplaced) {
                val hitInLatest = latestHits.isNotEmpty() || (isSnoozed && freshHitsAfterSnooze.isNotEmpty())
                val keptSticky = !hitInLatest && prevSticky == STICKY_UNTIL_REPLACED && !otherEntryTriggeredInLatest

                if (hitInLatest || keptSticky) {
                    nextSticky[keyId] = STICKY_UNTIL_REPLACED
                    val shownHits = if (latestHits.isNotEmpty()) latestHits else freshHitsAfterSnooze
                    val reason = if (hitInLatest) {
                        "Keywords: ${shownHits.joinToString(", ")} (sticky until next keyword)"
                    } else {
                        "Sticky (until next keyword)"
                    }
                    val detail = TriggeredLoreDetail(
                        title = entry.title,
                        reason = reason,
                        snippet = entry.content.trim().take(240),
                    )
                    matchedRanked.add(RankedMatch(entry, detail, priority = if (hitInLatest) 1 else 3))
                    traces.add(WorldbookMatchTrace(entry, true, reason, shownHits))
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

            val primaryHits = if (isSnoozed) {
                freshHitsAfterSnooze
            } else if (latestHits.isNotEmpty()) {
                latestHits
            } else {
                entry.keywords.mapNotNull { raw ->
                    val clean = raw.trim()
                    if (clean.isNotEmpty() && containsTerm(haystack, clean, entry.wholeWord)) clean else null
                }
            }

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
                val priority = when {
                    latestHits.isNotEmpty() -> 1
                    hitByKeywords -> 2
                    else -> 3
                }
                matchedRanked.add(RankedMatch(entry, detail, priority = priority))
                traces.add(WorldbookMatchTrace(entry, true, reason, primaryHits))
            } else {
                traces.add(WorldbookMatchTrace(entry, false, "No matching keywords", emptyList()))
            }
        }

        val capped = matchedRanked
            .sortedWith(compareBy<RankedMatch> { it.priority }.thenBy { it.entry.sortOrder })
            .distinctBy { "${it.entry.title}:${it.entry.content.take(40)}" }
            .take(maxEntries)

        if (capped.isEmpty()) {
            return WorldbookMatchResult(
                contextBlock = "",
                triggeredTitles = emptyList(),
                triggeredDetails = emptyList(),
                updatedStickyTurns = nextSticky,
                traces = traces,
                clearedSnoozeEntryIds = clearedSnooze,
            )
        }

        val includedTitles = mutableListOf<String>()
        val includedDetails = mutableListOf<TriggeredLoreDetail>()
        val block = buildString {
            val header = "## Active Worldbook Lore (SOURCE OF TRUTH — USE EXACT NAMES & SUB-SECTIONS)\n"
            append(header)
            var remaining = (maxTotalChars - header.length).coerceAtLeast(MIN_PARTIAL_ENTRY_CHARS)
            for (item in capped) {
                val entryHeader = "### ${item.entry.title}\n"
                val rawBody = item.entry.content.trim()
                val fullCost = entryHeader.length + rawBody.length + 2
                if (fullCost <= remaining) {
                    append(entryHeader)
                    append(rawBody)
                    append("\n\n")
                    remaining -= fullCost
                    includedTitles.add(item.entry.title)
                    includedDetails.add(item.detail)
                } else if (remaining - entryHeader.length >= MIN_PARTIAL_ENTRY_CHARS) {
                    val allowedBody = (remaining - entryHeader.length - 4).coerceAtLeast(MIN_PARTIAL_ENTRY_CHARS)
                    val cut = rawBody.take(allowedBody)
                    val lastNewline = cut.lastIndexOf('\n')
                    val cleanCut = if (lastNewline > allowedBody / 2) cut.substring(0, lastNewline) else cut
                    append(entryHeader)
                    append(cleanCut.trimEnd())
                    append("\n…\n\n")
                    includedTitles.add(item.entry.title)
                    includedDetails.add(item.detail)
                    remaining = 0
                    break
                } else {
                    break
                }
            }
        }.trim()

        return WorldbookMatchResult(
            contextBlock = block,
            triggeredTitles = includedTitles,
            triggeredDetails = includedDetails,
            updatedStickyTurns = nextSticky,
            traces = traces,
            clearedSnoozeEntryIds = clearedSnooze,
        )
    }
}
