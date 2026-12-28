package app.lifehelper.core

import java.net.URLEncoder
import java.time.LocalDate

/**
 * Links that ask Obsidian to open a note or start a new one (see obsidian.md/help/uri). The app
 * itself never writes in the vault: Obsidian makes the note, and only when asked.
 */
object ObsidianLinks {
    private fun enc(text: String): String = URLEncoder.encode(text, Charsets.UTF_8).replace("+", "%20")

    /** Opens the note at [path], its full path on this PC. */
    fun open(path: String): String = "obsidian://open?path=${enc(path)}"

    private const val NAME_MAX = 70

    /** A file name for a note about [question]: the date, then the start of the question without characters a file name can't have. */
    fun noteName(question: String, day: Long): String {
        val clean = question.replace(Regex("[\\\\/:*?\"<>|#^\\[\\]%]"), " ").replace(Regex("\\s+"), " ").trim()
        val short = if (clean.length <= NAME_MAX) clean else clean.take(NAME_MAX).substringBeforeLast(' ')
        return "${LocalDate.ofEpochDay(day)} ${short.trimEnd('.', ',', ' ', '-')}".trim()
    }

    /**
     * Starts a new note about [question]. The question goes in the note's properties, not its
     * text, so it is never read as the person's own words. In [folder] (from the vault's top
     * folder) when there is one, else wherever Obsidian puts new notes.
     */
    fun newNote(vault: String, folder: String?, question: String, day: Long): String {
        val name = noteName(question, day)
        val quoted = question.replace(Regex("\\s+"), " ").replace("\\", "\\\\").replace("\"", "\\\"")
        val where = if (folder.isNullOrBlank()) "name=${enc(name)}" else "file=${enc(folder.trim('/') + "/" + name)}"
        return "obsidian://new?vault=${enc(vault)}&$where&content=${enc("---\nquestion: \"$quoted\"\n---\n\n")}"
    }
}
