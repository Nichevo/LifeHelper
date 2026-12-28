package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EatingUrgesTest {
    private fun urge(id: String, day: Long, minute: Int, trigger: String?, before: Int?, after: Int?, outcome: String?, tried: List<String> = emptyList()) =
        EatUrge(id, day, minute, day * 1000 + minute, trigger, before, after, tried, outcome)

    @Test fun hungerNeedsTwoSigns() {
        assertFalse(EatingUrges.looksHungry(listOf(EatingUrges.hungerSigns[0])))
        assertTrue(EatingUrges.looksHungry(EatingUrges.hungerSigns.take(2)))
    }

    @Test fun everyTriggerHasIdeasAndAMeaning() {
        EatingUrges.triggers.forEach { t ->
            assertTrue(EatingUrges.ideas(t).isNotEmpty(), t)
            assertTrue(EatingUrges.meaning(t).isNotBlank(), t)
        }
    }

    @Test fun loggingReplacesTheSameUrge() {
        var s = JournalState()
        s = EatingUrges.log(s, urge("a", 10, 1200, "Bored", 7, null, null))
        s = EatingUrges.log(s, urge("a", 10, 1200, "Bored", 7, 3, EatingUrges.PASSED))
        assertEquals(1, s.eatUrges.size)
        assertEquals(EatingUrges.PASSED, s.eatUrges.single().outcome)
    }

    @Test fun helpedFollowsHowMuchTheUrgeEased() {
        assertEquals(5, EatingUrges.helped(urge("a", 1, 0, null, 9, 1, EatingUrges.PASSED)))
        assertEquals(1, EatingUrges.helped(urge("a", 1, 0, null, 5, 6, EatingUrges.ATE_ANYWAY)))
        assertNull(EatingUrges.helped(urge("a", 1, 0, null, 5, null, null)))
    }

    @Test fun patternNamesTheUsualTriggerAndTime() {
        val s = JournalState(eatUrges = listOf(
            urge("a", 98, 20 * 60, "Bored", 7, 2, EatingUrges.PASSED, listOf("Walk around the block")),
            urge("b", 99, 21 * 60, "Bored", 6, 3, EatingUrges.PASSED, listOf("Walk around the block")),
            urge("c", 100, 15 * 60, "Stressed", 8, 7, EatingUrges.ATE_ANYWAY),
        ))
        val p = assertNotNull(EatingUrges.pattern(s, 100))
        assertEquals("Bored" to 2, p.topTrigger)
        assertEquals(DayPart.EVENING, p.topPart)
        assertEquals(2, p.chose)
        assertEquals(3, p.finished)
        val text = assertNotNull(EatingUrges.describe(p))
        assertTrue("when you were bored (2 of 3)" in text, text)
        assertTrue("evening" in text, text)
        assertTrue("Walk around the block" in text, text)
    }

    @Test fun oneUrgeIsTooLittleToDescribe() {
        val s = JournalState(eatUrges = listOf(urge("a", 100, 600, "Tired", 5, 4, EatingUrges.PASSED)))
        assertNull(EatingUrges.describe(EatingUrges.pattern(s, 100)!!))
    }

    @Test fun urgesShowInTheToolkitAndTimeline() {
        val s = JournalState(eatUrges = listOf(urge("a", 100, 600, "Bored", 8, 2, EatingUrges.PASSED)))
        assertEquals(4, Toolkit.records(s)[Toolkit.EAT]?.helped?.toInt())
        assertTrue(Timeline.tried(s, emptyMap(), Timeline.Range(90, 110)).any { it.title == "Urge to eat" })
    }
}
