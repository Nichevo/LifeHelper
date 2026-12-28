package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimelineTest {
    private var n = 0
    /** A Monday. */
    private val today = LocalDate.of(2026, 12, 28).toEpochDay()
    private fun day(month: Int, day: Int) = LocalDate.of(2026, month, day).toEpochDay()
    private fun check(day: Long, energy: Int, pleasant: Int, tags: List<String> = emptyList(), word: String? = null) =
        FeelingCheck("c${n++}", day, 600, day * 100_000 + n, energy, pleasant, word = word, tags = tags)

    private val people = listOf(Person("1", "Friend A", PersonRole.FRIEND), Person("2", "Parent", PersonRole.FAMILY))
    private fun state(checks: List<FeelingCheck>) = JournalState(feelings = checks, profile = Profile(people = people))
    private fun lanes(s: JournalState, span: Timeline.Span = Timeline.Span.WEEKS) = Timeline.lanes(s, emptyMap(), span, today)

    /** Good days for eight weeks, with a dip on the days in [low]. */
    private fun dipping(vararg low: LongRange, tags: (Long) -> List<String> = { emptyList() }) =
        state((today - 55..today).map { d -> if (low.any { d in it }) check(d, -40, -80, tags(d)) else check(d, -20, 50, tags(d)) })

    @Test fun eachSpanEndsTodayAndStartsWhereItSays() {
        val s = state(listOf(check(today - 100, 0, 0)))
        assertEquals(7, Timeline.range(s, Timeline.Span.WEEK, today).days)
        assertEquals(56, Timeline.range(s, Timeline.Span.WEEKS, today).days)
        assertEquals(today - 100, Timeline.range(s, Timeline.Span.ALL, today).first)
        assertEquals(14, Timeline.range(JournalState(), Timeline.Span.ALL, today).days)
        assertEquals(Timeline.Span.WEEKS, Timeline.startWith(s, today))
        assertEquals(Timeline.Span.ALL, Timeline.startWith(state(listOf(check(today - 12, 0, 0))), today))
    }

    @Test fun aPointAcrossTheLanesIsTheDayUnderIt() {
        val r = Timeline.Range(100, 109)
        (r.first..r.last).forEach { assertEquals(it, r.dayAt(r.place(it))) }
        assertEquals(100, r.dayAt(-0.2f))
        assertEquals(109, r.dayAt(1f))
    }

    @Test fun datesAlongTheTopNeverCrowd() {
        listOf(7, 14, 20, 56, 90, 400).forEach { days ->
            val ticks = Timeline.ticks(Timeline.Range(today - days + 1, today))
            assertTrue(ticks.size in 2..9, "$days days: ${ticks.size}")
        }
        assertEquals("3 Nov", Timeline.ticks(Timeline.Range(day(11, 3), today))[0].second)
        assertEquals("Tue 22", Timeline.ticks(Timeline.Range(day(12, 22), today))[0].second)
    }

    @Test fun daysWithATagJoinIntoRunsAndNamesStayOut() {
        val checks = listOf(10L, 11L, 13L, 30L).map { check(today - it, 40, -60, listOf("Slept badly", "Friend A")) } + check(today - 1, -40, 60, listOf("Outdoors"))
        val runs = Timeline.goingOn(state(checks), Timeline.Range(today - 55, today))
        assertEquals(listOf("Slept badly", "Outdoors", "Slept badly"), runs.map { it.label })
        assertEquals(3, runs[0].days)
        assertEquals(today - 13 to today - 10, runs[0].from to runs[0].to)
        assertEquals(Quadrant.WOUND_UP, runs[0].area)
        assertEquals(Quadrant.SETTLED, runs[1].area)
    }

    @Test fun notesCountAsWritingAndTheirTopicsAsGoingOn() {
        val s = JournalState(
            noteReadings = listOf(
                NoteReading("a", today - 2, "Monday", EntryTags(themes = listOf("conflict"))), NoteReading("b", today - 1, "Tuesday", EntryTags(themes = listOf("conflict"))),
                NoteReading("c", today, "Taken out", EntryTags(themes = listOf("needs")), off = true),
            ),
            journalLinks = listOf(JournalLink("l", today - 1, "Friend A", noteTitle = "Tuesday"), JournalLink("m", today - 4, "Friend A", noteTitle = "Earlier")),
            entries = listOf(Entry("e", today - 1, 1, "x", 3, 3, text = "Hello")),
        )
        val r = Timeline.Range(today - 55, today)
        assertEquals(listOf("Conflict" to 2), Timeline.goingOn(s, r).map { it.label to it.days })
        assertEquals(
            listOf(Timeline.Written(today - 4, 1, 0), Timeline.Written(today - 2, 1, 0), Timeline.Written(today - 1, 1, 5)),
            Timeline.written(s, r),
        )
    }

    @Test fun peopleAreInOrderOfHowOftenTheyCameUpAndHiddenOnesAreNot() {
        val checks = listOf(check(today, 0, 60, listOf("Parent")), check(today - 1, 0, -60, listOf("Friend A")), check(today - 1, 0, 60, listOf("Friend A")))
        val r = Timeline.Range(today - 55, today)
        val who = Timeline.who(state(checks), emptyMap(), r, 4)
        assertEquals(listOf("Friend A", "Parent"), who.map { it.label })
        assertEquals(listOf(Timeline.Meeting(today - 1, 2, Tone.MIXED)), who[0].meetings)
        val hidden = state(checks).let { it.copy(profile = it.profile.copy(linkEdits = listOf(LinkEdit(ConnectionWeb.ME, ConnectionWeb.personId("Friend A"), hidden = true)))) }
        assertEquals(listOf("Parent"), Timeline.who(hidden, emptyMap(), r, 4).map { it.label })
    }

    @Test fun aDipAndTheWayBackMakeTheTitle() {
        val s = dipping(day(12, 13)..day(12, 17))
        val dip = Timeline.stretches(lanes(s).mood).single()
        assertTrue(dip.low && dip.peak in day(12, 14)..day(12, 16), dip.toString())
        assertEquals("A rough patch in mid-December, and a quick way back up", Timeline.headline(lanes(s), Timeline.Span.WEEKS, today))
    }

    @Test fun aDipThatIsStillGoingSaysSo() {
        val title = Timeline.headline(lanes(dipping(day(12, 22)..today)), Timeline.Span.WEEKS, today)
        assertTrue(title.startsWith("Heavier going since 2"), title)
    }

    @Test fun evenWeeksAndFewDaysHaveTheirOwnTitles() {
        assertEquals("Steady going, with no big swings", Timeline.headline(lanes(dipping()), Timeline.Span.WEEKS, today))
        assertEquals("Your days, side by side", Timeline.headline(lanes(JournalState()), Timeline.Span.WEEKS, today))
        assertEquals("An even sort of week", Timeline.headline(lanes(dipping(), Timeline.Span.WEEK), Timeline.Span.WEEK, today))
        val week = dipping(day(12, 24)..day(12, 24))
        assertTrue(Timeline.headline(lanes(week, Timeline.Span.WEEK), Timeline.Span.WEEK, today).startsWith("Thursday was the heaviest day"))
    }

    @Test fun whatHardPatchesShareBeforeTheyStartIsNoticed() {
        val bad = setOf(day(11, 18), day(11, 19), day(12, 12), day(12, 13))
        val s = dipping(day(11, 20)..day(11, 24), day(12, 14)..day(12, 18)) { if (it in bad) listOf("Slept badly") else emptyList() }
        val first = Timeline.notices(s, emptyMap(), lanes(s), Timeline.Span.WEEKS, today).first()
        assertEquals("Bad sleep comes first", first.title)
        assertEquals("Both hard patches started within a few days of it.", first.text)
        assertTrue(first.days.isNotEmpty() && bad.containsAll(first.days), first.days.toString())
        // There most days, it leads nowhere.
        val always = dipping(day(11, 20)..day(11, 24), day(12, 14)..day(12, 18)) { listOf("Slept badly") }
        assertTrue(Timeline.notices(always, emptyMap(), lanes(always), Timeline.Span.WEEKS, today).none { it.title.startsWith("Bad sleep") })
    }

    @Test fun someoneWhoWentQuietIsNoticed() {
        val s = state((today - 40..today - 30 step 2).map { check(it, 0, 60, listOf("Friend A")) })
        val quiet = Timeline.notices(s, emptyMap(), lanes(s), Timeline.Span.WEEKS, today).single { it.title == "Friend A has gone quiet" }
        assertEquals("No mention since 28 November. They were good days when they did come up.", quiet.text)
        assertEquals(6, quiet.days.size)
    }

    @Test fun aDayTellsWhatLedUpToItAndWhatCameNext() {
        val d = day(12, 17)
        val s = state(
            listOf(
                check(d - 2, 0, -20, listOf("Slept badly")), check(d - 1, 0, -60, listOf("Slept badly", "Parent")),
                check(d, 60, -60, listOf("Work stress"), "Anxious"), check(d, -60, -60, word = "Drained"),
                check(d + 1, -20, -60), check(d + 3, -40, 60, listOf("Outdoors")),
            ),
        ).copy(unpacks = listOf(Unpack("u", d + 2, 1)))
        val story = Timeline.story(s, emptyMap(), d, today)
        assertEquals("Anxious, then drained", story.title)
        assertEquals("Checked in twice. Stress 3.5 of 5.", story.detail)
        assertEquals(listOf("Work stress"), story.tags)
        assertEquals("On two of the three days before, you slept badly. Parent came up the day before, and it was tense.", story.before)
        assertEquals("You used Unpack a feeling two days later. By Sunday it had lifted and you were settled.", story.after)
        assertTrue("that Thursday" in assertNotNull(story.question))
    }

    @Test fun daysBeforeThatShareTwoThingsReadAsOneThought() {
        val s = state(listOf(1L, 2L).map { check(today - it, 0, 0, listOf("Outdoors", "Busy day")) } + check(today, 0, 0))
        assertEquals("On two of the three days before, you got outside. Things were busy on two of them as well.", Timeline.story(s, emptyMap(), today, today).before)
    }

    @Test fun aDayWithOnlyANoteIsToldByTheNote() {
        val s = JournalState(noteReadings = listOf(NoteReading("a", today - 2, "Saturday", EntryTags(themes = listOf("conflict"), emotions = listOf("Hurt", "Angry"), tone = Tone.TENSE))))
        val story = Timeline.story(s, emptyMap(), today - 2, today)
        assertEquals("Hurt, angry", story.title)
        assertEquals("Going by what you wrote.", story.detail)
        assertEquals(Quadrant.WOUND_UP, story.area)
        assertEquals(listOf("Saturday"), story.notes)
    }

    @Test fun aDayWithNothingSavedAsksNothing() {
        val story = Timeline.story(state(emptyList()), emptyMap(), today - 3, today)
        assertTrue(story.empty)
        assertEquals("Nothing saved", story.title)
        assertNull(story.before)
        assertNull(story.after)
    }

    @Test fun everyQuestionReadsProperlyForAnyDay() {
        (0L..30L).forEach { back ->
            listOf(-80, 0, 80).forEach { p ->
                val q = assertNotNull(Timeline.story(state(listOf(check(today - back, 0, p, listOf("Parent")))), emptyMap(), today - back, today).question)
                assertTrue("{" !in q && "on today" !in q && "on yesterday" !in q && q.endsWith("?"), q)
            }
        }
    }
}
