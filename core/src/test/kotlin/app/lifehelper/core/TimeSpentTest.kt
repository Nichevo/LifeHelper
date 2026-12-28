package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TimeSpentTest {
    private val today = LocalDate.of(2026, 12, 28).toEpochDay()

    @Test fun `a LifeData day file keeps only its day and minutes`() {
        val text = """
            {
              "date": "2026-12-22",
              "tags": ["holiday"],
              "minutes": {"Home":780,"Exercise":50,"Private":30},
              "visits": [
                {"place":"Somewhere","group":"Exercise","from":"06:21","to":"07:11"}
              ]
            }
        """.trimIndent()
        val d = assertNotNull(TimeSpent.parse(text))
        assertEquals(LocalDate.of(2026, 12, 22).toEpochDay(), d.day)
        assertEquals(mapOf("Home" to 780, "Exercise" to 50, "Private" to 30), d.minutes)
    }

    @Test fun `files without minutes or a date are not days`() {
        assertNull(TimeSpent.parse("""{"date":"2026-12-22","trips":[]}"""))
        assertNull(TimeSpent.parse("""{"minutes":{"Home":5}}"""))
        assertNull(TimeSpent.parse("not json"))
        assertEquals(LocalDate.of(2026, 1, 2).toEpochDay(), TimeSpent.dayOfFile("2026-01-02.json"))
        assertNull(TimeSpent.dayOfFile("export.geojson"))
    }

    @Test fun `merging the same day again changes nothing`() {
        val d = TimeDay(today - 1, mapOf("Home" to 600))
        val once = TimeSpent.merge(JournalState(), listOf(d))
        assertSame(once, TimeSpent.merge(once, listOf(d)))
        val fixed = TimeSpent.merge(once, listOf(d.copy(minutes = mapOf("Home" to 500))))
        assertEquals(500, fixed.timeDays.single().minutes["Home"])
    }

    @Test fun `days with more social time that went better show up as a pattern`() {
        var state = JournalState()
        val days = mutableListOf<TimeDay>()
        for (i in 1L..14L) {
            val day = today - i
            val social = i % 2 == 0L
            days += TimeDay(day, mapOf("Home" to 700, "Work" to 400, "Social" to if (social) 180 else 20))
            state = state.copy(moodLogs = state.moodLogs + MoodLog(day, day * 1000, if (social) 4 else 2))
        }
        state = TimeSpent.merge(state, days)
        val f = TimeSpent.find(state, today).first { it.group == "Social" }
        assertTrue(f.helps)
        assertEquals("More Social time", f.title)
        assertEquals(7, f.compare.daysWith)
        assertEquals(3.0, f.moreHours)
        assertTrue(TimeSpent.find(state, today).none { it.group == "Home" }) // the same every day: nothing to compare
    }

    @Test fun `the week says where the hours went and what moved`() {
        val days = (0L..13L).map { i -> TimeDay(today - i, mapOf("Work" to 480, "Social" to if (i < 7) 120 else 30)) }
        val state = TimeSpent.merge(JournalState(), days)
        val w = assertNotNull(TimeSpent.week(state, today))
        assertEquals("Where your week went: Work 56 h, Social 14 h. Social up 11 h on last week.", w.line())
        assertNull(TimeSpent.week(JournalState(), today))
        assertNotNull(WeeklyReview.build(state, emptyMap(), today).time)
    }

    @Test fun `time days sync between phone and PC`() {
        val a = TimeSpent.merge(JournalState(), listOf(TimeDay(today - 1, mapOf("Home" to 600))))
        val back = Journal.decode(Journal.encode(a))
        assertEquals(a.timeDays, back.timeDays)
    }
}
