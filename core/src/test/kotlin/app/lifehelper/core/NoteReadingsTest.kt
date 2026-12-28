package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NoteReadingsTest {
    private val today = LocalDate.parse("2026-12-21").toEpochDay()
    private val state = JournalState(profile = Profile(people = listOf(Person("1", "Partner", PersonRole.PARTNER))))

    private fun note(date: String, text: String) = JournalNotes.Note("Daily/$date.md", text, LocalDate.parse(date).toEpochDay())

    private val alone = note(
        "2026-12-20",
        """
        # Evening
        - Work was a lot today, three meetings back to back and a deadline moved up.
        - I felt drained and exhausted by the time I got home.
        - I should have said no to the extra job. My fault really.
        """.trimIndent(),
    )

    @Test fun aNoteThatMentionsNoOneIsStillReadForWhatItIsAbout() {
        val read = JournalNotes.readNotes(listOf(alone), state, today)
        assertEquals(1, read.size)
        val r = read[0]
        assertEquals(JournalNotes.readingId(alone.path), r.id)
        assertEquals(LocalDate.parse("2026-12-20").toEpochDay(), r.day)
        assertTrue("work-stress" in r.tags.themes, r.tags.toString())
        assertTrue("energy" in r.tags.themes, r.tags.toString())
        assertTrue("self-blame" in r.tags.traps, r.tags.toString())
        assertTrue(r.tags.people.isEmpty())
        // Nothing here suggests a link: no one is mentioned.
        assertTrue(JournalNotes.suggest(listOf(alone), state, today).isEmpty())
    }

    @Test fun aNoteIsReadOnceAndAgainOnlyWhenItChanges() {
        val first = JournalNotes.saveReadings(state, JournalNotes.readNotes(listOf(alone), state, today))
        assertTrue(JournalNotes.readNotes(listOf(alone), first, today).isEmpty())
        val edited = alone.copy(text = alone.text + "\n- Went for a walk and felt calm afterwards.")
        val again = JournalNotes.readNotes(listOf(edited), first, today)
        assertEquals(1, again.size)
        val saved = JournalNotes.saveReadings(first, again)
        assertEquals(1, saved.noteReadings.size)
        assertTrue("calm" in saved.noteReadings[0].tags.emotions)
    }

    @Test fun takingANoteOutKeepsNothingButStopsItBeingReadAgain() {
        val read = JournalNotes.saveReadings(state, JournalNotes.readNotes(listOf(alone), state, today))
        val out = JournalNotes.takeOutReading(read, read.noteReadings[0].id)
        val r = out.noteReadings.single()
        assertTrue(r.off)
        assertTrue(r.tags.themes.isEmpty() && r.noteTitle == null && r.stamp == null)
        assertTrue(JournalNotes.readNotes(listOf(alone), out, today).isEmpty())
        assertTrue(JournalNotes.readingsIn(out, 0..today).isEmpty())
        assertEquals(1, JournalNotes.readNotes(listOf(alone), JournalNotes.restoreReadings(out), today).size)
    }

    @Test fun shortNotesAndNotesWithNothingToReadAreLeftOut() {
        val short = note("2026-12-19", "Work. Tired.")
        val plain = note("2026-12-18", "Bought bread, milk and eggs at the shop and then walked the long way round past the park and the old library.")
        assertTrue(JournalNotes.readNotes(listOf(short, plain), state, today).isEmpty())
    }

    @Test fun oldNotesAreLeftOut() {
        val old = note("2026-09-01", alone.text)
        assertTrue(JournalNotes.readNotes(listOf(old), state, today, days = 60).isEmpty())
    }

    @Test fun aLongNoteIsReadInPiecesBetweenParagraphs() {
        val para = "This is a line about how the week went and what I did about it. ".repeat(6).trim()
        val body = List(8) { para }.joinToString("\n")
        val pieces = JournalNotes.pieces(body)
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.length <= JournalNotes.PIECE_CHARS })
        assertEquals(body.replace("\n", ""), pieces.joinToString("").replace("\n", ""))
    }

    @Test fun theModelsReadingOfEachPieceIsPutTogether() {
        val r = JournalNotes.readNotes(listOf(alone), state, today).single()
        val read = JournalNotes.withModel(
            r,
            listOf(
                """{"emotions":["overwhelmed"],"themes":["work-stress"],"traps":["self-blame"],"tone":"tense"}""",
                """{"emotions":["calm"],"themes":["connection"],"traps":[],"tone":"warm"}""",
                null,
            ),
        )
        assertTrue(read.tags.byModel)
        assertEquals(Tone.MIXED, read.tags.tone)
        assertEquals(listOf("connection", "work-stress"), read.tags.themes)
        assertEquals(listOf("self-blame"), read.tags.traps)
        // Nothing usable: the rules' reading stays.
        assertEquals(r, JournalNotes.withModel(r, listOf("no json here", null)))
    }

    private fun reading(i: Int, day: Long, themes: List<String>, traps: List<String> = emptyList()) =
        NoteReading("n$i", day, "Note $i", EntryTags(themes = themes, traps = traps))

    @Test fun topicsYouKeepWritingAboutBecomePatterns() {
        val notes = (1..4).map { reading(it, today - it, listOf("energy")) } + reading(5, today - 5, listOf("conflict"))
        val found = Patterns.find(state.copy(noteReadings = notes), emptyMap(), today)
        assertNotNull(found.firstOrNull { it.id == "pattern:note-topic:energy" })
        assertFalse(found.any { it.id == "pattern:note-topic:conflict" })
        // A note taken out doesn't count.
        val fewer = notes.map { if (it.id in setOf("n1", "n2")) it.copy(off = true) else it }
        assertFalse(Patterns.find(state.copy(noteReadings = fewer), emptyMap(), today).any { it.id == "pattern:note-topic:energy" })
    }

    @Test fun thinkingHabitsInNotesCountWithThoseInAnswers() {
        val notes = (1..3).map { reading(it, today - it, listOf("energy"), listOf("self-blame")) }
        assertTrue(Patterns.find(state.copy(noteReadings = notes), emptyMap(), today).any { it.id == "pattern:trap:self-blame" })
    }

    @Test fun notesTopicsLeadTheDailyQuestionsAndTheWeeklyReview() {
        val notes = listOf(reading(1, today - 1, listOf("energy"), listOf("self-blame")), reading(2, today - 2, listOf("energy")))
        val s = state.copy(noteReadings = notes)
        assertTrue("energy" in Journal.recentThemes(s, emptyMap(), today, days = 7))
        val review = WeeklyReview.build(s, emptyMap(), today)
        assertEquals(2, review.notes)
        assertEquals("energy", review.topThemes.first())
        assertTrue("journal note" in review.summary, review.summary)
        assertEquals(listOf("self-blame"), review.traps)
    }

    @Test fun readingsSyncByIdBetweenPhoneAndPc() {
        val pc = state.copy(noteReadings = listOf(reading(1, today, listOf("energy"))))
        val merged = Sync.merge(Sync.Snapshot("phone", 2, state), null, Sync.Snapshot("pc", 1, pc)).state
        assertEquals(pc.noteReadings, merged.noteReadings)
        // Taken out on the phone: the PC's copy follows.
        val out = JournalNotes.takeOutReading(merged, "n1")
        val back = Sync.merge(Sync.Snapshot("pc", 3, pc), pc, Sync.Snapshot("phone", 4, out)).state
        assertTrue(back.noteReadings.single().off)
    }
}
