package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeskTest {
    private var n = 0
    private val today = 20_000L
    private fun check(day: Long, energy: Int, pleasant: Int, tags: List<String> = emptyList(), word: String? = null) =
        FeelingCheck("c${n++}", day, 600, day * 100_000 + n, energy, pleasant, word = word, tags = tags)

    private val people = listOf(
        Person("1", "Friend A", PersonRole.FRIEND), Person("2", "Friend B", PersonRole.FRIEND), Person("3", "Parent", PersonRole.FAMILY),
    )
    private fun state(checks: List<FeelingCheck>, edits: List<LinkEdit> = emptyList()) =
        JournalState(feelings = checks, profile = Profile(people = people, linkEdits = edits))

    @Test fun whoeverCameUpMostThisWeekIsFirstAndOneQuietPersonIsKept() {
        val checks = listOf(
            check(today, 0, 60, listOf("Parent")),
            check(today - 1, 0, -60, listOf("Friend A")), check(today - 2, 0, -60, listOf("Friend A")),
            check(today - 30, 0, 60, listOf("Friend B")),
        )
        val minds = Desk.onYourMind(state(checks), emptyMap(), today)
        assertEquals(listOf("Friend A", "Parent", "Friend B"), minds.map { it.label })
        assertEquals("Twice this week, both tense", minds[0].text)
        assertEquals("Once this week, warm", minds[1].text)
        assertEquals("Hasn't come up for four weeks", minds[2].text)
        assertTrue(minds[2].quiet)
        assertEquals(Tone.TENSE, minds[0].tone)
    }

    @Test fun hiddenLinksStayHiddenAndYourOwnToneWins() {
        val checks = listOf(check(today, 0, -60, listOf("Friend A")), check(today, 0, 60, listOf("Parent")))
        val edits = listOf(
            LinkEdit(ConnectionWeb.ME, ConnectionWeb.personId("Parent"), hidden = true),
            LinkEdit(ConnectionWeb.ME, ConnectionWeb.personId("Friend A"), Tone.WARM),
        )
        val minds = Desk.onYourMind(state(checks, edits), emptyMap(), today)
        assertEquals(listOf("Friend A"), minds.map { it.label })
        assertEquals("Once this week", minds[0].text)
        assertEquals(Tone.WARM, minds[0].tone)
    }

    @Test fun nobodyYetIsAnEmptyList() = assertTrue(Desk.onYourMind(state(emptyList()), emptyMap(), today).isEmpty())

    @Test fun aPatternReadsAsASentenceAndTheObviousOneIsLeftOut() {
        // Calm days outside, tense days with work stress, over four weeks.
        val checks = (today - 27..today).map { d ->
            if (d % 2 == 0L) check(d, -60, 60, listOf("Outdoors")) else check(d, 80, -80, listOf("Work stress"))
        }
        val f = assertNotNull(Desk.pattern(state(checks), today))
        assertEquals("Outdoors", f.tag)
        assertEquals("Days you get outside are calmer", Desk.patternTitle(f))
        assertEquals("Average stress out of 5, last six weeks", Desk.patternBasis(f))
        assertNull(Desk.pattern(state(checks.take(3)), today))
        val f2 = f.copy(tag = "Friend A", measure = FactorPatterns.Measure.NEXT_DAY_MOOD, with = 3.5, without = 3.0)
        assertEquals("Days with Friend A are followed by slightly better ones", Desk.patternTitle(f2))
    }

    @Test fun theMoodLineSmoothsAndLeavesLongGapsOpen() {
        val checks = listOf(check(today - 40, 0, -100), check(today - 39, 0, 0), check(today - 3, 0, 100, word = "Calm"), check(today, 0, 0))
        val line = Desk.moodLine(state(checks), today)
        assertEquals(4, line.size)
        assertEquals(1.0, line[0].mood)
        // Mostly its own mood of 1, pulled towards the 3 of the day after.
        assertEquals((4 * 1.0 + 3 * 3.0) / 7, line[0].line, 0.001)
        assertEquals(listOf("Calm"), line[2].words)
        assertEquals(listOf(2, 2), Desk.runs(line).map { it.size })
        // Nothing older than eight weeks.
        assertTrue(Desk.moodLine(state(listOf(check(today - 56, 0, 0))), today).isEmpty())
    }

    @Test fun oneStandoutAWeekAtMost() {
        val steady = (today - 20..today).map { check(it, 0, 0) }.filter { it.day != today - 10 && it.day != today - 9 }
        val line = Desk.moodLine(state(steady + check(today - 10, 0, -100) + check(today - 9, 0, -60)), today)
        assertEquals(listOf(today - 10), Desk.standouts(line, today).map { it.day })
    }

    @Test fun aNewNoteKeepsTheQuestionOutOfTheText() {
        val day = LocalDate.of(2026, 3, 9).toEpochDay()
        val question = "What did you mean by \"fine\"? Say it: once/twice."
        assertEquals("2026-03-09 What did you mean by fine Say it once twice", ObsidianLinks.noteName(question, day))
        val uri = ObsidianLinks.newNote("My vault", null, question, day)
        assertTrue(uri.startsWith("obsidian://new?vault=My%20vault&name=2026-03-09%20What"), uri)
        assertFalse(uri.contains(' ') || uri.contains('+'))
        assertTrue("&file=Journal%2F2026-03-09" in ObsidianLinks.newNote("My vault", "Journal", question, day))
        // What Obsidian will save has no words of the person's own until they write some.
        val content = java.net.URLDecoder.decode(uri.substringAfter("&content="), "UTF-8")
        val note = JournalNotes.Note("${ObsidianLinks.noteName(question, day)}.md", content, day)
        assertEquals("", JournalNotes.peek(note))
        assertEquals(day, JournalNotes.dayOf(note))
        assertTrue(ObsidianLinks.noteName("word ".repeat(60), day).length <= 82)
    }

    @Test fun theLatestNoteIsTheNewestDatedOneWithWordsInIt() {
        val notes = listOf(
            JournalNotes.Note("Shopping.md", "Milk", today),
            JournalNotes.Note("${LocalDate.ofEpochDay(today)}.md", "---\ntags: x\n---\n", today),
            JournalNotes.Note("${LocalDate.ofEpochDay(today - 1)}.md", "# Tuesday\n\nWent for a walk.", today - 1),
        )
        val last = assertNotNull(JournalNotes.latest(notes, today))
        assertEquals("Went for a walk.", JournalNotes.peek(last))
        assertEquals("Shopping", JournalNotes.latest(notes.take(1), today)?.title)
        assertEquals("one two…", JournalNotes.peek(JournalNotes.Note("a.md", "one two, three", 1), max = 10))
    }
}
