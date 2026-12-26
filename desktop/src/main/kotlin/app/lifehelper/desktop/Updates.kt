package app.lifehelper.desktop

import app.lifehelper.data.Logs
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties
import java.util.zip.ZipFile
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
 * New builds of LifeHelper for this PC, installed from inside the app. The PC version is a plain
 * folder (unpacked from the release's zip), so an update needs no installer: LifeHelper unpacks the
 * new build beside itself, closes (after saving and a last sync), and a small script swaps the
 * folders over once it has gone, then opens it again. That works wherever the folder is, on any
 * drive, without admin rights or a restart. The only thing sent is a request to GitHub for the
 * newest release: nothing about the person or their entries.
 */
object Updates {
    /** What this copy is: its build number and where its releases come from. Both are set by the GitHub build. */
    data class Build(val number: Int, val repo: String) {
        /** False for a copy built by hand, which has nowhere to update from. */
        val canUpdate: Boolean get() = number > 0 && repo.isNotBlank()
    }

    data class Release(val number: Int, val tag: String, val page: String, val zipName: String, val zipUrl: String, val size: Long, val sha256: String?)

    data class View(
        val checking: Boolean = false,
        val lastChecked: Long = 0,
        /** A newer build with its PC zip ready, or null. */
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
     * The newest release, from GitHub's answer for the latest release. Null when it has no PC
     * zip yet: GitHub adds it a few minutes after the phone's APK.
     */
    fun parseLatest(body: String): Release? {
        val o = json.parseToJsonElement(body).jsonObject
        val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val number = tag.removePrefix("build-").toIntOrNull() ?: return null
        val zip = o["assets"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { a ->
            a["name"]?.jsonPrimitive?.contentOrNull?.endsWith(ZIP_SUFFIX, ignoreCase = true) == true
        } ?: return null
        return Release(
            number = number,
            tag = tag,
            page = o["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            zipName = zip["name"]!!.jsonPrimitive.content,
            zipUrl = zip["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null,
            size = zip["size"]?.jsonPrimitive?.longOrNull ?: 0,
            sha256 = zip["digest"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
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

    /** True if the file is the release's zip: the right size and, where GitHub gives one, the right SHA-256. */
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

    /** Downloads the release's zip into [dir], checking it once it's there. Null if it failed. */
    suspend fun download(r: Release, dir: File): File? = withContext(Dispatchers.IO) {
        _view.update { it.copy(downloading = 0, message = null) }
        try {
            dir.mkdirs()
            val file = File(dir, r.zipName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            val part = File(dir, file.name + ".part")
            val c = open(r.zipUrl)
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
            if (!part.renameTo(file)) error("couldn't save the download")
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
     * Unpacks a release zip into [into], dropping the zip's own top folder ("LifeHelper/").
     * Returns the names it put at the top, such as app, runtime and LifeHelper.exe. Throws if
     * an entry would land outside [into] or the zip doesn't hold a LifeHelper.
     */
    fun unpack(zip: File, into: File, exeName: String = "LifeHelper.exe"): List<String> {
        into.deleteRecursively()
        into.mkdirs()
        val root = into.canonicalFile
        val entries = ZipFile(zip).use { z -> z.entries().toList().map { it.name.replace('\\', '/') } }
        val top = entries.map { it.substringBefore('/') }.distinct().singleOrNull()
            ?.takeIf { t -> entries.all { it.startsWith("$t/") || it == t } }
        ZipFile(zip).use { z ->
            for (e in z.entries()) {
                val name = e.name.replace('\\', '/').let { n -> if (top != null) n.removePrefix("$top/") else n }
                if (name.isEmpty()) continue
                val out = File(root, name).canonicalFile
                if (!out.path.startsWith(root.path + File.separator)) error("a file in the zip points outside its folder")
                if (e.isDirectory) out.mkdirs() else {
                    out.parentFile.mkdirs()
                    z.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }
        }
        val names = root.list()?.sorted().orEmpty()
        if (exeName !in names || "app" !in names) error("the zip doesn't hold a LifeHelper")
        return names
    }

    /**
     * What runs once LifeHelper has closed. It waits for the app to be gone, then for each of
     * [names] it moves the old one aside and the new one in. If anything can't be moved it puts
     * everything back as it was. Either way it opens LifeHelper again and clears up. Only the
     * names the new build has are touched, so anything else in the folder stays as it is.
     */
    fun swapScript(pid: Long, home: File, staged: File, names: List<String>, exeName: String, build: Int, log: File): String = """
        |${'$'}ErrorActionPreference = 'Stop'
        |${'$'}log = ${ps(log.path)}
        |function Note(${'$'}t) { Add-Content -LiteralPath ${'$'}log -Value ((Get-Date -Format s) + ' ' + ${'$'}t) }
        |function Retry([scriptblock] ${'$'}b) { for (${'$'}i = 0; ${'$'}i -lt 20; ${'$'}i++) { try { & ${'$'}b; return } catch { Start-Sleep -Milliseconds 500 } }; & ${'$'}b }
        |try { Wait-Process -Id $pid -Timeout 120 } catch { }
        |${'$'}dir = ${ps(home.path)}
        |${'$'}new = ${ps(staged.path)}
        |${'$'}names = @(${names.joinToString(", ") { ps(it) }})
        |foreach (${'$'}n in ${'$'}names) { Remove-Item -LiteralPath (Join-Path ${'$'}dir "${'$'}n.old") -Recurse -Force -ErrorAction SilentlyContinue }
        |${'$'}moved = @()
        |try {
        |  foreach (${'$'}n in ${'$'}names) {
        |    ${'$'}cur = Join-Path ${'$'}dir ${'$'}n
        |    if (Test-Path -LiteralPath ${'$'}cur) { Retry { Rename-Item -LiteralPath ${'$'}cur -NewName "${'$'}n.old" } }
        |    ${'$'}moved += ${'$'}n
        |    Retry { Move-Item -LiteralPath (Join-Path ${'$'}new ${'$'}n) -Destination ${'$'}cur }
        |  }
        |  Note 'Updated to build $build'
        |} catch {
        |  Note ('Update to build $build failed, putting the old build back: ' + ${'$'}_)
        |  foreach (${'$'}n in ${'$'}moved) {
        |    ${'$'}cur = Join-Path ${'$'}dir ${'$'}n
        |    ${'$'}old = Join-Path ${'$'}dir "${'$'}n.old"
        |    if (Test-Path -LiteralPath ${'$'}old) {
        |      if (Test-Path -LiteralPath ${'$'}cur) { Retry { Remove-Item -LiteralPath ${'$'}cur -Recurse -Force } }
        |      Retry { Rename-Item -LiteralPath ${'$'}old -NewName ${'$'}n }
        |    }
        |  }
        |}
        |Start-Process -FilePath (Join-Path ${'$'}dir ${ps(exeName)}) -WorkingDirectory ${'$'}dir
        |foreach (${'$'}n in ${'$'}names) { Remove-Item -LiteralPath (Join-Path ${'$'}dir "${'$'}n.old") -Recurse -Force -ErrorAction SilentlyContinue }
        |Remove-Item -LiteralPath ${'$'}new -Recurse -Force -ErrorAction SilentlyContinue
        |Note 'Done'
        |""".trimMargin()

    /** The running launcher, LifeHelper.exe. Missing when run from a build. */
    val exe: String? get() = System.getProperty("jpackage.app-path")

    /** The folder this copy runs from, which an update replaces in place. */
    val home: File? get() = exe?.let { File(it).absoluteFile.parentFile }

    /**
     * Starts [script] with PowerShell, hidden, so that it carries on after LifeHelper has closed.
     * It is started through Windows' own process service rather than as LifeHelper's child, so
     * nothing that ends with LifeHelper can take it down too (some Java launchers end their
     * children on exit). Returns once it has started.
     */
    fun runScript(script: File) {
        val inner = "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"${script.path}\""
        val start = """
            |${'$'}c = ${ps(inner)}
            |try {
            |  ${'$'}r = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{ CommandLine = ${'$'}c }
            |  if (${'$'}r.ReturnValue -ne 0) { throw 'not started' }
            |} catch {
            |  Start-Process -FilePath 'powershell.exe' -WindowStyle Hidden -ArgumentList ('-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File "' + ${ps(script.path)} + '"')
            |}
            |""".trimMargin()
        val encoded = Base64.getEncoder().encodeToString(start.toByteArray(Charsets.UTF_16LE))
        ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
            .waitFor(30, java.util.concurrent.TimeUnit.SECONDS)
    }

    /**
     * Downloads [r] and unpacks it beside this copy, then [close]s LifeHelper (saving and syncing
     * first) and hands over to the swap script. [close] doesn't return.
     */
    suspend fun install(r: Release, close: () -> Unit) {
        val launcher = exe?.let(::File)
        val folder = home
        if (!DataDir.isWindows || launcher == null || folder == null) {
            _view.update { it.copy(message = "This copy can't update itself. Download the new zip from GitHub instead.") }
            return
        }
        val temp = File(System.getProperty("java.io.tmpdir"), "LifeHelper-update")
        val zip = download(r, temp) ?: return
        _view.update { it.copy(installing = true) }
        val staged = File(folder, STAGING)
        val names = withContext(Dispatchers.IO) {
            try {
                unpack(zip, staged, launcher.name)
            } catch (e: Exception) {
                Logs.w("Update unpack failed", e)
                staged.deleteRecursively()
                null
            } finally {
                zip.delete()
            }
        }
        if (names == null) {
            _view.update {
                it.copy(installing = false, message = "LifeHelper couldn't unpack the new build into ${folder.path}. Download the zip from GitHub and unpack it over this folder instead.")
            }
            return
        }
        val script = File(temp, "update.ps1").apply {
            writeText(swapScript(ProcessHandle.current().pid(), folder, staged, names, launcher.name, r.number, File(temp, "update.log")))
        }
        withContext(Dispatchers.IO) { runScript(script) }
        close()
    }

    /** Whether it's time for the daily look for a new build. */
    fun due(now: Long = System.currentTimeMillis()): Boolean =
        automatic && build.canUpdate && now - (Prefs.get(CHECKED_KEY)?.toLongOrNull() ?: 0) >= DAY_MS

    fun noteChecked(now: Long = System.currentTimeMillis()) = Prefs.set(CHECKED_KEY, now.toString())

    /** The end of the PC download's name on a release, as in LifeHelper-build-90-windows.zip. */
    const val ZIP_SUFFIX = "-windows.zip"
    /** Where the new build is unpacked, inside this copy's folder so the swap is a rename. */
    const val STAGING = ".update"
    private const val AUTO_KEY = "updates.auto"
    private const val CHECKED_KEY = "updates.checkedAt"
    private const val DAY_MS = 24 * 60 * 60_000L
}
