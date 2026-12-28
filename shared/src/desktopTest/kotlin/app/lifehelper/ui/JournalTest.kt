package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.JournalNotes
import app.lifehelper.core.JournalNotes.Note
import app.lifehelper.core.JournalState
import app.lifehelper.core.LensEdit
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.Profile
import app.lifehelper.data.Repo
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The PC's Journal screen, with made-up notes: drawn at several window sizes, and used with a mouse. Pictures go to build/screens. */
class JournalTest {
    private var notes = listOf<Note>()
    private val opened = mutableListOf<String>()
    private var chosen = true
    private val pc = object : TestPc() {
        @Composable override fun journal(): JournalShelf? = if (chosen) JournalShelf(notes, reading = false) { opened += it.path } else null
    }

    private fun note(ago: Long, name: String, text: String) = LocalDate.ofEpochDay(Repo.today() - ago).let {
        Note("Journal/$it $name.md", text, it.toEpochDay(), System.currentTimeMillis() - ago * 86_400_000L - 8_000)
    }

    private fun sample() = listOf(
        note(0, "Went quiet at dinner", "Partner asked how the day went and I gave the short version. I was drained and could feel myself shutting down before I'd even decided to.\n\nIt wasn't about dinner. I'd had meetings back to back since eight and I had nothing left. But I didn't say that, so they must think I was annoyed with them.\n\nWhat I'd want is to be asked once, gently, and then left alone for twenty minutes."),
        note(2, "I said I was fine and then went quiet", "I said I was fine and then went quiet for an hour. I think I wanted to be asked twice. So tired after work, and irritated at every noise in the house."),
        note(3, "Long walk, phone at home", "Long walk with Friend A, phone at home. Calm for the first time all week, and we laughed a lot."),
        note(4, "Worked out what I was cross about", "Had an argument with Partner about the weekend.\n\n- I was tired before it started\n- [ ] Say sorry for the tone\n\n> You always do this.\n\nBy the end I felt hurt, and I think they did too."),
        note(6, "That song sent me back ten years", "That song sent me back ten years. Happy and a bit sad at the same time."),
        note(9, "", "Tired, but the good kind. Dug the whole garden over and slept like a stone."),
        note(13, "Meeting that wouldn't end", "The meeting that wouldn't end, then emails until six. Exhausted, and home late again with nothing left for anyone."),
        note(20, "Parent rang", "Parent rang. We talked for an hour, and I was glad I picked up."),
        note(41, "Too many people", "Too much noise and too many people. Overwhelmed by nine and home by ten."),
    )

    private fun state(): JournalState {
        val today = Repo.today()
        val spots = listOf(-40 to 50, 50 to -50, -50 to -40, -30 to 60, 60 to 50, 40 to -60, -50 to 40)
        val s = JournalState(
            feelings = (0L..50L).filter { it % 7 != 5L }.map { ago -> spots[(ago % 7).toInt()].let { (e, p) -> FeelingCheck("f$ago", today - ago, 1100, ago, e, p) } },
            profile = Profile(people = listOf(Person("1", "Partner", PersonRole.PARTNER), Person("2", "Friend A", PersonRole.FRIEND), Person("3", "Parent", PersonRole.FAMILY)), lensEdits = listOf(LensEdit("comm.reading", today - 20, usual = 24), LensEdit("type.ie", today - 20, usual = 22))),
        )
        return JournalNotes.saveReadings(s, JournalNotes.readNotes(notes, s, today))
    }

    @BeforeTest fun data() = startWith { notes = sample(); chosen = true; opened.clear(); state() }

    @AfterTest fun clear() {
        Repo.update { JournalState() }
        resetPlaces()
    }

    private fun journal(name: String, width: Int, height: Int, use: (ImageComposeScene) -> Unit = {}) = drawApp(name, Tab.JOURNAL, width, height, pc, use)

    @Test fun drawsAtEachWindowSize() {
        journal("journal-1920", 1920, 1040)
        journal("journal-1440", 1440, 810)
        journal("journal-1110", 1110, 720)
        journal("journal-2560", 2560, 1380)
    }

    @Test fun drawsBesideObsidian() {
        journal("journal-beside", 960, 1040)
        journal("journal-beside-small", 680, 800)
    }

    @Test fun anotherNoteCanBeRead() {
        Navigation.journalNote.value = notes[3].path
        journal("journal-older", 1920, 1040)
        Navigation.journalNote.value = notes[5].path
        journal("journal-untitled", 1440, 810)
    }

    @Test fun beforeAnyNotes() {
        chosen = false
        journal("journal-no-folder", 1440, 810)
        chosen = true
        notes = emptyList()
        journal("journal-no-notes", 1440, 810)
    }

    @Test fun aNoteThatSoundsLikeACrisisShowsWhoToCall() {
        notes = listOf(note(0, "Tonight", "I can't see the point and some nights I want to die. I haven't told anyone how tired I am.")) + notes
        journal("journal-support", 1440, 810)
    }

    @Test fun aNoteCanBeLeftOut() {
        val id = JournalNotes.readingId(notes[0].path)
        // "Leave this note out", at the right end of the bar under the note.
        journal("journal-left-out", 1920, 1040) { it.click(1400f, 989f) }
        assertTrue(Repo.state.value.noteReadings.first { it.id == id }.off, "the note wasn't left out")
    }

    @Test fun whatItWasReadAsCanBeFixed() {
        val id = JournalNotes.readingId(notes[0].path)
        fun read() = Repo.state.value.noteReadings.first { it.id == id }
        assertTrue("angry" in read().tags.emotions)
        // "Fix this" opens every other reading above it, and then the cross on "Angry" takes it off.
        journal("journal-fixing", 1920, 1040) { it.click(1303f, 989f) }
        journal("journal-fixed", 1920, 1040) { scene ->
            scene.click(1303f, 989f)
            scene.click(640f, 808f)
        }
        assertTrue("angry" !in read().tags.emotions, "still ${read().tags.emotions}")
    }

    @Test fun aLineFromAProfileCanBeSaidToFit() {
        journal("journal-fits", 1920, 1040) { it.click(1573f, 338f) }
        assertEquals(setOf("comm.reading"), Repo.state.value.noteReadings.first { it.id == JournalNotes.readingId(notes[0].path) }.fits.keys)
    }

    @Test fun aNoteIsOpenedInObsidianAndNeverChanged() {
        journal("journal-opened", 1920, 1040) { it.click(1290f, 60f) }
        assertEquals(listOf(notes[0].path), opened)
        assertEquals(sample().map { it.text }, notes.map { it.text })
    }
}
