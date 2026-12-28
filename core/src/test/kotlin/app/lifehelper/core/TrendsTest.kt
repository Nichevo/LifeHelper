package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrendsTest {
    private var n = 0
    private fun check(day: Long, minute: Int, energy: Int, pleasant: Int, word: String? = null, tags: List<String> = emptyList()) =
        FeelingCheck("c${n++}", day, minute, day * 100_000 + minute, energy, pleasant, word = word, tags = tags)

    private val today = 100L

    @Test fun weeksEndTodayOldestFirst() {
        val s = JournalState(feelings = listOf(check(today, 600, 80, -80), check(today - 7, 600, -80, 80)))
        val weeks = Trends.weeks(s, today)
        assertEquals(Trends.WEEKS, weeks.size)
        assertEquals(today - 6, weeks.last().start)
        assertEquals(today, weeks.last().end)
        assertEquals(1.0, weeks.last().share[Quadrant.WOUND_UP])
        assertEquals(1.0, weeks[weeks.size - 2].share[Quadrant.SETTLED])
        assertTrue(weeks.first().share.isEmpty())
        assertNull(weeks.first().mood)
    }

    @Test fun driftSaysWhenStressEases() {
        // Four tense weeks, then two settled ones.
        val tense = (today - 41..today - 14).map { check(it, 600, 80, -80) }
        val calm = (today - 13..today).map { check(it, 600, -80, 80) }
        val lines = Trends.drift(Trends.weeks(JournalState(feelings = tense + calm), today))
        assertTrue(lines.any { it.startsWith("Stress has eased") }, lines.toString())
        assertTrue(lines.any { it.startsWith("Mood has lifted") }, lines.toString())

        val steady = (today - 41..today).map { check(it, 600, 0, 0) }
        assertTrue(Trends.drift(Trends.weeks(JournalState(feelings = steady), today)).all { "steady" in it })
    }

    @Test fun thisWeekAgainstLastWeek() {
        val last = (today - 13..today - 7).map { check(it, 600, 80, -80, word = "Anxious") }
        val now = (today - 6..today).map { check(it, 600, -80, 80, word = "Calm") }
        val c = assertNotNull(Trends.compareWeeks(JournalState(feelings = last + now), today))
        val stress = c.changes.first { it.label == "Stress" }
        assertTrue(stress.better && !stress.steady)
        assertNotNull(c.gridLine)
        assertEquals(listOf("Calm"), c.newWords)
        assertEquals(listOf("Anxious"), c.quietWords)
        assertNull(Trends.compareWeeks(JournalState(feelings = now), today))
    }

    @Test fun tagComesUpMoreAndItsDaysEase() {
        val tag = "Slept badly"
        val early = (today - 41..today - 21 step 7).map { check(it, 600, 80, -80, tags = listOf(tag)) }
        val late = (today - 20..today step 2).map { check(it, 600, 0, 20, tags = listOf(tag)) }
        val plain = (today - 41..today).filter { it % 2 == 1L }.map { check(it, 700, -60, 60) }
        val s = JournalState(feelings = early + late + plain)
        val f = FactorPatterns.Factor(tag, FactorPatterns.Measure.STRESS, 3.5, 1.5, 14, 20, 0, early = false)
        val t = Trends.tag(s, f, today)
        assertEquals(6, t.perWeek.size)
        assertEquals((early + late).size, t.perWeek.sum())
        assertTrue(t.often!!.startsWith("Coming up more often"), t.often)
        assertTrue(t.thenNow(f)!!.contains("easier"), t.thenNow(f))
    }

    @Test fun partOfDayShift() {
        val before = (today - 40..today - 20).map { check(it, 20 * 60, 70, -70) }
        val after = (today - 10..today).map { check(it, 20 * 60, -70, 70) }
        val lines = Trends.partShifts(JournalState(feelings = before + after), today)
        assertEquals(listOf("Evenings were mostly wound up before, and mostly settled the last two weeks."), lines)
    }
}
