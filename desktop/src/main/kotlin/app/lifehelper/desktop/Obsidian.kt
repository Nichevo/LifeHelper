package app.lifehelper.desktop

import app.lifehelper.core.ObsidianLinks
import app.lifehelper.data.Logs
import java.awt.Desktop
import java.io.File
import java.net.URI

/**
 * Asks Obsidian, on this PC, to start or open a note. LifeHelper never writes in the vault
 * itself: Obsidian makes the note, and only after a click.
 */
object Obsidian {
    /** How far above the notes folder to look for the vault it's in. */
    private const val LEVELS_UP = 8

    /** The vault that [folder] is, or is inside. A vault is a folder with Obsidian's own settings folder in it. */
    fun vaultOf(folder: File): File? =
        generateSequence(folder.absoluteFile) { it.parentFile }.take(LEVELS_UP).firstOrNull { File(it, ".obsidian").isDirectory }

    /** The link that starts a note about [question], in the notes folder if that's only part of the vault. */
    fun newNoteLink(vault: File, folder: File, question: String, day: Long): String =
        ObsidianLinks.newNote(vault.name, folder.absoluteFile.relativeTo(vault).invariantSeparatorsPath, question, day)

    /** Hands [link] to Windows, which passes it to Obsidian. False when nothing could take it. */
    fun open(link: String): Boolean = try {
        Desktop.getDesktop().browse(URI(link))
        true
    } catch (e: Exception) {
        Logs.w("Could not open Obsidian", e)
        false
    }
}
