package app.lifehelper.desktop

import app.lifehelper.data.Logs
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Lets another program on this PC, such as Forge, tell LifeHelper to keep off the graphics card.
 * Same files as other apps that share the GPU: the other program writes `gpu-pause.json` in
 * LifeHelper's folder under %LOCALAPPDATA% to pause, and deletes it (or lets its `until` pass) to
 * resume. LifeHelper writes `gpu-state.json` beside it, saying whether it is using a model and
 * whether it is paused. While paused, nothing is sent to Ollama and the app uses its rules.
 * No entry text is in either file.
 */
class GpuPause(val dir: File = defaultDir(), private val clock: () -> Long = System::currentTimeMillis) {
    /** A pause another program asked for. */
    data class Pause(
        val by: String,
        val reason: String?,
        val until: Long?,
        /** Stop a call that is running now, rather than let it finish. */
        val now: Boolean,
        /** Ask Ollama to unload the models LifeHelper used. */
        val unload: Boolean,
        val since: Long,
    )

    /** What the app is doing with models, for the state file. [calls] is how many are going now, as Forge reads it. */
    data class Use(val busy: Boolean = false, val busySince: Long? = null, val model: String? = null, val models: List<String> = emptyList(), val calls: Int = 0)

    private val pauseFile get() = File(dir, "gpu-pause.json")
    private val stateFile get() = File(dir, "gpu-state.json")

    private val _pause = MutableStateFlow<Pause?>(null)
    /** The pause being obeyed now, or null. */
    val pause: StateFlow<Pause?> = _pause.asStateFlow()

    private val _obey = MutableStateFlow(Prefs.get(OBEY_KEY) != "off")
    /** Whether pauses from other programs are obeyed. */
    val obey: StateFlow<Boolean> = _obey.asStateFlow()

    /** True when a pause file is there but [obey] is off. */
    @Volatile var ignoring = false
        private set
    @Volatile private var expired = false
    @Volatile private var use = Use()
    @Volatile private var lastWrite = 0L

    /** Called when a pause starts, with it, so running work can stop and models can be unloaded. */
    @Volatile var onPause: (Pause) -> Unit = {}
    /** Called when a pause ends. */
    @Volatile var onResume: () -> Unit = {}

    val paused: Boolean get() = _pause.value != null

    fun setObey(on: Boolean) {
        Prefs.set(OBEY_KEY, if (on) "on" else "off")
        _obey.value = on
        check()
    }

    /** Reads the pause file again. Returns the pause being obeyed now. */
    @Synchronized fun check(): Pause? {
        val now = clock()
        val text = runCatching { if (pauseFile.isFile) pauseFile.readText() else null }.getOrNull()
        val asked = text?.let { parse(it, now, _pause.value?.since ?: now) }
        val flags = (text != null && asked == null) to (asked != null && !_obey.value)
        val flagsChanged = flags != (expired to ignoring)
        expired = flags.first
        ignoring = flags.second
        val next = asked?.takeIf { _obey.value }
        val before = _pause.value
        // The same pause, renewed or reworded, keeps the time it started.
        _pause.value = next?.let { if (before != null) it.copy(since = before.since) else it }
        if (before == null && next != null) {
            Logs.i("Paused by ${next.by}" + (next.reason?.let { ": $it" } ?: ""))
            runCatching { onPause(next) }.onFailure { Logs.w("Pause handling failed", it) }
        } else if (before != null && next == null) {
            Logs.i("Pause ended")
            runCatching { onResume() }.onFailure { Logs.w("Resume handling failed", it) }
        }
        if (flagsChanged || before?.copy(since = 0) != _pause.value?.copy(since = 0) || now - lastWrite >= STATE_EVERY_MS) writeState()
        return _pause.value
    }

    /** Tells the state file what the app is doing with models. */
    fun report(use: Use) {
        this.use = use
        writeState()
    }

