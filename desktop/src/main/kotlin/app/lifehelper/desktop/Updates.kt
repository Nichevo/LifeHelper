package app.lifehelper.desktop

import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * New builds of LifeHelper for this PC, installed from inside the app.
 *
 * The PC version is a plain folder (unpacked from the release's zip), so an update needs no
 * installer: LifeHelper downloads the new build, checks it against GitHub's SHA-256, saves and
 * backs up, unpacks it beside itself and closes. A small script then swaps the folders' contents
 * once it has gone and opens it again. That works wherever the folder is, on any drive, without
 * admin rights or a restart. Nothing is installed without a click.
 *
 * The only requests are for the list of builds and for the zip: nothing about the person or their
 * entries. Looking never holds up starting, and being offline is only mentioned after Look now.
 */
object Updates {
    /** What this copy is: its build number and where its releases come from. Both are set by the GitHub build. */
    data class Build(val number: Int, val repo: String) {
        /** False for a copy built by hand, which has nowhere to update from. */
        val canUpdate: Boolean get() = number > 0 && repo.isNotBlank()
    }

    /** A published build with its PC zip. [notes] is the first line of the release notes: what's new. */
    data class Release(
        val number: Int,
        val tag: String,
        val page: String,
        val notes: String?,
        val published: String,
        val zipName: String,
        val zipUrl: String,
        val size: Long,
        val sha256: String,
    )

    data class View(
        val checking: Boolean = false,
        /** When the list of builds last came back from GitHub. */
        val lastChecked: Long = 0,
        /** Every build on offer, newest first. Kept between runs, so this shows without going online. */
        val releases: List<Release> = emptyList(),
        /** The newest build that's newer than this one, or null. */
        val available: Release? = null,
        /** Percent fetched while an update downloads. */
        val downloading: Int? = null,
        /** Saving and closing for an update. */
        val closing: Boolean = false,
        /** What went wrong, in plain words. */
        val message: String? = null,
        /** Where to install a build by hand, shown with [message] when an update failed. */
        val failedPage: String? = null,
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

    /** Whether to look for new builds by itself, a few times a day. On to begin with. */
    var automatic: Boolean
        get() = Prefs.get(AUTO_KEY) != "false"
        set(value) = Prefs.set(AUTO_KEY, value.toString())

    // ---- Which build runs, and since when

    /** The build that ran before this one, or null. */
    val previous: Int? get() = Prefs.get(PREVIOUS_KEY)?.toIntOrNull()

    /** When this build first ran on this PC. */
    val since: Long? get() = Prefs.get(SINCE_KEY)?.toLongOrNull()

    /**
     * Notes which build runs, when it changes, and empties the download folder after an update.
     * Returns "This is now build N." right after an update, otherwise null.
     */
    fun noteVersion(current: Int = build.number, now: Long = System.currentTimeMillis()): String? {
        if (current <= 0) return null
        val noted = Prefs.get(NOTED_KEY)?.toIntOrNull()
        if (noted == current) return null
        Prefs.set(NOTED_KEY, current.toString())
        Prefs.set(SINCE_KEY, now.toString())
        if (noted == null) return null
        Prefs.set(PREVIOUS_KEY, noted.toString())
        downloads.deleteRecursively()
        return "This is now build $current."
    }

    /** At start: the list from last time, and which build runs. Returns a note to show after an update. */
    fun start(): String? {
        load()
        return noteVersion()
    }

    // ---- Where builds come from

    /** GitHub, or a stand-in on this PC for testing: LIFEHELPER_UPDATES_URL, only as http://127.0.0.1:<port>. */
    val api: String get() = standIn(System.getenv("LIFEHELPER_UPDATES_URL")) ?: "https://api.github.com"

    /** [url] if it is a stand-in on this PC, otherwise null. */
    fun standIn(url: String?): String? = url?.trimEnd('/')?.takeIf { Regex("""http://127\.0\.0\.1:\d{1,5}""").matches(it) }

    /** For testing only: install the first newer build found, as if Update and restart were clicked. Needs a stand-in. */
    val installByItself: Boolean get() = System.getenv("LIFEHELPER_UPDATES_INSTALL") == "1" && api != "https://api.github.com"

    /** The address every zip must start with: the repository's own downloads, or the stand-in. */
    fun downloadPrefix(api: String, repo: String): String =
        if (api == "https://api.github.com") "https://github.com/$repo/releases/download/" else "$api/"

    /** The page that lists every build, for installing one by hand. */
    val releasesPage: String get() = "https://github.com/${build.repo}/releases"

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Builds from GitHub's list of releases, newest first. Skips drafts, prereleases, tags that
     * aren't build-N, and releases without a PC zip, without its SHA-256, or whose zip isn't at
     * [prefix].
     */
    fun parseReleases(body: String, prefix: String): List<Release> =
        json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            if (o.bool("draft") || o.bool("prerelease")) return@mapNotNull null
            val tag = o.str("tag_name") ?: return@mapNotNull null
            val number = Regex("""build-(\d{1,9})""").matchEntire(tag)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val zip = o["assets"]?.jsonArray?.mapNotNull { it as? JsonObject }?.firstOrNull { a ->
                a.str("name")?.endsWith(ZIP_SUFFIX, ignoreCase = true) == true
            } ?: return@mapNotNull null
            val url = zip.str("browser_download_url")?.takeIf { it.startsWith(prefix, ignoreCase = true) } ?: return@mapNotNull null
            val sha = zip.str("digest")?.let { Regex("""sha256:([0-9a-fA-F]{64})""").matchEntire(it)?.groupValues?.get(1) }?.lowercase()
                ?: return@mapNotNull null
            Release(
                number = number,
                tag = tag,
                page = o.str("html_url")?.takeIf { it.startsWith("https://") }.orEmpty(),
                notes = whatsNew(o.str("body")),
                published = o.str("published_at").orEmpty(),
                zipName = zip.str("name")!!,
                zipUrl = url,
                size = zip["size"]?.jsonPrimitive?.longOrNull ?: 0,
                sha256 = sha,
            )
        }.distinctBy { it.number }.sortedByDescending { it.number }

    /** The first line of a release's notes, which says what's new. Older releases began with "Built from", which doesn't. */
    fun whatsNew(body: String?): String? =
        body?.lineSequence()?.map { it.trim().trimStart('#', '*', '-', ' ') }?.firstOrNull { it.isNotEmpty() }
            ?.takeUnless { it.startsWith("Built from") }?.take(200)

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    // ---- Looking

    @Volatile private var lastTry = 0L
    @Volatile private var lastFailed = false

    /** Whether it's time to look by itself: soon after starting, then every 6 hours, or 30 minutes after a failure. */
    fun due(now: Long = System.currentTimeMillis()): Boolean =
        automatic && build.canUpdate && !_view.value.checking && now - lastTry >= if (lastFailed) RETRY_MS else EVERY_MS

    /**
     * Asks for the list of builds. Returns the newest one newer than [b], or null. A failure is
     * only shown when the person asked ([manual]). [api] and [b] are changed only by tests.
     */
    suspend fun check(manual: Boolean, api: String = this.api, b: Build = build): Release? = withContext(Dispatchers.IO) {
        if (!b.canUpdate) return@withContext null
        lastTry = System.currentTimeMillis()
        _view.update { it.copy(checking = true, message = if (manual) null else it.message, failedPage = if (manual) null else it.failedPage) }
        try {
            val c = open("$api/repos/${b.repo}/releases?per_page=50")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            val code = c.responseCode
            if (code != 200) {
                c.disconnect()
                error("GitHub answered $code")
            }
            val list = c.inputStream.use { parseReleases(it.readBytes().toString(Charsets.UTF_8), downloadPrefix(api, b.repo)) }
            c.disconnect()
            lastFailed = false
            val now = System.currentTimeMillis()
            val newer = list.firstOrNull()?.takeIf { it.number > b.number }
            _view.update { it.copy(checking = false, lastChecked = now, releases = list, available = newer) }
            save(list, now)
            newer
        } catch (e: Exception) {
            Logs.w("Looking for a new build failed", e)
            lastFailed = true
            _view.update {
                it.copy(
                    checking = false,
                    message = if (manual) "Couldn't reach GitHub just now. Check the internet connection and try again." else it.message,
                )
            }
            null
        }
    }

    private val cache: File get() = File(DataDir.dir, "updates.json")

    private fun save(list: List<Release>, at: Long) = runCatching {
        val o = JsonObject(
            mapOf(
                "checkedAt" to JsonPrimitive(at),
                "releases" to JsonArray(list.map { r ->
                    JsonObject(
                        mapOf(
                            "number" to JsonPrimitive(r.number), "tag" to JsonPrimitive(r.tag), "page" to JsonPrimitive(r.page),
                            "notes" to JsonPrimitive(r.notes), "published" to JsonPrimitive(r.published),
                            "zipName" to JsonPrimitive(r.zipName), "zipUrl" to JsonPrimitive(r.zipUrl),
                            "size" to JsonPrimitive(r.size), "sha256" to JsonPrimitive(r.sha256),
                        ),
                    )
                }),
            ),
        )
        cache.writeText(o.toString())
    }.onFailure { Logs.w("Couldn't keep the list of builds", it) }

    /** The list from last time, so the Updates page shows it without going online. */
    fun load(b: Build = build) = runCatching {
        if (!cache.exists()) return@runCatching
        val o = json.parseToJsonElement(cache.readText()).jsonObject
        val list = o["releases"]!!.jsonArray.map { it.jsonObject }.map { r ->
            Release(
                number = r["number"]!!.jsonPrimitive.intOrNull!!, tag = r.str("tag")!!, page = r.str("page").orEmpty(),
                notes = r.str("notes"), published = r.str("published").orEmpty(), zipName = r.str("zipName")!!,
                zipUrl = r.str("zipUrl")!!, size = r["size"]?.jsonPrimitive?.longOrNull ?: 0, sha256 = r.str("sha256")!!,
            )
        }
        val at = o["checkedAt"]?.jsonPrimitive?.longOrNull ?: 0
        _view.update { it.copy(lastChecked = at, releases = list, available = list.firstOrNull()?.takeIf { r -> r.number > b.number }) }
    }.onFailure { Logs.w("Couldn't read the list of builds", it) }

    // ---- Fetching

    /** The app's own folder for downloads. Emptied before each download and after an update. */
    val downloads: File get() = File(System.getProperty("java.io.tmpdir"), "LifeHelper-update")

    /** True if the file is the release's zip: the right size and the right SHA-256. */
    fun verify(file: File, r: Release): Boolean {
        if (r.size > 0 && file.length() != r.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return hex(digest.digest()) == r.sha256.lowercase()
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    /**
     * Downloads [r]'s zip into an emptied [dir], working out its SHA-256 on the way. Keeps it only
     * if that matches GitHub's; otherwise deletes it. Null if it failed, with the reason shown.
     */
    suspend fun download(r: Release, dir: File = downloads): File? = withContext(Dispatchers.IO) {
        _view.update { it.copy(downloading = 0, message = null, failedPage = null) }
        val file = File(dir, r.zipName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        val part = File(dir, file.name + ".part")
        try {
            dir.deleteRecursively()
            dir.mkdirs()
            val c = open(r.zipUrl)
            c.readTimeout = 60_000
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.size
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) _view.update { it.copy(downloading = (done * 100 / total).toInt().coerceAtMost(100)) }
                    }
                }
            }
            c.disconnect()
            if (hex(digest.digest()) != r.sha256.lowercase() || (r.size > 0 && done != r.size)) {
                part.delete()
                _view.update { it.copy(downloading = null) }
                fail(r, "The download didn't match what GitHub published, so it was thrown away. Nothing has changed.")
                return@withContext null
            }
            if (!part.renameTo(file)) error("couldn't keep the download")
            _view.update { it.copy(downloading = null) }
            file
        } catch (e: Exception) {
            Logs.w("Update download failed", e)
            part.delete()
            file.delete()
            _view.update { it.copy(downloading = null) }
            fail(r, "The download didn't finish. Check the internet connection and try again. Nothing has changed.")
            null
        }
    }

    private fun open(url: String): HttpURLConnection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "LifeHelper-desktop")
    }

    // ---- Saving

    /**
     * Writes every change so far and copies the data files to backups/before-build-[next], keeping
     * the newest three such copies. They stay sealed, like the originals. Returns why it failed, or null.
     */
    fun saveAndBackUp(next: Int, dir: File = DataDir.dir): String? {
        if (Repo.ready && !Repo.flush(10_000)) {
            return "LifeHelper couldn't save your latest changes (${Repo.saveError ?: "it took too long"}), so it hasn't updated. Nothing has changed."
        }
        return try {
            val backups = File(dir, "backups")
            val to = File(backups, "before-build-$next").apply { deleteRecursively(); mkdirs() }
            dir.listFiles { f -> f.isFile && f.name in BACKED_UP }?.forEach { it.copyTo(File(to, it.name), overwrite = true) }
            backups.listFiles { f -> f.isDirectory && f.name.startsWith("before-build-") }
                ?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.deleteRecursively() }
            null
        } catch (e: Exception) {
            Logs.w("Backup before update failed", e)
            "LifeHelper couldn't back up your data before updating (${e.message}), so it hasn't updated. Nothing has changed."
        }
    }

    // ---- Installing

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

    private val busy = AtomicBoolean(false)

    /** True while an update is under way. Only one runs at a time, however often the button is clicked. */
    val updating: Boolean get() = busy.get()

    private fun fail(r: Release?, why: String) {
        _view.update { it.copy(downloading = null, closing = false, message = why, failedPage = r?.page?.ifEmpty { null } ?: releasesPage) }
    }

    /**
     * Update and restart: looks again so the SHA-256 comes straight from GitHub, downloads and
     * checks the zip, saves and backs up, unpacks it beside this copy, then [close]s LifeHelper
     * (which syncs once more and ends) and hands over to the swap script. If any step fails,
     * nothing changes and the reason is shown. [save], [api], [b] and [windows] are changed only by tests.
     */
    suspend fun install(
        r: Release,
        close: () -> Unit,
        save: (Int) -> String? = { saveAndBackUp(it) },
        api: String = this.api,
        b: Build = build,
        windows: Boolean = DataDir.isWindows,
    ) {
        if (!busy.compareAndSet(false, true)) return
        try {
            val launcher = exe?.let(::File)
            val folder = home
            if (!windows || launcher == null || folder == null) {
                fail(r, "This copy can't update itself. Download the new zip from GitHub and unpack it instead.")
                return
            }
            check(manual = true, api = api, b = b)
            val fresh = _view.value.releases.firstOrNull { it.number == r.number }
            if (fresh == null) {
                if (_view.value.message == null) fail(r, "Build ${r.number} isn't offered any more. Look again for the newest one.")
                else _view.update { it.copy(failedPage = r.page.ifEmpty { releasesPage }) }
                return
            }
            val zip = download(fresh) ?: return
            _view.update { it.copy(closing = true) }
            val unsaved = withContext(Dispatchers.IO) { save(fresh.number) }
            if (unsaved != null) {
                zip.delete()
                fail(fresh, unsaved)
                return
            }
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
                fail(fresh, "LifeHelper couldn't unpack the new build into ${folder.path}. Nothing has changed. You can unpack the zip over this folder by hand.")
                return
            }
            val script = File(downloads, "update.ps1").apply {
                writeText(swapScript(ProcessHandle.current().pid(), folder, staged, names, launcher.name, fresh.number, File(downloads, "update.log")))
            }
            withContext(Dispatchers.IO) { runScript(script) }
            close()
        } finally {
            busy.set(false)
        }
    }

    /** The end of the PC download's name on a release, as in LifeHelper-build-90-windows.zip. */
    const val ZIP_SUFFIX = "-windows.zip"
    /** Where the new build is unpacked, inside this copy's folder so the swap is a rename. */
    const val STAGING = ".update"
    private val BACKED_UP = setOf("journal.bin", "sync.bin", "prefs.properties")
    private const val AUTO_KEY = "updates.auto"
    private const val NOTED_KEY = "updates.build"
    private const val SINCE_KEY = "updates.since"
    private const val PREVIOUS_KEY = "updates.previous"
    private const val EVERY_MS = 6 * 60 * 60_000L
    private const val RETRY_MS = 30 * 60_000L
}
