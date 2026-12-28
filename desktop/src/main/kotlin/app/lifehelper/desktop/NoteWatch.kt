package app.lifehelper.desktop

import app.lifehelper.core.JournalNotes.Note
import java.io.File

/**
 * Spots notes under [root] being saved, made, moved or deleted, without reading the whole folder
 * each time. It asks when the newest notes and each folder last changed: a folder's own time
 * changes when something is added to it or taken out. Asking is light, and unlike Windows'
 * folder-watching it keeps nothing open, so Obsidian can still rename and delete folders.
 */
internal class NoteWatch(private val root: File) {
    private val folders = HashMap<File, Long>()

    /** [notes] with whatever has changed since they were read, or null when nothing has. */
    fun look(notes: List<Note>, sinceDay: Long): List<Note>? {
        val known = notes.associateByTo(LinkedHashMap()) { it.path }
        var changed = false

        fun take(f: File) {
            val path = f.relativeTo(root).invariantSeparatorsPath
            val old = known[path]
            if (old != null && old.savedAt == f.lastModified()) return
            val now = Notes.readNote(root, f, sinceDay) ?: return
            // Caught halfway through a save. It's looked at again next time.
            if (now.text.isEmpty() && !old?.text.isNullOrEmpty()) return
            known[path] = now
            if (old == null || old.text != now.text || old.savedAt != now.savedAt) changed = true
        }

        fun list(folder: File) {
            val at = folder.lastModified()
            if (folders[folder] == at) return
            val inside = folder.listFiles() ?: return
            folders[folder] = at
            val here = inside.filter { it.isFile && Notes.isNote(it) }
            here.forEach(::take)
            val paths = here.map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
            val prefix = folder.relativeTo(root).invariantSeparatorsPath.let { if (it.isEmpty()) "" else "$it/" }
            if (known.keys.removeAll { it.startsWith(prefix) && '/' !in it.removePrefix(prefix) && it !in paths }) changed = true
            inside.filter { it.isDirectory && Notes.holdsNotes(it) && it !in folders }.forEach(::list)
        }

        // A folder that can't be reached for a moment, such as on a drive that's asleep, loses no notes.
        if (!root.isDirectory) return null
        if (folders.isEmpty()) list(root)
        folders.keys.toList().forEach { f ->
            if (f.isDirectory) list(f)
            else {
                folders.remove(f)
                val prefix = f.relativeTo(root).invariantSeparatorsPath + "/"
                if (known.keys.removeAll { it.startsWith(prefix) }) changed = true
            }
        }
        known.values.sortedByDescending { it.savedAt }.take(NEWEST).forEach { n -> File(root, n.path).takeIf { it.isFile }?.let(::take) }
        return if (changed) known.values.toList() else null
    }

    private companion object {
        /** Most notes whose saved time is asked for each time. Older ones are seen when the whole folder is read again. */
        const val NEWEST = 60
    }
}
