package com.example

import com.example.ai.LoreChatAiService
import com.example.data.MAX_WORLDBOOK_ENTRIES
import com.example.data.STICKY_UNTIL_MANUAL
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.WorldbookEngine
import com.example.data.WorldbookEntry
import com.example.data.autoCapitalizeName
import org.junit.Assert.*
import org.junit.Test

/**
 * Local unit tests, which execute on the development machine (host).
 */
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun autoCapitalizeName_capitalizesWordsAndPreservesInternalCaps() {
        assertEquals("Alex", "alex".autoCapitalizeName())
        assertEquals("Sam Rivera", "  sam   rivera ".autoCapitalizeName())
        assertEquals("McDonald", "mcDonald".autoCapitalizeName())
        assertEquals("Elena Vance", "Elena Vance".autoCapitalizeName())
        assertEquals("", "".autoCapitalizeName())
    }

    @Test
    fun substituteRoleplayPlaceholders_autoCapitalizesUser() {
        val ai = LoreChatAiService()
        val result = ai.substituteRoleplayPlaceholders(
            text = "Hello, {{user}}! I'm {{char}}. Ready, {{USER}}?",
            charName = "Kael",
            userName = "elena vance",
        )
        assertEquals("Hello, Elena Vance! I'm Kael. Ready, Elena Vance?", result)
    }

    @Test
    fun worldbookStickyUntilReplaced_persistsRefreshesAndSwitches() {
        val sword = WorldbookEntry(
            id = "sword",
            title = "Starblade",
            content = "An ancient blade humming with light.",
            enabled = true,
            keywords = listOf("sword", "blade"),
            stickyTurns = STICKY_UNTIL_REPLACED.toLong(),
            sortOrder = 0,
        )
        val castle = WorldbookEntry(
            id = "castle",
            title = "Highkeep",
            content = "A stone fortress overlooking the bay.",
            enabled = true,
            keywords = listOf("castle", "keep"),
            stickyTurns = STICKY_UNTIL_REPLACED.toLong(),
            sortOrder = 1,
        )
        val entries = listOf(sword, castle)

        // Turn 1: Trigger sword
        val t1 = WorldbookEngine.match(entries, emptyList(), "I draw the sword.")
        assertEquals(listOf("Starblade"), t1.triggeredTitles)
        assertEquals(STICKY_UNTIL_REPLACED, t1.updatedStickyTurns["sword"])

        // Turn 2: No keywords — sword stays remembered
        val t2 = WorldbookEngine.match(entries, emptyList(), "I step forward quietly.", t1.updatedStickyTurns)
        assertEquals(listOf("Starblade"), t2.triggeredTitles)
        assertEquals(STICKY_UNTIL_REPLACED, t2.updatedStickyTurns["sword"])

        // Turn 3: New keyword for the SAME entry refreshes it
        val t3 = WorldbookEngine.match(entries, emptyList(), "The blade hums louder.", t2.updatedStickyTurns)
        assertEquals(listOf("Starblade"), t3.triggeredTitles)
        assertEquals(STICKY_UNTIL_REPLACED, t3.updatedStickyTurns["sword"])

        // Turn 4: Keyword for a DIFFERENT entry replaces sword with castle
        val t4 = WorldbookEngine.match(entries, emptyList(), "We finally reach the castle.", t3.updatedStickyTurns)
        assertEquals(listOf("Highkeep"), t4.triggeredTitles)
        assertNull(t4.updatedStickyTurns["sword"])
        assertEquals(STICKY_UNTIL_REPLACED, t4.updatedStickyTurns["castle"])
    }

    @Test
    fun worldbookStickyUntilManual_persistsAcrossOtherKeywordsAndDisablesWhenRemoved() {
        val curse = WorldbookEntry(
            id = "curse",
            title = "Moon Curse",
            content = "A silver curse lingers until broken.",
            enabled = true,
            keywords = listOf("curse"),
            stickyTurns = STICKY_UNTIL_MANUAL.toLong(),
            sortOrder = 0,
        )
        val pact = WorldbookEntry(
            id = "pact",
            title = "Iron Pact",
            content = "An unbreakable oath with the wardens.",
            enabled = true,
            keywords = listOf("pact"),
            stickyTurns = STICKY_UNTIL_MANUAL.toLong(),
            sortOrder = 1,
        )
        val tavern = WorldbookEntry(
            id = "tavern",
            title = "Lantern Tavern",
            content = "Warm soup and quiet corners.",
            enabled = true,
            keywords = listOf("tavern"),
            stickyTurns = STICKY_UNTIL_REPLACED.toLong(),
            sortOrder = 2,
        )
        val entries = listOf(curse, pact, tavern)

        // Turn 1: Trigger persistent curse
        val t1 = WorldbookEngine.match(entries, emptyList(), "The curse awakens.")
        assertEquals(listOf("Moon Curse"), t1.triggeredTitles)
        assertEquals(STICKY_UNTIL_MANUAL, t1.updatedStickyTurns["curse"])

        // Turn 2: No keywords — curse stays active
        val t2 = WorldbookEngine.match(entries, emptyList(), "We walk silently.", t1.updatedStickyTurns)
        assertEquals(listOf("Moon Curse"), t2.triggeredTitles)
        assertEquals(STICKY_UNTIL_MANUAL, t2.updatedStickyTurns["curse"])

        // Turn 3: Trigger a STICKY_UNTIL_REPLACED entry — curse MUST stay active alongside it
        val t3 = WorldbookEngine.match(entries, emptyList(), "Let's enter the tavern.", t2.updatedStickyTurns)
        assertEquals(listOf("Moon Curse", "Lantern Tavern"), t3.triggeredTitles)
        assertEquals(STICKY_UNTIL_MANUAL, t3.updatedStickyTurns["curse"])
        assertEquals(STICKY_UNTIL_REPLACED, t3.updatedStickyTurns["tavern"])

        // Turn 4: Trigger a second STICKY_UNTIL_MANUAL entry — both persistent entries coexist
        val t4 = WorldbookEngine.match(entries, emptyList(), "She invokes the pact.", t3.updatedStickyTurns)
        assertTrue(t4.triggeredTitles.contains("Moon Curse"))
        assertTrue(t4.triggeredTitles.contains("Iron Pact"))
        assertEquals(STICKY_UNTIL_MANUAL, t4.updatedStickyTurns["curse"])
        assertEquals(STICKY_UNTIL_MANUAL, t4.updatedStickyTurns["pact"])

        // Turn 5: Manually disabling curse removes it while pact stays active
        val withoutCurse = t4.updatedStickyTurns.filterKeys { it != "curse" }
        val t5 = WorldbookEngine.match(entries, emptyList(), "Quiet morning rain.", withoutCurse)
        assertEquals(listOf("Iron Pact"), t5.triggeredTitles)
        assertNull(t5.updatedStickyTurns["curse"])
        assertEquals(STICKY_UNTIL_MANUAL, t5.updatedStickyTurns["pact"])
    }

    @Test
    fun worldbookMultipleEntriesTriggerInSingleMessage_aboveTen() {
        assertEquals(50, MAX_WORLDBOOK_ENTRIES)
        val entries = (1..15).map { idx ->
            WorldbookEntry(
                id = "e$idx",
                title = "Lore Entry $idx",
                content = "Fact number $idx.",
                enabled = true,
                keywords = listOf("token$idx"),
                sortOrder = (idx - 1).toLong(),
            )
        }
        val prompt = (1..15).joinToString(" ") { "token$it" }
        val result = WorldbookEngine.match(entries, emptyList(), prompt)

        assertEquals(15, result.triggeredTitles.size)
        assertEquals(15, result.triggeredDetails.size)
        assertEquals((1..15).map { "Lore Entry $it" }, result.triggeredTitles)
        for (idx in 1..15) {
            assertTrue(result.contextBlock.contains("Lore Entry $idx"))
        }
    }
}

