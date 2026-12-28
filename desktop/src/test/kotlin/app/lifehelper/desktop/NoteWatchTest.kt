package app.lifehelper.desktop

import app.lifehelper.core.JournalNotes.Note
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A note saved, made or deleted in a vault is spotted without reading the whole of it again. */
class NoteWatchTest {
    private val vault: File = Files.createTempDirectory("lh-vault").toFile()
    private val since = LocalDate.now().toEpochDay() - 60
    private val watch = NoteWatch(vault)
    private var clock = System.currentTimeMillis() - 100_000

    /** Writes a note as if some time had passed, so the test doesn't have to wait for the clock to move. */
    private fun save(path: String, text: String) = File(vault, path).run {
        val isNew = !exists()
        parentFile.mkdirs()
        writeText(text)
        clock += 2_000
        setLastModified(clock)
        if (isNew) parentFile.setLastModified(clock)
    }

    private fun texts(notes: List<Note>?) = notes?.associate { it.path to it.text }

    @Test fun savesNewNotesAndDeletedOnesAreSeen() {
        save("Daily/a.md", "One")
        save("Daily/b.md", "Two")
        save("Templates/t.md", "No")
        var notes = Notes.readFolder(vault, since)
        assertNull(watch.look(notes, since), "nothing has changed yet")

        save("Daily/a.md", "One, and more")
        notes = assertNotNull(watch.look(notes, since))
        assertEquals(mapOf("Daily/a.md" to "One, and more", "Daily/b.md" to "Two"), texts(notes))
        assertNull(watch.look(notes, since))

        save("Daily/c.md", "Three")
        save("Trips/2026/d.md", "In a new folder")
        vault.setLastModified(clock + 1_000)
        notes = assertNotNull(watch.look(notes, since))
        assertEquals(setOf("Daily/a.md", "Daily/b.md", "Daily/c.md", "Trips/2026/d.md"), notes.map { it.path }.toSet())

        File(vault, "Daily/b.md").delete()
        File(vault, "Daily").setLastModified(clock + 3_000)
        notes = assertNotNull(watch.look(notes, since))
        assertEquals(setOf("Daily/a.md", "Daily/c.md", "Trips/2026/d.md"), notes.map { it.path }.toSet())

        File(vault, "Trips").deleteRecursively()
        notes = assertNotNull(watch.look(notes, since))
        assertEquals(setOf("Daily/a.md", "Daily/c.md"), notes.map { it.path }.toSet())
        assertNull(watch.look(notes, since))
    }

    @Test fun aNoteCaughtHalfwayThroughASaveKeepsItsText() {
        save("a.md", "One")
        val notes = Notes.readFolder(vault, since)
        save("a.md", "")
        assertNull(watch.look(notes, since))
        save("a.md", "One, and more")
        assertEquals(mapOf("a.md" to "One, and more"), texts(watch.look(notes, since)))
    }

    @Test fun aVaultThatCantBeReachedForAMomentLosesNothing() {
        save("a.md", "One")
        val notes = Notes.readFolder(vault, since)
        assertNull(watch.look(notes, since))
        val away = File(vault.path + "-away")
        vault.renameTo(away)
        assertNull(watch.look(notes, since))
        away.renameTo(vault)
        assertNull(watch.look(notes, since))
    }
}
