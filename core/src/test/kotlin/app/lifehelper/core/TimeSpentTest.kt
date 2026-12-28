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

    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())

    private fun usual(extra: List<TimeDay>): JournalState =
        TimeSpent.merge(JournalState(), (2L..20L).map { TimeDay(today - it, mapOf("Home" to 840, "Work" to 480, "Social" to 90)) } + extra)

    @Test fun `yesterday's shape comes from its file against the usual`() {
        val big = usual(listOf(TimeDay(today - 1, mapOf("Home" to 700, "Social" to 300, "Exercise" to 60))))
        assertEquals(setOf(DayShape.LONG_SOCIAL, DayShape.MOVED), TimeSpent.shapes(big, today).keys)
        assertEquals("yesterday had 5 h with people", TimeSpent.shapes(big, today)[DayShape.LONG_SOCIAL])
        val home = usual(listOf(TimeDay(today - 1, mapOf("Home" to 1440))))
        assertEquals(setOf(DayShape.STAYED_HOME), TimeSpent.shapes(home, today).keys)
        val work = usual(listOf(TimeDay(today - 1, mapOf("Home" to 800, "Work" to 640))))
        assertEquals(setOf(DayShape.LONG_WORK), TimeSpent.shapes(work, today).keys)
        val quiet = TimeSpent.merge(usual(emptyList()), (1L..3L).map { TimeDay(today - it, mapOf("Home" to 900, "Work" to 480)) })
        assertTrue(DayShape.QUIET_DAYS in TimeSpent.shapes(quiet, today))
        assertTrue(TimeSpent.shapes(usual(emptyList()), today).isEmpty(), "nothing from yesterday yet")
    }

    @Test fun `a prompt made for yesterday's shape leads the day, and only then`() {
        assertTrue(Library.validate(library).isEmpty(), Library.validate(library).joinToString())
        val forShape = library.filter { it.afterDay != null }
        assertTrue(DayShape.entries.all { s -> forShape.any { it.afterDay == s } }, "every shape has a prompt")
        val big = usual(listOf(TimeDay(today - 1, mapOf("Home" to 700, "Social" to 300))))
        val pick = assertNotNull(WidgetSummary.todaysPrompt(big, library, today))
        assertEquals(DayShape.LONG_SOCIAL, pick.afterDay)
        val ranked = Matcher(kotlin.random.Random(1)).rank(library, Journal.matchContext(big, library, today, null, null))
        assertTrue("yesterday had 5 h with people" in ranked.first().reasons)
        val plain = usual(listOf(TimeDay(today - 1, mapOf("Home" to 840, "Work" to 480, "Social" to 90))))
        val none = Matcher(kotlin.random.Random(1)).rank(library, Journal.matchContext(plain, library, today, null, null))
        assertTrue(none.none { it.item.afterDay != null }, "no day prompts on an ordinary day")
        assertTrue(Matcher(kotlin.random.Random(1)).rank(library, Journal.matchContext(JournalState(), library, today, null, null)).none { it.item.afterDay != null })
    }

    @Test fun `the timeline splits each day into the biggest groups and Other`() {
        val state = TimeSpent.merge(JournalState(), listOf(
            TimeDay(today - 2, mapOf("Home" to 900, "Work" to 480, "Private" to 60)),
            TimeDay(today - 1, mapOf("Home" to 1000, "Social" to 200, "Shops" to 20)),
        ))
        val groups = TimeSpent.biggest(state, today - 7..today, n = 3)
        assertEquals(listOf("Home", "Work", "Social"), groups)
        val split = TimeSpent.splits(state, today - 7..today, groups)
        assertEquals(listOf("Home" to 900, "Work" to 480, TimeSpent.OTHER to 60), split[0].parts)
        assertEquals("Home 17 h, Social 3 h 20 and Shops 20 min.", TimeSpent.words(state, today - 1))
        assertNull(TimeSpent.words(state, today))
    }
}
