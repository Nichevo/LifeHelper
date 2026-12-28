package app.lifehelper.core

import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class HealthTest {
    private val today = LocalDate.of(2026, 12, 28).toEpochDay()

    @Test fun `the mood file has only the day's average mood and how many check-ins`() {
        var state = JournalState()
        state = state.copy(
            moodLogs = listOf(MoodLog(today - 1, 1, 4), MoodLog(today - 1, 2, 3), MoodLog(today - 3, 3, 2), MoodLog(today - 500, 4, 5)),
            entries = listOf(
                Entry("e1", today - 1, 5, "p", mood = 5, stress = 2, text = "words that must never leave"),
                Entry("e2", today - 2, 6, "p", mood = 1, stress = 1, moodKnown = false, text = "a stand-in mood"),
            ),
        )
        val days = Health.moodDays(state, today)
        assertEquals(listOf(Health.MoodDay(today - 3, 2.0, 1), Health.MoodDay(today - 1, 4.0, 3)), days)
        val text = Health.moodFile(days, Instant.parse("2026-12-28T00:00:00Z"))
        assertFalse("words" in text)
        val o = Json.parseToJsonElement(text).jsonObject
        assertEquals("LifeHelper", o["from"].toString().trim('"'))
        val first = o["days"]!!.jsonArray[0].jsonObject
        assertEquals(setOf("date", "mood", "checkins"), first.keys)
        assertEquals("\"2026-12-25\"", first["date"].toString())
    }

    @Test fun `HealthDashboard's file keeps only the stress numbers`() {
        val text = """
            {"from":"HealthDashboard","version":1,"written":"2026-12-28T06:00:00Z",
             "days":[
               {"date":"2026-12-26","stressHighMin":95,"recoveryHighMin":40.4,"hrv":38,"restingHr":54,"readiness":71,"notes":"ignored"},
               {"date":"2026-12-27","stressHighMin":null,"hrv":41},
               {"date":"2026-12-27x","hrv":41},
               {"date":"2026-12-20","readiness":400},
               {"date":"2026-12-21"}
             ]}
        """.trimIndent()
        val days = assertNotNull(Health.parseStress(text))
        assertEquals(2, days.size)
        assertEquals(HealthDay(today - 2, 95, 40, 38, 54, 71), days[0])
        assertEquals(HealthDay(today - 1, hrv = 41), days[1])
        assertNull(Health.parseStress("not json"))
        assertNull(Health.parseStress("""{"minutes":{}}"""))
        assertEquals("High stress 1 h 35, recovery 40 min, HRV 38 ms, resting heart rate 54, readiness 71.", Health.words(days[0]))
    }

    @Test fun `merging the same days again changes nothing, and the days sync`() {
        val d = HealthDay(today - 1, stressMin = 60)
        val once = Health.merge(JournalState(), listOf(d))
        assertSame(once, Health.merge(once, listOf(d)))
        assertEquals(30, Health.merge(once, listOf(d.copy(stressMin = 30))).healthDays.single().stressMin)
        assertEquals(once.healthDays, Journal.decode(Journal.encode(once)).healthDays)
        assertTrue(Health.forget(once).healthDays.isEmpty())
    }

    @Test fun `days with more high stress that felt worse show up as a pattern`() {
        var state = JournalState()
        val days = mutableListOf<HealthDay>()
        for (i in 1L..14L) {
            val day = today - i
            val tense = i % 2 == 0L
            days += HealthDay(day, stressMin = if (tense) 150 else 30, hrv = 40, readiness = 75)
            state = state.copy(moodLogs = state.moodLogs + MoodLog(day, day * 1000, if (tense) 2 else 4))
        }
        state = Health.merge(state, days)
        val found = Health.find(state, today)
        val f = found.first { it.sign == Health.Sign.STRESS }
        assertFalse(f.helps)
        assertEquals(7, f.compare.daysWith)
        assertEquals(150.0, f.hardAverage)
        assertEquals("On average 2 h 30 against 30 min", f.amounts())
        assertTrue(found.none { it.sign == Health.Sign.HRV }) // the same every night: nothing to compare
        assertTrue(Health.find(JournalState(), today).isEmpty())
    }

    @Test fun `a high day is high for this person, never under an hour`() {
        val calm = (1L..20L).map { HealthDay(today - it, stressMin = 10 + it.toInt()) }
        assertEquals(Health.HIGH_FLOOR, Health.highStress(Health.merge(JournalState(), calm), today))
        val busy = (1L..20L).map { HealthDay(today - it, stressMin = 60 + 10 * it.toInt()) }
        val s = Health.merge(JournalState(), busy)
        assertEquals(220, Health.highStress(s, today))
        assertTrue(Health.dayLine(s, today - 20, 220)!!.endsWith("than most of your days."))
        assertFalse(Health.dayLine(s, today - 1, 220)!!.contains("most of your days"))
        assertNull(Health.dayLine(s, today, 220))
    }

    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())

    private fun usual(extra: List<HealthDay>): JournalState =
        Health.merge(JournalState(), (2L..30L).map { HealthDay(today - it, stressMin = 30 + (it % 5).toInt() * 10, hrv = 40 + (it % 4).toInt(), readiness = 75 + (it % 6).toInt()) } + extra)

    @Test fun `a high-stress day or a run-down night leads the next day's prompt`() {
        val hot = usual(listOf(HealthDay(today - 1, stressMin = 190, hrv = 43, readiness = 80)))
        assertEquals(setOf(DayShape.BODY_STRESS), Health.shapes(hot, today).keys)
        val pick = assertNotNull(WidgetSummary.todaysPrompt(hot, library, today))
        assertEquals(DayShape.BODY_STRESS, pick.afterDay)
        val ranked = Matcher(kotlin.random.Random(1)).rank(library, Journal.matchContext(hot, library, today, null, null))
        assertTrue("your ring counted 3 h 10 of high stress yesterday" in ranked.first().reasons)

        val low = usual(listOf(HealthDay(today, hrv = 44, readiness = 61)))
        assertEquals(mapOf(DayShape.RUN_DOWN to "your ring's readiness is 61, low for you"), Health.shapes(low, today))
        val lowHrv = usual(listOf(HealthDay(today - 1, stressMin = 40, hrv = 30, readiness = 80)))
        assertEquals(mapOf(DayShape.RUN_DOWN to "your HRV was 30 ms last night, low for you"), Health.shapes(lowHrv, today))

        val plain = usual(listOf(HealthDay(today - 1, stressMin = 40, hrv = 43, readiness = 80)))
        assertTrue(Health.shapes(plain, today).isEmpty())
        assertTrue(Health.shapes(Health.merge(JournalState(), listOf(HealthDay(today - 1, hrv = 20, readiness = 30))), today).isEmpty(), "no usual yet")
    }

    @Test fun `days when the ring and the check-ins disagree are found and lead a question`() {
        // Calm is low energy and pleasant (stress 1); tense is high energy and unpleasant (stress 5).
        fun check(day: Long, stress: Int) = when (stress) {
            1 -> FeelingCheck("c$day", day, 600, day, energy = -90, pleasant = 90)
            5 -> FeelingCheck("c$day", day, 600, day, energy = 90, pleasant = -90)
            else -> FeelingCheck("c$day", day, 600, day, energy = 0, pleasant = 0)
        }
        var s = usual(listOf(HealthDay(today - 1, stressMin = 200, hrv = 43, readiness = 80), HealthDay(today - 3, stressMin = 10, hrv = 43, readiness = 80)))
        s = s.copy(feelings = listOf(check(today - 1, 1), check(today - 3, 5), check(today - 5, 3)))
        val gaps = Health.gaps(s, today)
        assertEquals(listOf(today - 1 to true, today - 3 to false), gaps.map { it.day to it.bodyMore })
        assertEquals(2, Health.gapLines(gaps).size)
        assertTrue(DayShape.BODY_UNNOTICED in Health.shapes(s, today))
        val pick = assertNotNull(WidgetSummary.todaysPrompt(s, library, today))
        assertTrue(pick.afterDay in setOf(DayShape.BODY_UNNOTICED, DayShape.BODY_STRESS))
        assertTrue(Health.gaps(usual(emptyList()), today).isEmpty())
    }

    @Test fun `the weekly review gets a line for the ring's week`() {
        val days = (0L..13L).map { i ->
            HealthDay(today - i, stressMin = if (i < 7 && i % 3 == 0L) 200 else 40, hrv = if (i < 7) 36 else 41, readiness = 72)
        }
        val s = Health.merge(JournalState(), days)
        assertEquals("Your body this week: 3 high-stress days, HRV 36 ms (down 5 on last week) and readiness 72.", Health.week(s, today))
        assertEquals("Your body this week (1 day): no high-stress days.", Health.week(Health.merge(JournalState(), listOf(HealthDay(today - 1, stressMin = 10))), today))
        assertNull(Health.week(JournalState(), today))
        assertNotNull(WeeklyReview.build(s, emptyMap(), today).bodyWeek)
    }

    @Test fun `when most days sit at the harder end, the middle counts as harder`() {
        var state = JournalState()
        val days = (1L..12L).map { i ->
            val calm = i % 3 == 0L
            state = state.copy(moodLogs = state.moodLogs + MoodLog(today - i, i, if (calm) 4 else 2))
            HealthDay(today - i, stressMin = if (calm) 30 else 150)
        }
        val f = Health.find(Health.merge(state, days), today).single()
        assertEquals(8, f.compare.daysWith)
        assertTrue(f.detail().contains("days of 2 h 30 or more"))
    }
}
