package app.lifehelper.core

import app.lifehelper.core.JournalNotes.Note
import app.lifehelper.core.JournalPage.Kind
import app.lifehelper.core.JournalPage.Shape
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalPageTest {
    private val today = LocalDate.of(2026, 12, 28).toEpochDay()
    private val people = listOf(Person("1", "Partner", PersonRole.PARTNER), Person("2", "Friend A", PersonRole.FRIEND))
    private val library = listOf("thought-check", "soft-startup", "wind-down", "sensory-break").associateWith {
        LibraryItem(id = it, type = ItemType.PRACTICE, track = Track.SELF, approach = "cbt", text = it, title = it)
    }

    private fun date(ago: Long) = LocalDate.ofEpochDay(today - ago).toString()

    private fun note(text: String, ago: Long = 0, name: String = "", savedAt: Long = 0) = Note("${date(ago)} $name".trim() + ".md", text, today - ago, savedAt)

    private val dinner = note(
        """
        ---
        tags: journal
        ---
        # Went quiet at dinner

        Partner asked how the day went and I gave the short version.
        I was so tired I could feel myself going.

        - It wasn't about dinner
        - [ ] Say **sorry** for the *silence*

        > They must think I'm annoyed with them.

        What I needed was a rest, and I felt hurt that nobody asked twice.
        ![[photo.png]]
        """.trimIndent(),
    )

    private fun state(notes: List<Note> = emptyList(), change: (JournalState) -> JournalState = { it }): JournalState {
        val s = JournalState(profile = Profile(people = people))
        return change(JournalNotes.saveReadings(s, JournalNotes.readNotes(notes, s, today)))
    }

    @Test fun aNoteIsLaidOutToReadWithoutItsMarkup() {
        val s = state()
        val blocks = JournalPage.blocks(dinner, JournalNotes.readingNow(dinner, s), people)
        assertEquals(listOf(Shape.TEXT, Shape.BULLET, Shape.BULLET, Shape.QUOTE, Shape.TEXT), blocks.map { it.shape })
        assertEquals("Partner asked how the day went and I gave the short version.\nI was so tired I could feel myself going.", blocks[0].text)
        assertEquals("Say sorry for the silence", blocks[2].text)
        assertTrue(blocks.none { "photo" in it.text || "tags" in it.text })
    }

    @Test fun theWordsItWasReadFromAreMarked() {
        val s = state()
        val blocks = JournalPage.blocks(dinner, JournalNotes.readingNow(dinner, s), people)
        fun words(kind: Kind) = blocks.flatMap { b -> b.marks.filter { it.kind == kind }.map { b.text.substring(it.from, it.to) } }
        assertEquals(listOf("Partner"), words(Kind.PERSON))
        assertEquals(listOf("tired", "annoyed", "hurt"), words(Kind.FEELING))
        assertEquals(listOf("They must"), words(Kind.HABIT))
        blocks.forEach { b -> b.marks.zipWithNext().forEach { (a, c) -> assertTrue(a.to <= c.from, "marks overlap in ${b.text}") } }
    }

    @Test fun aNoteIsCalledByWhatItSays() {
        assertEquals("Went quiet at dinner", JournalPage.title(dinner))
        assertEquals("Long walk", JournalPage.title(note("Out for an hour.", name = "- Long walk")))
        assertEquals("What did you need?", JournalPage.title(note("---\nquestion: \"What did you need?\"\n---\n\nA rest.", name = "What did you nee")))
        assertEquals("Slept badly", JournalPage.title(note("Slept badly. Then the bus was late.")))
        assertEquals("Not much to say", JournalPage.title(note("# ${date(0)}\nNot much to say.")))
    }

    @Test fun theNoteBeingWrittenIsFollowed() {
        val now = 1_000_000_000L
        val yesterday = note("Slept badly and it showed all day.", ago = 1)
        val typing = Note("Ideas.md", "A long list of things I would like to try over the summer with the people I like.", today, savedAt = now - 5_000)
        val old = typing.copy(path = "Old.md", savedAt = now - 60 * 60_000)
        val todays = note("Just started.")
        assertEquals(typing, JournalPage.current(listOf(yesterday, typing, old), today, now))
        assertEquals(yesterday, JournalPage.current(listOf(yesterday, old), today, now))
        assertEquals(todays, JournalPage.current(listOf(yesterday, typing, todays), today, now))
        val second = note("Later the same day.", name = "evening", savedAt = 9)
        assertEquals(second, JournalPage.current(listOf(second, todays), today, now))
        assertNull(JournalPage.current(emptyList(), today, now))
    }

    @Test fun somethingEarlierAboutTheSameThingsIsQuoted() {
        val like = note("The bus was late. I was tired and felt hurt when nobody noticed. Made toast.", ago = 5)
        val unlike = note("Lovely walk, the sun was out and I was happy all afternoon with nothing on.", ago = 3)
        val dark = note("So tired, and I felt hurt. Some days I want to die and I can't say it to anyone.", ago = 4)
        val notes = listOf(dinner, like, unlike, dark)
        val s = state(notes)
        val b = assertNotNull(JournalPage.before(dinner, JournalNotes.readingNow(dinner, s), notes, s))
        assertEquals(like.path, b.path)
        assertTrue(b.quote.startsWith("I was tired and felt hurt when nobody noticed."), b.quote)
        assertTrue(b.also.startsWith("also about feeling "), b.also)
        assertNull(JournalPage.before(dinner, JournalNotes.readingNow(dinner, s), listOf(dinner, unlike), state(listOf(dinner, unlike))))
    }

    @Test fun somethingThatKeepsComingUpIsCounted() {
        val notes = listOf(dinner) + listOf(4L, 11L).map { note("Home late again and so tired I could hardly talk to anyone at all.", ago = it) } + note("So tired, and it was only the first week of the whole thing.", ago = 45)
        val s = state(notes)
        val r = assertNotNull(JournalPage.repeat(dinner, JournalNotes.readingNow(dinner, s), notes, s))
        assertEquals("The third time in a month you've written about feeling tired.", r.text)
        assertEquals(listOf(today - 11, today - 4, today), r.days)
        assertNull(JournalPage.repeat(dinner, JournalNotes.readingNow(dinner, s), notes.take(2), state(notes.take(2))))
    }

    @Test fun aCorrectionHoldsWhenTheNoteChanges() {
        var s = state(listOf(dinner))
        val r = JournalNotes.readingNow(dinner, s)
        assertTrue("angry" in r.tags.emotions)
        val angry = JournalPage.chips(dinner, r, people).first { it.id == "angry" }
        val energy = JournalPage.addable(r).first { it.id == "sensory" }
        s = JournalNotes.correct(s, r) { JournalPage.set(JournalPage.set(it, angry, false), energy, true) }
        val changed = dinner.copy(text = dinner.text + "\nStill cross with myself, and I felt so annoyed.")
        val now = JournalNotes.readingNow(changed, s)
        assertFalse("angry" in now.tags.emotions)
        assertTrue("sensory" in now.tags.themes)
        val saved = JournalNotes.readNotes(listOf(changed), s, today).single()
        assertEquals(now, saved)
        // And the model's reading of it doesn't undo it.
        val model = JournalNotes.withModel(saved, listOf("""{"emotions":["angry","sad"],"themes":["conflict"],"traps":[],"tone":"tense"}"""))
        assertEquals(listOf("sad"), model.tags.emotions)
        assertEquals(setOf("conflict", "sensory"), model.tags.themes.toSet())
    }

    @Test fun aLinkTheAppAddedKeepsUpWithItsNote() {
        val morning = note("Partner made breakfast and I felt calm.")
        val evening = morning.copy(text = morning.text + " Later Partner and I had an argument and I felt hurt.")
        fun links(s: JournalState) = JournalNotes.suggest(listOf(morning), s, today)
        val s = JournalNotes.autoAdd(state(), links(state())).first
        assertEquals(Tone.WARM, s.journalLinks.single().tone)
        val later = JournalNotes.freshen(s, listOf(evening)).journalLinks.single()
        assertEquals(Tone.MIXED, later.tone)
        assertTrue("conflict" in later.themes)
        assertEquals(s.journalLinks.single().id, later.id)
        assertEquals(s, JournalNotes.freshen(s, listOf(morning)))
        // One the person added themselves stays as they left it.
        val own = JournalNotes.addAll(state(), links(state()).map { it.link })
        assertEquals(own, JournalNotes.freshen(own, listOf(evening)))
    }

    @Test fun aNoteCanBeLeftOutAndPutBack() {
        var s = state()
        s = JournalNotes.leaveOut(s, JournalNotes.readingNow(dinner, s))
        val out = JournalNotes.readingNow(dinner, s)
        assertTrue(out.off)
        assertTrue(JournalPage.chips(dinner, out, people).isEmpty())
        assertNull(JournalPage.next(out, s, library))
        assertTrue(JournalNotes.readNotes(listOf(dinner), s, today).isEmpty())
        s = JournalNotes.restoreReading(s, out.id)
        assertEquals(1, JournalNotes.readNotes(listOf(dinner), s, today).size)
    }

    @Test fun aCloserWordTakesThePlaceOfTheOneWritten() {
        val n = note("I snapped at everyone and I was annoyed about nothing much, all through the meeting.")
        val r = JournalNotes.readingNow(n, state())
        val c = assertNotNull(JournalPage.closer(n, r))
        assertEquals("annoyed", c.said)
        assertEquals(4, c.words.size)
        assertTrue(c.words.all { it.pleasant < 0 })
        val drained = c.words.first { it.word == "Drained" }
        var s = JournalNotes.correct(state(), r) { JournalPage.pick(it, c, drained) }
        val picked = JournalNotes.readingNow(n, s)
        assertEquals(listOf("tired"), picked.tags.emotions)
        assertTrue(JournalPage.chips(n, picked, people).any { it.label == "Drained" })
        val again = assertNotNull(JournalPage.closer(n, picked))
        assertEquals("annoyed", again.said)
        assertEquals(drained, again.picked)
        s = JournalNotes.correct(s, picked) { JournalPage.pick(it, again, drained) }
        assertEquals(listOf("angry"), JournalNotes.readingNow(n, s).tags.emotions)
        assertNull(JournalPage.closer(note("A calm, happy day with nothing on and nobody to see."), JournalNotes.readingNow(note("A calm, happy day with nothing on and nobody to see."), s)))
    }

    @Test fun aLineFromAProfileCanBeSaidToFit() {
        val n = note("Had an argument with Partner about the weekend and we both went to bed early.")
        val s = state { it.copy(profile = it.profile.copy(lensEdits = listOf(LensEdit("conf.timing", today - 9, usual = 20)))) }
        val r = JournalNotes.readingNow(n, s)
        val est = Lenses.estimates(s, library, today)
        val known = assertNotNull(JournalPage.known(n, r, est, s))
        assertEquals("conf.timing", known.dim)
        assertTrue("step back first" in known.text)
        assertNull(known.said)
        val yes = JournalNotes.correct(s, r) { JournalPage.fits(it, known, est[known.dim], yes = true) }
        assertEquals(true, JournalPage.known(n, JournalNotes.readingNow(n, yes), est, yes)?.said)
        val clue = Lenses.ownClues(yes, library).single { it.dim == "conf.timing" }
        assertEquals(20, clue.value)
        assertTrue("fitted your journal note on 28 December" in clue.text, clue.text)
        val no = JournalNotes.correct(s, r) { JournalPage.fits(it, known, est[known.dim], yes = false) }
        assertEquals(false, JournalPage.known(n, JournalNotes.readingNow(n, no), est, no)?.said)
        assertEquals(50, Lenses.ownClues(no, library).single { it.dim == "conf.timing" }.value)
    }

    @Test fun oneSkillGoesWithTheNoteAndOnesThatDidntHelpAreLeftOut() {
        val s = state()
        val r = JournalNotes.readingNow(dinner, s)
        assertEquals("thought-check", JournalPage.next(r, s, library)?.item?.id)
        val tried = s.copy(practiceLogs = listOf(PracticeLog("thought-check", today - 3, 1, 1), PracticeLog("wind-down", today - 2, 2, 5)))
        val next = assertNotNull(JournalPage.next(r, tried, library))
        assertEquals("wind-down", next.item.id)
        assertEquals("For feeling tired", next.why)
        assertEquals(5.0, next.helped)
    }

    @Test fun theMonthStartsOnAMonday() {
        val s = state { it.copy(feelings = listOf(FeelingCheck("a", today, 600, 1, 60, -60))) }
        val weeks = JournalPage.month(s, listOf(dinner), today)
        assertTrue(weeks.all { it.size == 7 })
        assertEquals(31, weeks.flatten().count { it != null })
        // 1 December 2026 is a Tuesday.
        assertNull(weeks[0][0])
        assertEquals(1, LocalDate.ofEpochDay(weeks[0][1]!!.day).dayOfMonth)
        val now = weeks.flatten().first { it?.day == today }!!
        assertEquals(Quadrant.WOUND_UP, now.area)
        assertEquals(1, now.notes)
    }
}