    /** Written to a temp file and renamed, so a reader never sees half a file. */
    @Synchronized fun writeState() {
        val now = clock()
        val p = _pause.value
        val u = use
        val obj = buildJsonObject {
            put("v", 1)
            put("app", "lifehelper")
            put("pid", ProcessHandle.current().pid())
            put("busy", u.busy)
            put("busySince", u.busySince?.let { JsonPrimitive(iso(it)) } ?: JsonNull)
            put("provider", if (u.model != null) JsonPrimitive("ollama") else JsonNull)
            put("model", u.model?.let(::JsonPrimitive) ?: JsonNull)
            put("models", JsonArray(u.models.map(::JsonPrimitive)))
            put("calls", u.calls)
            put("paused", p != null)
            put("pausedBy", p?.by?.let(::JsonPrimitive) ?: JsonNull)
            put("pausedSince", p?.since?.let { JsonPrimitive(iso(it)) } ?: JsonNull)
            put("pausedUntil", p?.until?.let { JsonPrimitive(iso(it)) } ?: JsonNull)
            put("pauseFileExpired", expired)
            put("pauseIgnored", ignoring)
            put("ts", iso(now))
        }
        try {
            dir.mkdirs()
            val tmp = File(dir, "gpu-state.json.tmp")
            tmp.writeText(obj.toString())
            Files.move(tmp.toPath(), stateFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            lastWrite = now
        } catch (e: Exception) {
            Logs.w("Could not write gpu-state.json", e)
        }
    }

    private var job: Job? = null

    /** Checks the pause file every 2 seconds while the app runs. */
    fun start(scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                check()
                delay(CHECK_MS)
            }
        }
    }

    companion object {
        const val CHECK_MS = 2_000L
        const val STATE_EVERY_MS = 60_000L
        private const val OBEY_KEY = "gpu.obeyPause"
        private val json = Json { isLenient = true }

        /**
         * %LOCALAPPDATA%\LifeHelper, where Forge looks for apps that share the GPU.
         * LIFEHELPER_GPU_DIR moves it; with a test data folder set, it sits inside that instead.
         */
        fun defaultDir(): File {
            (System.getProperty("lifehelper.gpudir") ?: System.getenv("LIFEHELPER_GPU_DIR"))?.let { return File(it) }
            if (System.getProperty("lifehelper.home") != null || System.getenv("LIFEHELPER_HOME") != null) return File(DataDir.dir, "gpu")
            val local = System.getenv("LOCALAPPDATA")
            return if (local != null) File(local, "LifeHelper") else File(DataDir.dir, "gpu")
        }

        /**
         * The pause a file asks for, or null if its `until` has passed. Empty or unreadable
         * text is still a pause, with the defaults.
         */
        fun parse(text: String, now: Long, since: Long = now): Pause? {
            val obj = runCatching { json.parseToJsonElement(text.removePrefix("\uFEFF").trim()) as? JsonObject }.getOrNull()
            fun str(k: String) = (obj?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            fun bool(k: String) = (obj?.get(k) as? JsonPrimitive)?.booleanOrNull
            val until = (obj?.get("until") as? JsonPrimitive)?.let(::untilOf)
            if (until != null && until <= now) return null
            return Pause(
                by = str("by")?.take(40) ?: "another program",
                reason = str("reason")?.take(200),
                until = until,
                now = bool("now") ?: true,
                unload = bool("unload") ?: true,
                since = since,
            )
        }

        /** An ISO 8601 time, or epoch seconds or milliseconds. */
        private fun untilOf(p: JsonPrimitive): Long? {
            if (!p.isString) {
                val n = p.longOrNull ?: p.doubleOrNull?.toLong() ?: return null
                return if (n < 100_000_000_000L) n * 1000 else n
            }
            val s = p.content.trim()
            s.toLongOrNull()?.let { return if (it < 100_000_000_000L) it * 1000 else it }
            return runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
                ?: runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
        }

        private fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString()
    }
}
