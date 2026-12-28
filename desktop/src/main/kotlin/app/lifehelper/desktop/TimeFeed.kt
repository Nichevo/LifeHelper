package app.lifehelper.desktop

import app.lifehelper.core.TimeDay
import app.lifehelper.core.TimeSpent
import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The daily files LifeData (the person's location app) writes to its own Dropbox folder, read from
 * where Dropbox keeps that folder on this PC. Only the `feed` folder is read, only its
 * YYYY-MM-DD.json files, and only their minutes by group are kept. Nothing is signed in to and
 * nothing leaves the PC; the minutes reach the phone inside LifeHelper's own encrypted sync.
 */
object TimeFeed {
    data class View(
        val folder: File? = null,
        /** A feed folder found in this PC's Dropbox, offered before one is chosen. */
        val found: File? = null,
        val reading: Boolean = false,
        val readAt: Long = 0,
        /** Files that had minutes, the last time the folder was read. */
        val files: Int = 0,
        /** Files without minutes: LifeData may be sending only visits or trips. */
        val withoutMinutes: Int = 0,
        val problem: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _view = MutableStateFlow(View())
    val view: StateFlow<View> = _view.asStateFlow()
    private var job: Job? = null

    /** Each file's last-modified time when it was read, so a re-read only opens new or changed files. */
    private val seen = HashMap<String, Long>()

    private const val MAX_FILES = 5_000
    private const val MAX_BYTES = 256_000L
    private const val REREAD_MS = 30 * 60_000L
    private const val FOLDER_KEY = "time.folder"

    fun load() {
        val folder = Prefs.get(FOLDER_KEY)?.let(::File)
        _view.update { it.copy(folder = folder, found = if (folder == null) runCatching { find() }.getOrNull() else null) }
    }

    fun choose(folder: File) {
        Prefs.set(FOLDER_KEY, folder.path)
        synchronized(seen) { seen.clear() }
        _view.update { View(folder = folder) }
        read()
    }

    /** Stops reading; with [forgetDays] also takes out the days already saved, here and, by sync, on the phone. */
    fun stop(forgetDays: Boolean) {
        Prefs.set(FOLDER_KEY, null)
        job?.cancel()
        synchronized(seen) { seen.clear() }
        if (forgetDays) Repo.update(TimeSpent::forget)
        _view.update { View(found = runCatching { find() }.getOrNull()) }
    }

    fun readIfStale() {
        val v = _view.value
        if (v.folder != null && !v.reading && System.currentTimeMillis() - v.readAt > REREAD_MS) read()
    }

    fun read() {
        val folder = _view.value.folder ?: return
        job?.cancel()
        job = scope.launch {
            _view.update { it.copy(reading = true, problem = null) }
            try {
                if (!folder.isDirectory) {
                    _view.update { it.copy(reading = false, problem = "That folder isn't there any more. Is Dropbox running? Or choose it again.") }
                    return@launch
                }
                val r = readFolder(folder)
                if (r.days.isNotEmpty()) Repo.update { TimeSpent.merge(it, r.days) }
                _view.update { it.copy(reading = false, readAt = System.currentTimeMillis(), files = r.withMinutes, withoutMinutes = r.withoutMinutes) }
            } catch (e: Exception) {
                Logs.e("Could not read LifeData's files", e)
                _view.update { it.copy(reading = false, problem = "Couldn't read that folder.") }
            }
        }
    }

    class Read(val days: List<TimeDay>, val withMinutes: Int, val withoutMinutes: Int)

    /** The day files in [folder] that are new or changed since they were last read. Never looks in other folders. */
    fun readFolder(folder: File): Read {
        val files = folder.listFiles { f -> f.isFile && TimeSpent.dayOfFile(f.name) != null && f.length() <= MAX_BYTES }
            .orEmpty().sortedByDescending { it.name }.take(MAX_FILES)
        val days = mutableListOf<TimeDay>()
        var with = 0
        var without = 0
        files.forEach { f ->
            val stamp = f.lastModified()
            val parsed = runCatching { TimeSpent.parse(f.readText()) }.getOrNull()
            // A day file whose date doesn't match its name is someone else's file: leave it.
            if (parsed != null && parsed.day == TimeSpent.dayOfFile(f.name)) with++ else without++
            val fresh = synchronized(seen) { seen[f.path] != stamp }
            if (parsed != null && parsed.day == TimeSpent.dayOfFile(f.name) && fresh) days += parsed
            synchronized(seen) { seen[f.path] = stamp }
        }
        return Read(days, with, without)
    }

    /**
     * Looks for LifeData's feed folder in this PC's Dropbox: Dropbox\Apps\<app>\feed holding day
     * files. Dropbox says where its folder is in info.json; otherwise the usual place is tried.
     */
    fun find(home: File = File(System.getProperty("user.home")), env: Map<String, String> = System.getenv()): File? {
        return dropboxRoots(env, home).asSequence()
            .mapNotNull { File(it, "Apps").listFiles()?.toList() }
            .flatten()
            .map { File(it, "feed") }
            .filter { it.isDirectory && it.list().orEmpty().any { n -> TimeSpent.dayOfFile(n) != null } }
            // LifeData's folder first if there is more than one.
            .sortedByDescending { it.parentFile.name.contains("lifedata", ignoreCase = true) }
            .firstOrNull()
    }

    /** This PC's Dropbox folders: where Dropbox's info.json says, then the usual place. */
    fun dropboxRoots(env: Map<String, String>, home: File): List<File> =
        (
            listOfNotNull(env["LOCALAPPDATA"], env["APPDATA"]).map { File(File(it, "Dropbox"), "info.json") }.filter { it.isFile }.flatMap { f ->
                runCatching {
                    Json.parseToJsonElement(f.readText()).jsonObject.values.mapNotNull { acct ->
                        acct.jsonObject["path"]?.jsonPrimitive?.contentOrNull?.let(::File)
                    }
                }.getOrDefault(emptyList())
            } + File(home, "Dropbox")
            ).distinct().filter { it.isDirectory }
}
