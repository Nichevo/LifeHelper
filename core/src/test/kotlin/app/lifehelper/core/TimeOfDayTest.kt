package app.lifehelper.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TimeOfDayTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val prompts = library.filter { it.type == ItemType.PROMPT }

    private fun wordings(item: LibraryItem) = listOf(item.text) + item.variants

    @Test fun windows() {
        assertTrue(PromptTime.MORNING.fits(7))
        assertFalse(PromptTime.MORNING.fits(13))
        assertFalse(PromptTime.LATER.fits(9))
        assertFalse(PromptTime.LATER.fits(13))
        assertTrue(PromptTime.LATER.fits(14))
        assertTrue(PromptTime.LATER.fits(23))
        assertTrue(PromptTime.LATER.fits(1))
        (0..23).forEach { assertTrue(PromptTime.ANYTIME.fits(it)) }
    }

    @Test fun lookBackPromptsAreTaggedForLater() {
        // Any wording that asks how today went needs the day to have happened first.
        val lookBack = Regex("""\b(did|was|were|went|got|made|felt|used up|drained|helped)\b.*\btoday\b|\btoday\b.*\b(did|was|were)\b|\btomorrow\b""", RegexOption.IGNORE_CASE)
        val wrong = prompts.filter { it.time != PromptTime.LATER && wordings(it).any { w -> lookBack.containsMatchIn(w) } }
        assertEquals(emptyList(), wrong.map { it.id })
        assertEquals(PromptTime.LATER, prompts.first { it.id == "str-scale-1" }.time)
    }

    @Test fun eachPartHasEnoughPrompts() {
        assertTrue(prompts.count { it.time == PromptTime.MORNING } >= 8)
        assertTrue(prompts.count { it.time == PromptTime.LATER } >= 60)
        assertTrue(prompts.count { it.time == PromptTime.ANYTIME } >= 100)
        // Even with only first-level prompts open, every hour has plenty to choose from.
        val ctx = MatchContext(today = 100, maxDepth = Track.entries.associateWith { 1 })
        for (hour in 0..23) {
            val n = Matcher(Random(1)).rank(library, ctx.copy(hour = hour)).size
            assertTrue(n >= 40, "hour $hour: $n")
        }
    }

    @Test fun rankingFitsTheHour() {
        val ctx = MatchContext(today = 100)
        val morning = Matcher(Random(1)).rank(library, ctx.copy(hour = 8)).map { it.item }
        assertTrue(morning.none { it.time == PromptTime.LATER })
        assertTrue(morning.any { it.time == PromptTime.MORNING })
        val midday = Matcher(Random(1)).rank(library, ctx.copy(hour = 12)).map { it.item }
        assertTrue(midday.all { it.time == PromptTime.ANYTIME })
        val evening = Matcher(Random(1)).rank(library, ctx.copy(hour = 20)).map { it.item }
        assertTrue(evening.none { it.time == PromptTime.MORNING })
        assertTrue(evening.any { it.time == PromptTime.LATER })
        // No hour given: everything, as before.
        assertEquals(prompts.count { it.afterDay == null }, Matcher(Random(1)).rank(library, ctx).size, "prompts for a day shape wait for that day")
    }

    @Test fun widgetPromptFitsTheHour() {
        val state = JournalState()
        for (day in 100L..130L) {
            val am = WidgetSummary.todaysPrompt(state, library, day, hour = 7)!!
            val pm = WidgetSummary.todaysPrompt(state, library, day, hour = 19)!!
            assertTrue(am.time.fits(7), am.id)
            assertTrue(pm.time.fits(19), pm.id)
        }
    }

    @Test fun onlyOneTimeIfEverythingIsFilteredOut() {
        val only = prompts.filter { it.time == PromptTime.LATER }.take(3)
        val ranked = Matcher(Random(1)).rank(only, MatchContext(today = 100, hour = 9))
        assertEquals(3, ranked.size)
    }
}
