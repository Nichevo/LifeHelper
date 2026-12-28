package app.lifehelper.desktop

import app.lifehelper.core.Health
import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The swap with HealthDashboard, through one folder in this PC's Dropbox (by default a
 * `lifehelper` folder inside HealthDashboard's own folder under Dropbox\Apps). LifeHelper reads
 * [Health.STRESS_FILE] from it, and, only while the person has turned sharing on, writes
 * [Health.MOOD_FILE] there with each day's average mood. No other file in the folder is read or
 * written, and nothing is signed in to: Dropbox carries the folder.
 */
object HealthExchange {
    data class View(
        val folder: File? = null,
        /** A folder found in this PC's Dropbox, offered before one is chosen. */
        val found: File? = null,
        /** Write the mood file. Off until the person turns it on. */
        val shareMood: Boolean = false,
        val busy: Boolean = false,
        val readAt: Long = 0,
        /** Days in HealthDashboard's file the last time it was read; null when there is no file yet. */
        val stressDays: Int? = null,
        val wroteAt: Long = 0,
        val moodDays: Int = 0,
        val problem: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _view = MutableStateFlow(View())
    val view: StateFlow<View> = _view.asStateFlow()

    /** What the mood file last held, so it is only written again when a day changes. */
    @Volatile private var lastWritten: List<Health.MoodDay>? = null
    @Volatile private var stressStamp: Long = -1

    private const val MAX_BYTES = 4_000_000L
    private const val REREAD_MS = 30 * 60_000L
    private const val FOLDER_KEY = "health.folder"
    private const val SHARE_KEY = "health.shareMood"

    fun load() {
        val folder = Prefs.get(FOLDER_KEY)?.let(::File)
        _view.update {
            it.copy(
                folder = folder,
                shareMood = folder != null && Prefs.get(SHARE_KEY) == "on",
                found = if (folder == null) runCatching { find() }.getOrNull() else null,
            )
        }
    }

    fun choose(folder: File) {
        Prefs.set(FOLDER_KEY, folder.path)
        stressStamp = -1
        lastWritten = null
        _view.update { View(folder = folder, shareMood = Prefs.get(SHARE_KEY) == "on") }
        run(force = true)
    }

    /** Turns sharing on or off. Off also takes the mood file out of the folder, so HealthDashboard stops seeing it. */
    fun share(on: Boolean) {
        Prefs.set(SHARE_KEY, if (on) "on" else null)
        lastWritten = null
        _view.update { it.copy(shareMood = on, moodDays = 0, wroteAt = 0) }
        scope.launch {
            lock.withLock {
                val folder = _view.value.folder ?: return@withLock
                if (on) writeMood(folder) else runCatching { File(folder, Health.MOOD_FILE).delete() }
            }
        }
    }

    /** Stops the swap: no more reading, the mood file taken out; with [forgetDays] the stress days go too, here and, by sync, on the phone. */
    fun stop(forgetDays: Boolean) {
        val folder = _view.value.folder
        Prefs.set(FOLDER_KEY, null)
        Prefs.set(SHARE_KEY, null)
        lastWritten = null
        stressStamp = -1
        scope.launch {
            lock.withLock { folder?.let { runCatching { File(it, Health.MOOD_FILE).delete() } } }
        }
        if (forgetDays) Repo.update(Health::forget)
        _view.update { View(found = runCatching { find() }.getOrNull()) }
    }

    /** Called every minute: writes the mood file when a day's mood changed, and reads the stress file every half hour. */
    fun tick() {
        val v = _view.value
        if (v.folder == null || v.busy) return
        val stale = System.currentTimeMillis() - v.readAt > REREAD_MS
        if (stale || v.shareMood) run(force = false, read = stale)
    }

    fun readNow() = run(force = true)

    private fun run(force: Boolean, read: Boolean = true) {
        scope.launch {
            lock.withLock {
                val folder = _view.value.folder ?: return@withLock
                if (read) _view.update { it.copy(busy = true, problem = null) }
                try {
                    if (!folder.isDirectory && !folder.mkdirs()) {
                        _view.update { it.copy(busy = false, problem = "That folder isn't there any more. Is Dropbox running? Or choose it again.") }
                        return@withLock
                    }
                    if (read) readStress(folder, force)
                    if (_view.value.shareMood) writeMood(folder)
                    if (read) _view.update { it.copy(busy = false, readAt = System.currentTimeMillis()) }
                } catch (e: Exception) {
                    Logs.e("Could not swap with HealthDashboard", e)
                    _view.update { it.copy(busy = false, problem = "Couldn't use that folder.") }
                }
            }
        }
    }

    /** Reads HealthDashboard's file if it is new or changed. Returns the days in it, or null if there isn't one. */
    fun readStress(folder: File, force: Boolean = false): Int? {
        val f = File(folder, Health.STRESS_FILE)
        if (!f.isFile) {
            _view.update { it.copy(stressDays = null) }
            return null
        }
        if (f.length() > MAX_BYTES) {
            _view.update { it.copy(problem = "HealthDashboard's file is too big to read.") }
            return null
        }
        val stamp = f.lastModified()
        if (!force && stamp == stressStamp) return _view.value.stressDays
        val days = Health.parseStress(f.readText())
        if (days == null) {
            _view.update { it.copy(stressDays = 0, problem = "HealthDashboard's file couldn't be read.") }
            return 0
        }
        stressStamp = stamp
        if (days.isNotEmpty()) Repo.update { Health.merge(it, days) }
        _view.update { it.copy(stressDays = days.size) }
        return days.size
    }

    /** Writes the mood file if a day changed since it was last written. Written to a side file first, so a reader never sees half of it. */
    fun writeMood(folder: File) {
        val days = Health.moodDays(Repo.state.value, Repo.today())
        if (days == lastWritten && File(folder, Health.MOOD_FILE).isFile) return
        folder.mkdirs()
        val tmp = File(folder, ".${Health.MOOD_FILE}.part")
        tmp.writeText(Health.moodFile(days, Instant.now()))
        Files.move(tmp.toPath(), File(folder, Health.MOOD_FILE).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        lastWritten = days
        _view.update { it.copy(wroteAt = System.currentTimeMillis(), moodDays = days.size) }
    }

    /**
     * Looks for the swap folder in this PC's Dropbox: a folder already holding HealthDashboard's
     * file, else a `lifehelper` folder inside the first app folder whose name has "health" in it.
     */
    fun find(home: File = File(System.getProperty("user.home")), env: Map<String, String> = System.getenv()): File? {
        val apps = TimeFeed.dropboxRoots(env, home).mapNotNull { File(it, "Apps").listFiles()?.filter(File::isDirectory) }.flatten()
        val healthApps = apps.filter { it.name.contains("health", ignoreCase = true) }
        return healthApps.flatMap { listOf(File(it, "lifehelper"), it) }.firstOrNull { File(it, Health.STRESS_FILE).isFile }
            ?: healthApps.firstOrNull()?.let { File(it, "lifehelper") }
    }
}
