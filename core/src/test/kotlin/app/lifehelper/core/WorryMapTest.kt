package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorryMapTest {
    private val a = WorryMap.builtIn[0].id
    private val b = WorryMap.builtIn[1].id

    @Test fun gapsSortOverWorryFromBlindSpots() {
        var s = WorryMap.rate(JournalState(), a, worry = 9, likelihood = 2, impact = 8, today = 10)
        s = WorryMap.rate(s, b, worry = 1, likelihood = 7, impact = 7, today = 10)
        val pts = WorryMap.points(s).associateBy { it.risk.id }
        assertEquals(WorryMap.Kind.OVER, pts.getValue(a).kind)
        assertEquals(4.0, pts.getValue(a).size)
        assertEquals(WorryMap.Kind.BLIND, pts.getValue(b).kind)
        assertTrue(WorryMap.summary(s).contains("may deserve more thought"))
    }

    @Test fun oneQuestionADayUnratedFirstThenGapsThenReRates() {
        var s = JournalState()
        val first = assertIs<WorryMap.Question.Rate>(WorryMap.next(s, 1))
        assertEquals(a, first.risk.id)
        s = WorryMap.rate(s, a, 9, 1, 4, 1)
        assertNull(WorryMap.next(s, 1))
        // With a clear gap, the next day looks into it before rating more.
        val why = assertIs<WorryMap.Question.Why>(WorryMap.next(s, 2))
        assertEquals(a, why.risk.id)
        s = WorryMap.answerWhy(s, a, why.point.kind, listOf(WorryMap.overReasons[0]), "  ", 2)
        assertEquals("", s.worry.whys.single().meaning)
        val next = assertIs<WorryMap.Question.Rate>(WorryMap.next(s, 3))
        assertEquals(b, next.risk.id)
        // Once everything is rated, an old rating comes back.
        WorryMap.builtIn.forEach { s = WorryMap.rate(s, it.id, 5, 5, 5, 4) }
        assertNull(WorryMap.next(s, 5))
        val again = assertIs<WorryMap.Question.Rate>(WorryMap.next(s, 4L + WorryMap.RERATE_DAYS))
        assertNotNull(again.last)
    }

    @Test fun skipMovesOnAndMoreNeverRepeatsToday() {
        var s = JournalState()
        val q = assertNotNull(WorryMap.next(s, 1))
        s = WorryMap.skip(s, q, 1)
        assertNull(WorryMap.next(s, 1))
        val extra = assertNotNull(WorryMap.next(s, 1, more = true))
        assertTrue(extra.risk.id != q.risk.id)
    }

    @Test fun pairAndDrift() {
        var s = WorryMap.rate(JournalState(), a, 8, 5, 5, 1)
        s = WorryMap.rate(s, b, 2, 5, 6, 1)
        val (hi, lo) = assertNotNull(WorryMap.matchedPair(s))
        assertEquals(a, hi.risk.id)
        assertEquals(b, lo.risk.id)
        s = WorryMap.rate(s, a, 4, 5, 5, 70)
        val p = WorryMap.points(s).first { it.risk.id == a }
        assertEquals("Worry 8 in M1, 4 now", WorryMap.drift(p) { "M$it" })
    }

    @Test fun ownRisksAndOff() {
        var s = WorryMap.addRisk(JournalState(), "Moving house", RiskArea.HOME, "x")
        s = WorryMap.addRisk(s, "moving house", RiskArea.HOME, "y")
        assertEquals(1, s.worry.custom.size)
        s = WorryMap.setOff(s, a, true)
        assertEquals(WorryMap.builtIn.size, WorryMap.risks(s).size)
        assertTrue(WorryMap.risks(s).none { it.id == a })
    }
}
