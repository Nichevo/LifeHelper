package app.lifehelper.desktop

import app.lifehelper.data.Logs
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * New builds of LifeHelper for this PC, installed from inside the app. Updating this way closes
 * LifeHelper first (after saving and a last sync), so Windows never finds its files in use and
 * never asks for a restart. The only thing sent is a request to GitHub for the newest release:
 * nothing about the person or their entries.
 */
object Updates {
    /** What this copy is: its build number and where its releases come from. Both are set by the GitHub build. */
    data class Build(val number: Int, val repo: String) {
        /** False for a copy built by hand, which has nowhere to update from. */
        val canUpdate: Boolean get() = number > 0 && repo.isNotBlank()
    }

    data class Release(val number: Int, val tag: String, val page: String, val msiName: String, val msiUrl: String, val size: Long, val sha256: String?)

    data class View(
        val checking: Boolean = false,
        val lastChecked: Long = 0,
        /** A newer build with its installer ready, or null. */
        val available: Release? = null,
        /** Percent downloaded while an update downloads. */
        val downloading: Int? = null,
        val installing: Boolean = false,
        val message: String? = null,
    )

    val build: Build by lazy {
        val props = Properties()
        Updates::class.java.getResourceAsStream("/lifehelper-build.properties")?.use(props::load)
        val version = props.getProperty("version").orEmpty()
        Build(number = buildNumber(version), repo = props.getProperty("repo").orEmpty())
    }

    private val _view = MutableStateFlow(View())
    val view: StateFlow<View> = _view.asStateFlow()

    /** "1.0.87" is build 87. A version that isn't in that form is build 0. */
    fun buildNumber(version: String): Int = version.split('.').takeIf { it.size == 3 }?.last()?.toIntOrNull() ?: 0

    var automatic: Boolean
        get() = Prefs.get(AUTO_KEY) != "false"
        set(value) = Prefs.set(AUTO_KEY, value.toString())

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The newest release, from GitHub's answer for the latest release. Null when it has no
     * installer yet: GitHub adds the .msi a few minutes after the phone's APK.
     */
    fun parseLatest(body: String): Release? {
        val o = json.parseToJsonElement(body).jsonObject
        val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val number = tag.removePrefix("build-").toIntOrNull() ?: return null
        val msi = o["assets"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { a ->
            a["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".msi", ignoreCase = true) == true
        } ?: return null
        return Release(
            number = number,
            tag = tag,
            page = o["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            msiName = msi["name"]!!.jsonPrimitive.content,
            msiUrl = msi["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null,
            size = msi["size"]?.jsonPrimitive?.longOrNull ?: 0,
            sha256 = msi["digest"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
        )
    }

    /** Asks GitHub for the newest release. [api] and [b] are changed only by tests. */
    suspend fun check(api: String = "https://api.github.com", b: Build = build): Release? = withContext(Dispatchers.IO) {
        if (!b.canUpdate) return@withContext null
        _view.update { it.copy(checking = true, message = null) }
        try {
            val c = open("$api/repos/${b.repo}/releases/latest")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            val code = c.responseCode
            val latest = if (code == 200) c.inputStream.use { parseLatest(it.readBytes().toString(Charsets.UTF_8)) } else null
            c.disconnect()
            val newer = latest?.takeIf { it.number > b.number }
            _view.update {
                it.copy(
                    checking = false, lastChecked = System.currentTimeMillis(), available = newer,
                    message = if (code != 200) "Couldn't reach GitHub just now. It will try again later." else null,
                )
            }
            newer
        } catch (e: Exception) {
            Logs.w("Update check failed", e)
            _view.update { it.copy(checking = false, message = "Couldn't reach GitHub just now. It will try again later.") }
            null
        }
    }

    /** True if the file is the release's installer: the right size and, where GitHub gives one, the right SHA-256. */
    fun verify(file: File, r: Release): Boolean {
        if (r.size > 0 && file.length() != r.size) return false
        val want = r.sha256 ?: return true
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(want, ignoreCase = true)
    }

    /** Downloads the installer into [dir], checking it once it's there. Null if it failed. */
    suspend fun download(r: Release, dir: File): File? = withContext(Dispatchers.IO) {
        _view.update { it.copy(downloading = 0, message = null) }
        try {
            dir.mkdirs()
            val file = File(dir, r.msiName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            val part = File(dir, file.name + ".part")
            val c = open(r.msiUrl)
            c.readTimeout = 60_000
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.size
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) _view.update { it.copy(downloading = (done * 100 / total).toInt()) }
                    }
                }
            }
            c.disconnect()
            if (!verify(part, r)) {
                part.delete()
                error("the download didn't match the release")
            }
            file.delete()
            if (!part.renameTo(file)) error("couldn't save the installer")
            _view.update { it.copy(downloading = null) }
            file
        } catch (e: Exception) {
            Logs.w("Update download failed", e)
            _view.update { it.copy(downloading = null, message = "The download didn't finish. Try again in a moment.") }
            null
        }
    }

    private fun open(url: String): HttpURLConnection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "LifeHelper-desktop")
    }

    /** A PowerShell string literal: single quotes, with any inside doubled. */
    private fun ps(s: String) = "'" + s.replace("'", "''") + "'"

    /**
     * What runs once LifeHelper has closed: wait for it to be gone, install quietly with a
     * progress bar and no restart, then open LifeHelper again (the old one, if installing failed).
     */
    fun installScript(pid: Long, msi: File, log: File, exe: String): String = """
        |${'$'}ErrorActionPreference = 'SilentlyContinue'
        |Wait-Process -Id $pid -Timeout 120
        |${'$'}msiArgs = '/i "' + ${ps(msi.path)} + '" /passive /norestart /l*v "' + ${ps(log.path)} + '"'
        |Start-Process -FilePath 'msiexec.exe' -ArgumentList ${'$'}msiArgs -Wait
        |Start-Process -FilePath ${ps(exe)}
        |Remove-Item -LiteralPath ${ps(msi.path)}
        |""".trimMargin()

    /** The installed launcher. Missing when run from a build. */
    val exe: String? get() = System.getProperty("jpackage.app-path")

    /**
     * Downloads [r], then [close]s LifeHelper (saving and syncing first) and hands over to the
     * installer. [close] doesn't return.
     */
    suspend fun install(r: Release, close: () -> Unit) {
        val launcher = exe
        if (!DataDir.isWindows || launcher == null) {
            _view.update { it.copy(message = "This copy can't update itself. Download the new installer from GitHub instead.") }
            return
        }
        val dir = File(System.getProperty("java.io.tmpdir"), "LifeHelper-update")
        val msi = download(r, dir) ?: return
        _view.update { it.copy(installing = true) }
        val script = File(dir, "install.ps1").apply { writeText(installScript(ProcessHandle.current().pid(), msi, File(dir, "install.log"), launcher)) }
        ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", script.path)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        close()
    }

    /** Whether it's time for the daily look for a new build. */
    fun due(now: Long = System.currentTimeMillis()): Boolean =
        automatic && build.canUpdate && now - (Prefs.get(CHECKED_KEY)?.toLongOrNull() ?: 0) >= DAY_MS

    fun noteChecked(now: Long = System.currentTimeMillis()) = Prefs.set(CHECKED_KEY, now.toString())

    private const val AUTO_KEY = "updates.auto"
    private const val CHECKED_KEY = "updates.checkedAt"
    private const val DAY_MS = 24 * 60 * 60_000L
}
