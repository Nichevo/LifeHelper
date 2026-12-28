package app.lifehelper.desktop

import app.lifehelper.ai.Assistant
import app.lifehelper.core.JournalLink
import app.lifehelper.core.JournalNotes
import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The person's journal notes (an Obsidian vault in a folder on this PC), read for links to the
 * people in their life and for what each note is about: topics, feelings and thinking habits,
 * whether or not it mentions anyone. Notes are only read, never changed. Their text stays in
 * memory on this PC: only links and readings are saved, and only the AI on this PC (Ollama) sees
 * the text.
 */
object Notes {
    data class View(
        val folder: File? = null,
        val days: Int = JournalNotes.DEFAULT_DAYS,
        val reading: Boolean = false,
        val notesRead: Int = 0,
        val readAt: Long = 0,
        /** The newest journal note, shown again on Today. Like the rest of the text, only in memory. */
        val latest: JournalNotes.Note? = null,
        /**
         * Ones to ask about: the rules or the model found a theme or a tone. Newest first. When
         * clear links are added for the person, only the unsure ones are here.
         */
        val suggestions: List<JournalNotes.Suggestion> = emptyList(),
        /** Whether clear links are added without asking. */
        val autoAdd: Boolean = true,
        /** Links added for the person since the app opened, so they can be looked at or undone together. */
        val justAdded: Set<String> = emptySet(),
        val names: List<Pair<String, Int>> = emptyList(),
        /** Done and total while the model reads the suggestions. */
        val checking: Pair<Int, Int>? = null,
        /** Whether every note is read for topics and feelings, not only for people. */
        val readAll: Boolean = true,
        /** Readings added or changed since the app opened. */
        val newReadings: Int = 0,
        /** Done and total while the model reads whole notes. */
        val checkingNotes: Pair<Int, Int>? = null,
        /** Goes up each time a note is seen to be saved, made or deleted while the app follows along. */
        val saves: Int = 0,
        val problem: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _view = MutableStateFlow(View())
    val view: StateFlow<View> = _view.asStateFlow()

    @Volatile private var notes: List<JournalNotes.Note> = emptyList()
    /** The model's reading of each suggestion, for as long as the app is open. */
    private val refined = ConcurrentHashMap<String, JournalNotes.Suggestion>()
    /** Note readings the model already tried, by id and fingerprint, so one it can't read isn't tried again and again. */
    private val triedNotes = ConcurrentHashMap.newKeySet<String>()
    private var readJob: Job? = null
    private var modelJob: Job? = null
    private var settleJob: Job? = null

    /** Most notes read at once, and the largest note read, so a huge folder can't stall the app. */
    private const val MAX_NOTES = 5_000
    private const val MAX_BYTES = 512_000L
    /** Most notes shown for one day. A folder copied in one go gives them all the same day. */
    private const val MAX_ON_DAY = 5
    /** Suggestions the model reads per pass, newest first. */
    private const val MODEL_BATCH = 60
    /** Whole notes the model reads per pass, newest first. Each may be a few pieces. */
    private const val NOTE_BATCH = 30

    fun load() {
        val folder = Prefs.get(FOLDER_KEY)?.let(::File)
        val days = Prefs.get(DAYS_KEY)?.toIntOrNull() ?: JournalNotes.DEFAULT_DAYS
        _view.update { it.copy(folder = folder, days = days, autoAdd = Prefs.get(AUTO_KEY) != "off", readAll = Prefs.get(READ_ALL_KEY) != "off") }
    }

    /** Turns reading whole notes on or off. Off keeps what was read; [forget] also takes it out. */
    fun setReadAll(on: Boolean, forget: Boolean = false) {
        Prefs.set(READ_ALL_KEY, if (on) "on" else "off")
        _view.update { it.copy(readAll = on) }
        if (forget) Repo.update { it.copy(noteReadings = emptyList()) }
        refresh()
    }

    fun takeOutReading(id: String) = Repo.update { JournalNotes.takeOutReading(it, id) }

    fun restoreReadings() {
        Repo.update { JournalNotes.restoreReadings(it) }
        refresh()
    }

    fun setAutoAdd(on: Boolean) {
        Prefs.set(AUTO_KEY, if (on) "on" else "off")
        _view.update { it.copy(autoAdd = on) }
        refresh()
    }

    /** Takes out the links added for the person since the app opened. */
    fun undoJustAdded() {
        val ids = _view.value.justAdded
        // Taken-out links are kept as skipped, so the next read doesn't add them again.
        Repo.update { JournalNotes.takeOutAuto(it, ids) }
        _view.update { it.copy(justAdded = emptySet()) }
        refresh()
    }

    /** Forgets the "just added" list once the person has seen it. */
    fun dismissJustAdded() = _view.update { it.copy(justAdded = emptySet()) }

    fun choose(folder: File) {
        Prefs.set(FOLDER_KEY, folder.path)
        refined.clear()
        _view.update { View(folder = folder, days = it.days, autoAdd = it.autoAdd, readAll = it.readAll) }
        read()
    }

    fun setDays(days: Int) {
        Prefs.set(DAYS_KEY, days.toString())
        _view.update { it.copy(days = days) }
        read()
    }

    fun forget() {
        Prefs.set(FOLDER_KEY, null)
        readJob?.cancel()
        modelJob?.cancel()
        settleJob?.cancel()
        notes = emptyList()
        refined.clear()
        _view.update { View(days = it.days, autoAdd = it.autoAdd, readAll = it.readAll) }
    }

    fun ignoreName(name: String) {
        Prefs.set(IGNORE_KEY, (ignored() + name.lowercase()).joinToString("\n"))
        refresh()
    }


    private fun ignored(): Set<String> = Prefs.get(IGNORE_KEY)?.split('\n')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    /** A day's notes from the ones already read, without any the person took out. */
    fun on(day: Long): List<JournalNotes.Note> {
        val out = Repo.state.value.noteReadings.filter { it.off }.map { it.id }.toSet()
        return notes.filter { JournalNotes.dayOf(it) == day && JournalNotes.readingId(it.path) !in out && JournalNotes.peek(it).isNotEmpty() }.sortedBy { it.path }.take(MAX_ON_DAY)
    }

    /** Every note already read, with its text. */
    fun all(): List<JournalNotes.Note> = notes

    /** What the notes already read say about whoever each link is about, by link id. */
    fun excerpts(links: List<JournalLink>): Map<String, Pair<JournalNotes.Note, String>> = JournalNotes.excerpts(notes, links, Repo.state.value.profile.people)

    /** Reads the folder if it hasn't been read for a while. */
    fun readIfStale() {
        val v = _view.value
        if (v.folder != null && !v.reading && System.currentTimeMillis() - v.readAt > REREAD_MS) read()
    }

    /**
     * Keeps up with the notes while something on screen shows them, until cancelled: one saved in
     * Obsidian is read again within a couple of seconds. What it's about isn't worked out and
     * saved until it's been left alone for a while, so a half-written note adds no links and
     * keeps the model off the graphics card.
     */
    suspend fun follow() {
        val folder = _view.value.folder ?: return
        val watch = NoteWatch(folder)
        while (true) {
            readIfStale()
            delay(FOLLOW_MS)
            if (_view.value.reading || _view.value.readAt == 0L) continue
            val had = notes
            val now = withContext(Dispatchers.IO) { runCatching { watch.look(had, Repo.today() - _view.value.days) }.getOrNull() } ?: continue
            // A whole read that finished in the meantime is newer than this.
            if (notes !== had) continue
            notes = now
            _view.update { it.copy(latest = JournalNotes.latest(now, Repo.today()), notesRead = now.size, saves = it.saves + 1) }
            settle()
        }
    }

    /** Works out what the notes are about once the newest has been left alone for a while. */
    private fun settle() {
        settleJob?.cancel()
        settleJob = scope.launch { delay(SETTLE_MS + 1_000); refresh() }
    }

    /** Reads the folder again, then works out the suggestions. */
    fun read() {
        val folder = _view.value.folder ?: return
        readJob?.cancel()
        readJob = scope.launch {
            _view.update { it.copy(reading = true, problem = null) }
            try {
                if (!folder.isDirectory) {
                    _view.update { it.copy(reading = false, problem = "That folder isn't there any more. Choose it again.") }
                    return@launch
                }
                notes = readFolder(folder, Repo.today() - _view.value.days)
                _view.update { it.copy(latest = JournalNotes.latest(notes, Repo.today())) }
                refresh().join()
                _view.update { it.copy(reading = false, notesRead = notes.size, readAt = System.currentTimeMillis()) }
            } catch (e: Exception) {
                Logs.e("Could not read notes", e)
                _view.update { it.copy(reading = false, problem = "Couldn't read that folder.") }
            }
        }
    }

    /** One at a time, in order, off the window's thread: a big vault takes a moment to go through. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val work = Dispatchers.IO.limitedParallelism(1)

    /** Works the suggestions out again from the notes already read, after something was added or skipped. */
    fun refresh(): Job = scope.launch(work) {
        val now = System.currentTimeMillis()
        val (writing, notes) = notes.partition { it.savedAt in now - SETTLE_MS..now }
        // One still being written waits its turn, whatever asked for this.
        if (writing.isNotEmpty()) settle()
        // A daily note grows through the day, and what it says about someone can change.
        if (_view.value.autoAdd && JournalNotes.freshen(Repo.state.value, notes) != Repo.state.value) Repo.update { JournalNotes.freshen(it, notes) }
        var state = Repo.state.value
        val days = _view.value.days
        var all = JournalNotes.suggest(notes, state, Repo.today(), days).map { refined[it.link.id]?.takeIf { r -> r.excerpt == it.excerpt } ?: it }
        if (_view.value.autoAdd) {
            // Clear links go straight in, marked as added by the app; only the unsure ones are asked about.
            val clear = JournalNotes.clear(all)
            if (clear.isNotEmpty()) {
                Repo.update { JournalNotes.autoAdd(it, clear).first }
                state = Repo.state.value
                val ids = clear.map { it.link.id }.toSet()
                all = all.filterNot { it.link.id in ids }
                _view.update { it.copy(justAdded = it.justAdded + ids) }
            }
        }
        _view.update {
            it.copy(
                suggestions = all.filterNot { s -> s.empty },
                names = JournalNotes.newNames(notes, state, Repo.today(), days, ignored()).take(12),
            )
        }
        if (_view.value.readAll) {
            // Every note, about anyone or no one: what the person is dealing with counts too.
            val fresh = JournalNotes.readNotes(notes, state, Repo.today(), days)
            if (fresh.isNotEmpty()) {
                Repo.update { JournalNotes.saveReadings(it, fresh) }
                state = Repo.state.value
                _view.update { it.copy(newReadings = it.newReadings + fresh.size) }
            }
        }
        if (!Assistant.modelOn() || modelJob?.isActive == true) return@launch
        val toCheck = all.filter { !refined.containsKey(it.link.id) }.take(MODEL_BATCH)
        if (toCheck.isNotEmpty()) { checkWithModel(toCheck); return@launch }
        if (_view.value.readAll) {
            val byId = notes.associateBy { JournalNotes.readingId(it.path) }
            val notesToCheck = state.noteReadings
                .filter { !it.off && !it.tags.byModel && it.id in byId && "${it.id}:${it.stamp}" !in triedNotes }
                .sortedByDescending { it.day }
                .mapNotNull { r -> byId[r.id]?.let { n -> r to JournalNotes.body(n.text) }?.takeIf { (_, b) -> JournalNotes.stampOf(b) == r.stamp } }
                .take(NOTE_BATCH)
            if (notesToCheck.isNotEmpty()) checkNotesWithModel(notesToCheck)
        }
    }

    /** Lets the AI on this PC read whole notes, a few paragraphs at a time, for topics, feelings and habits. */
    private fun checkNotesWithModel(list: List<Pair<app.lifehelper.core.NoteReading, String>>) {
        modelJob = scope.launch {
            try {
                list.forEachIndexed { i, (r, body) ->
                    if (!isActive || !Assistant.modelOn()) return@launch
                    _view.update { it.copy(checkingNotes = i to list.size) }
                    val raws = JournalNotes.pieces(body).map { piece ->
                        Assistant.generate(JournalNotes.notePrompt(piece), maxTokens = 160, temperature = 0.1f)
                    }
                    if (!Assistant.modelOn()) return@launch
                    triedNotes += "${r.id}:${r.stamp}"
                    val read = JournalNotes.withModel(r, raws)
                    // Only if the note wasn't taken out or changed while the model was reading it.
                    if (read != r) Repo.update { st ->
                        if (st.noteReadings.any { it.id == r.id && it.stamp == r.stamp && !it.off }) JournalNotes.saveReadings(st, listOf(read)) else st
                    }
                }
            } finally {
                _view.update { it.copy(checkingNotes = null) }
            }
            refresh()
        }
    }

    /** Lets the AI on this PC read each suggestion's excerpt for themes and tone. */
    private fun checkWithModel(list: List<JournalNotes.Suggestion>) {
        modelJob = scope.launch {
            try {
                list.forEachIndexed { i, s ->
                    if (!isActive || !Assistant.modelOn()) return@launch
                    _view.update { it.copy(checking = i to list.size) }
                    val raw = Assistant.generate(JournalNotes.modelPrompt(s), maxTokens = 160, temperature = 0.1f)
                    // Paused (by Forge, say) or turned off mid-call: leave it to be read later.
                    if (!Assistant.modelOn()) return@launch
                    // Without an answer, keep the rules' reading rather than asking again.
                    refined[s.link.id] = if (raw == null) s else JournalNotes.withModel(s, raw)
                }
            } finally {
                _view.update { it.copy(checking = null) }
            }
            refresh()
        }
    }

    /** Markdown notes in [root] changed (or dated) after [sinceDay]. Skips hidden folders, templates and the trash. */
    fun readFolder(root: File, sinceDay: Long): List<JournalNotes.Note> =
        root.walkTopDown()
            .onEnter { d -> d == root || holdsNotes(d) }
            .filter { it.isFile && isNote(it) }
            .mapNotNull { f -> readNote(root, f, sinceDay) }
            .take(MAX_NOTES)
            .toList()

    /** Hidden folders (Obsidian's settings and trash) and templates aren't journal. */
    internal fun holdsNotes(folder: File) = !(folder.name.startsWith(".") || folder.name.equals("templates", ignoreCase = true) || folder.name.equals("_templates", ignoreCase = true))

    internal fun isNote(f: File) = f.extension.equals("md", ignoreCase = true) && f.length() <= MAX_BYTES

    /** One note, or null when it's from before [sinceDay] or can't be read. */
    internal fun readNote(root: File, f: File, sinceDay: Long): JournalNotes.Note? {
        val saved = f.lastModified()
        val modified = Instant.ofEpochMilli(saved).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val path = f.relativeTo(root).invariantSeparatorsPath
        val named = JournalNotes.dayOf(JournalNotes.Note(path, "", modified))
        if (named < sinceDay && modified < sinceDay) return null
        return runCatching { JournalNotes.Note(path, f.readText(), modified, saved) }.getOrNull()
    }

    private const val REREAD_MS = 10 * 60_000L
    /** How often to look for saved notes while following along. Obsidian saves about two seconds after the last key. */
    private const val FOLLOW_MS = 1_500L
    /** How long a note is left alone before what it's about is saved. */
    private const val SETTLE_MS = 45_000L
    private const val FOLDER_KEY = "notes.folder"
    private const val DAYS_KEY = "notes.days"
    private const val IGNORE_KEY = "notes.ignoredNames"
    private const val AUTO_KEY = "notes.autoAdd"
    private const val READ_ALL_KEY = "notes.readAll"
}
