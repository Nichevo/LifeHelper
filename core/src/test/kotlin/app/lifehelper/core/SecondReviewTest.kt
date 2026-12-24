package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One test for each bug found in the second full review. */
class SecondReviewTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }
    private val quick = library.filter { it.type == ItemType.QUICK_QUESTION }

    private fun answer(s: JournalState, item: LibraryItem, day: Long): JournalState = when (item.format) {
        Format.SPECTRUM -> ProfileLogic.answerSpectrum(s, item, 80, 70, 90, day)
        Format.GRID -> ProfileLogic.answerGrid(s, item, 80, 80, day)
        else -> ProfileLogic.answerQuickQuestion(s, item, listOf(item.choices.first()), day)
    }

    // ---- Quick answers count as activity ----

    @Test fun aWeekOfQuickQuestionsIsNotAnEmptyWeek() {
        var s = JournalState()
        quick.take(3).forEachIndexed { i, q -> s = answer(s, q, 100L + i) }
        s = WorryMap.rate(s, "work-job", 6, 3, 7, 103)
        assertEquals(4, Journal.daysCheckedInThisWeek(s, 104))
        val r = WeeklyReview.build(s, byId, 104)
        assertEquals(4, r.daysAnswered)
        assertTrue(r.summary.startsWith("You checked in on 4 of 7 days (4 quick answers)."), r.summary)
    }

    @Test fun eveningReminderStaysQuietOnceAnyQuestionIsAnswered() {
        val s = JournalState()
        assertTrue(ReminderPlan.shouldShow(ReminderKind.EVENING, s, 100))
        assertFalse(ReminderPlan.shouldShow(ReminderKind.EVENING, answer(s, quick.first(), 100), 100))
        assertFalse(ReminderPlan.shouldShow(ReminderKind.EVENING, WorryMap.rate(s, "work-job", 6, 3, 7, 100), 100))
        assertTrue(ReminderPlan.shouldShow(ReminderKind.EVENING, answer(s, quick.first(), 99), 100), "yesterday's answer doesn't count")
    }

    @Test fun weeklyReminderOnMondayKnowsTheReviewIsWritten() {
        val sunday = LocalDate.of(2026, 12, 20).toEpochDay()
        val monday = sunday + 1
        val s = Journal.saveWeeklyNote(JournalState(), WeeklyNote(WeeklyReview.noteWeekEnd(monday), 1, "ok"))
        assertFalse(ReminderPlan.shouldShow(ReminderKind.WEEKLY, s, monday))
        assertFalse(ReminderPlan.shouldShow(ReminderKind.WEEKLY, s, sunday))
        assertTrue(ReminderPlan.shouldShow(ReminderKind.WEEKLY, s, sunday + 7))
    }

    // ---- Profiles ----

    @Test fun theDotLandsWhereYouPutItAndNewCluesMoveItFromThere() {
        val about = quick.filter { q -> q.format == Format.SPECTRUM && q.lenses.any { it.dim == "b5.extra" } }
        var s = JournalState()
        about.dropLast(1).forEachIndexed { i, q -> s = answer(s, q, 100L + i) }
        s = Lenses.setUsual(s, "b5.extra", 10, 120)
        assertEquals(10, Lenses.estimates(s, byId, 120).getValue("b5.extra").usual)
        val last = about.last()
        val up = if (last.lenses.first { it.dim == "b5.extra" }.reverse) 0 else 100
        s = ProfileLogic.answerSpectrum(s, last, up, up, up, 121)
        assertTrue(Lenses.estimates(s, byId, 121).getValue("b5.extra").usual in 11..50)
    }

    @Test fun questionsThatOnlyFeedHiddenSectionsStop() {
        val hidden = setOf(Lens.STRENGTHS, Lens.HOGAN_HPI, Lens.HOGAN_HDS, Lens.HOGAN_MVPI)
        var s = hidden.fold(JournalState()) { acc, l -> Lenses.setLensOff(acc, l, true) }
        var asked = 0
        while (true) {
            val q = ProfileLogic.nextQuickQuestion(s, library, 100, more = true) ?: break
            assertTrue(q.lenses.isEmpty() || q.lenses.any { Lenses.byId.getValue(it.dim).lens !in hidden }, q.id)
            s = answer(s, q, 100)
            asked++
        }
        assertTrue(asked > 50)
    }

    // ---- Worry map ----

    @Test fun slowRisksAreRatedOverYearsNotTheNextYear() {
        val slow = WorryMap.builtIn.filter { it.slow }.map { it.id }.toSet()
        assertEquals(setOf("health-slow", "money-later"), slow)
        assertTrue("years" in WorryMap.likelihoodQuestion(WorryMap.builtIn.first { it.slow }))
        assertTrue("next year" in WorryMap.likelihoodQuestion(WorryMap.builtIn.first { !it.slow }))
    }

    @Test fun reasonsFromTheOtherKindOfGapDontCarryOver() {
        val id = "home-road"
        var s = WorryMap.rate(JournalState(), id, 9, 1, 4, 1)
        s = WorryMap.answerWhy(s, id, WorryMap.Kind.OVER, listOf(WorryMap.overReasons[1]), "", 2)
        assertEquals(listOf(WorryMap.overReasons[1]), WorryMap.reasonsNow(s, WorryMap.points(s).single()))
        // Now a blind spot: the old reasons don't explain it, and it's worth asking about.
        s = WorryMap.rate(s, id, 0, 9, 9, 20)
        assertEquals(emptyList(), WorryMap.reasonsNow(s, WorryMap.points(s).single()))
        assertEquals(id, assertIs<WorryMap.Question.Why>(WorryMap.next(s, 21)).risk.id)
    }

    @Test fun addingAHiddenRiskAgainBringsItBackInsteadOfDoubling() {
        var s = WorryMap.addRisk(JournalState(), "Moving house", RiskArea.HOME, "a")
        s = WorryMap.setOff(s, "own-a", true)
        s = WorryMap.addRisk(s, "moving house", RiskArea.HOME, "b")
        assertEquals(listOf("own-a"), s.worry.custom.map { it.id })
        assertTrue(s.worry.off.isEmpty())
    }

    @Test fun yourOwnRiskCanBeDeletedWithItsRatings() {
        var s = WorryMap.addRisk(JournalState(), "Moving house", RiskArea.HOME, "a", slow = true)
        s = WorryMap.rate(s, "own-a", 9, 1, 1, 5)
        s = WorryMap.answerWhy(s, "own-a", WorryMap.Kind.OVER, listOf("x"), "", 5)
        s = WorryMap.removeOwn(s, "own-a")
        assertEquals(WorryState(), s.worry)
        assertNull(WorryMap.riskById(s, "own-a"))
        assertEquals(s, WorryMap.removeOwn(s, "work-job"), "built-in risks stay")
    }
}
