package app.lifehelper.desktop

import androidx.compose.ui.use
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class UpdatesTest {
    private val zipBytes = ByteArray(200_000) { (it % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(zipBytes).joinToString("") { "%02x".format(it) }
    private var server: HttpServer? = null
    private var served = zipBytes

    /** A stand-in for GitHub on this machine: the list of releases and one zip. */
    private fun serve(list: (String) -> String): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${s.address.port}"
        s.createContext("/repos/owner/app/releases") { ex ->
            val body = list(base).toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        s.createContext("/download/") { ex ->
            ex.sendResponseHeaders(200, served.size.toLong()); ex.responseBody.use { it.write(served) }
        }
        s.start()
        server = s
        return base
    }

    @AfterTest fun stop() { server?.stop(0) }

    private fun release(
        tag: String, base: String, body: String? = "What's new in $tag", digest: String? = "sha256:$sha",
        zip: Boolean = true, draft: Boolean = false, prerelease: Boolean = false, url: String? = null,
    ): String {
        val apk = """{"name":"LifeHelper-$tag.apk","size":5,"browser_download_url":"$base/download/x.apk"}"""
        val z = """{"name":"LifeHelper-$tag-windows.zip","size":${zipBytes.size},"browser_download_url":"${url ?: "$base/download/LifeHelper-$tag-windows.zip"}"""" +
            (digest?.let { ""","digest":"$it"""" } ?: "") + "}"
        val assets = if (zip) "$apk,$z" else apk
        val notes = body?.let { ""","body":"${it.replace("\n", "\\n")}"""" } ?: ""
        return """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"html_url":"https://example.com/$tag","published_at":"2026-12-27T01:00:00Z"$notes,"assets":[$assets]}"""
    }

    private fun list(base: String, vararg r: String) = "[" + r.joinToString(",") + "]"

    /** A zip laid out like the release's: everything inside one LifeHelper folder. */
    private fun zipOf(file: File, entries: Map<String, ByteArray>, root: String? = "LifeHelper") = file.also {
        ZipOutputStream(it.outputStream()).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(if (root != null) "$root/$name" else name))
                z.write(bytes)
                z.closeEntry()
            }
        }
    }

    @Test fun theBuildNumberIsTheLastPartOfTheVersion() {
        assertEquals(87, Updates.buildNumber("1.0.87"))
        assertEquals(0, Updates.buildNumber("1.0.0"))
        assertEquals(0, Updates.buildNumber("dev"))
        assertFalse(Updates.Build(0, "owner/app").canUpdate)
        assertFalse(Updates.Build(87, "").canUpdate)
        assertTrue(Updates.Build(87, "owner/app").canUpdate)
    }

    @Test fun buildsCompareAsNumbersAndOddReleasesAreSkipped() {
        val b = "https://github.com/owner/app/releases/download/build"
        val body = list(
            "",
            release("build-99", "", url = "$b-99/z.zip"),
            release("build-100", "", body = "## Add a sidebar\n\nBuilt from abc1234.", url = "$b-100/z.zip"),
            release("build-98", "", body = "Built from abc1234. Phone: tap the APK.", url = "$b-98/z.zip"),
            release("build-101", "", draft = true, url = "$b-101/z.zip"),
            release("build-102", "", prerelease = true, url = "$b-102/z.zip"),
            release("v2.0.0", "", url = "$b-2/z.zip"),
            release("build-97", "", digest = null, url = "$b-97/z.zip"),
            release("build-96", "", digest = "sha256:short", url = "$b-96/z.zip"),
            release("build-95", "", zip = false),
            release("build-94", "", url = "https://example.com/elsewhere/z.zip"),
        )
        val r = Updates.parseReleases(body, Updates.downloadPrefix("https://api.github.com", "owner/app"))
        assertEquals(listOf(100, 99, 98), r.map { it.number })
        assertEquals("Add a sidebar", r[0].notes)
        assertEquals("What's new in build-99", r[1].notes)
        assertNull(r[2].notes, "older releases began with Built from, which says nothing new")
        assertEquals(sha, r[0].sha256)
    }

    @Test fun onlyAStandInOnThisPcCanReplaceGitHub() {
        assertEquals("http://127.0.0.1:8765", Updates.standIn("http://127.0.0.1:8765/"))
        assertNull(Updates.standIn("http://example.com:8765"))
        assertNull(Updates.standIn("https://127.0.0.1:8765"))
        assertNull(Updates.standIn("http://127.0.0.1:8765/../x"))
        assertNull(Updates.standIn(null))
        assertEquals("https://github.com/owner/app/releases/download/", Updates.downloadPrefix("https://api.github.com", "owner/app"))
    }

    @Test fun onlyANewerBuildIsOfferedAndOfflineIsQuietUnlessAsked() = runBlocking<Unit> {
        val base = serve { list(it, release("build-90", it), release("build-89", it)) }
        assertEquals(90, Updates.check(manual = false, api = base, b = Updates.Build(89, "owner/app"))?.number)
        assertEquals(90, Updates.view.value.available?.number)
        assertEquals(listOf(90, 89), Updates.view.value.releases.map { it.number })
        assertNull(Updates.check(manual = false, api = base, b = Updates.Build(90, "owner/app")))
        assertNull(Updates.view.value.available)
        assertNull(Updates.check(manual = false, api = base, b = Updates.Build(0, "")), "a copy built by hand doesn't ask")

        val nowhere = "http://127.0.0.1:1"
        assertNull(Updates.check(manual = false, api = nowhere, b = Updates.Build(89, "owner/app")))
        assertNull(Updates.view.value.message, "looking by itself while offline isn't an error to show")
        assertFalse(Updates.due(System.currentTimeMillis() + 10 * 60_000L), "after a failure it waits half an hour")
        assertTrue(Updates.due(System.currentTimeMillis() + 31 * 60_000L) || !Updates.build.canUpdate)
        Updates.check(manual = true, api = nowhere, b = Updates.Build(89, "owner/app"))
        assertNotNull(Updates.view.value.message, "after Look now it says so")
    }

    @Test fun aChangedByteIsRefusedAndNothingOfItStays() = runBlocking<Unit> {
        val base = serve { list(it, release("build-90", it)) }
        Updates.check(manual = true, api = base, b = Updates.Build(89, "owner/app"))
        val r = Updates.view.value.available!!
        val dir = Files.createTempDirectory("lh-update").toFile()
        File(dir, "left-over.zip").writeText("from before")

        val file = Updates.download(r, dir)
        assertNotNull(file)
        assertTrue(zipBytes.contentEquals(file.readBytes()))
        assertEquals(listOf(file.name), dir.list()!!.toList(), "the folder was emptied first and no .part is left")

        served = zipBytes.copyOf().also { it[1234] = (it[1234] + 1).toByte() }
        assertNull(Updates.download(r, dir))
        assertEquals(emptyList(), dir.list()!!.toList())
        assertTrue(Updates.view.value.message!!.contains("didn't match"))
        assertNotNull(Updates.view.value.failedPage, "it links to the page to install by hand")
    }

    @Test fun aFailedSaveStopsTheUpdate() = runBlocking<Unit> {
        val base = serve { list(it, release("build-90", it)) }
        val home = Files.createTempDirectory("lh-home").toFile()
        System.setProperty("jpackage.app-path", File(home, "LifeHelper.exe").path)
        try {
            Updates.check(manual = true, api = base, b = Updates.Build(89, "owner/app"))
            var closed = false
            Updates.install(
                Updates.view.value.available!!, close = { closed = true },
                save = { "LifeHelper couldn't save your latest changes (disk full), so it hasn't updated." },
                api = base, b = Updates.Build(89, "owner/app"), windows = true,
            )
            assertFalse(closed, "the app keeps running")
            assertTrue(Updates.view.value.message!!.contains("couldn't save"))
            assertFalse(File(home, Updates.STAGING).exists(), "nothing was unpacked")
            assertFalse(Updates.view.value.closing)
            assertFalse(Updates.updating)
        } finally {
            System.clearProperty("jpackage.app-path")
        }
    }

    @Test fun savingBacksUpAndKeepsTheNewestThree() {
        val dir = Files.createTempDirectory("lh-data").toFile()
        File(dir, "journal.bin").writeText("sealed journal")
        File(dir, "sync.bin").writeText("sealed sync")
        File(dir, "lifehelper.log").writeText("not backed up")
        for (n in 91..95) {
            assertNull(Updates.saveAndBackUp(n, dir))
            File(dir, "backups/before-build-$n").setLastModified(1_000_000L * n)
        }
        val kept = File(dir, "backups").list()!!.sorted()
        assertEquals(listOf("before-build-93", "before-build-94", "before-build-95"), kept)
        assertEquals("sealed journal", File(dir, "backups/before-build-95/journal.bin").readText())
        assertFalse(File(dir, "backups/before-build-95/lifehelper.log").exists())
    }

    @Test fun aNewBuildIsNoticedOnceAndItsDownloadsAreCleared() {
        Updates.downloads.mkdirs()
        File(Updates.downloads, "old.zip").writeText("x")
        assertNull(Updates.noteVersion(93, now = 1_000))
        assertNull(Updates.noteVersion(93, now = 2_000))
        assertTrue(File(Updates.downloads, "old.zip").exists())
        assertEquals("This is now build 95.", Updates.noteVersion(95, now = 3_000))
        assertEquals(93, Updates.previous)
        assertEquals(3_000, Updates.since)
        assertFalse(Updates.downloads.exists(), "the download folder is emptied after an update")
        assertNull(Updates.noteVersion(95, now = 4_000), "said once")
    }

    @Test fun unpackingDropsTheZipsOwnFolderAndStaysInside() {
        val dir = Files.createTempDirectory("lh-unpack").toFile()
        val zip = zipOf(File(dir, "a.zip"), mapOf("LifeHelper.exe" to byteArrayOf(1), "app/a.jar" to byteArrayOf(2), "runtime/bin/x.dll" to byteArrayOf(3)))
        val into = File(dir, "home/.update")
        assertEquals(listOf("LifeHelper.exe", "app", "runtime"), Updates.unpack(zip, into))
        assertTrue(File(into, "runtime/bin/x.dll").isFile)

        val flat = zipOf(File(dir, "flat.zip"), mapOf("LifeHelper.exe" to byteArrayOf(1), "app/a.jar" to byteArrayOf(2)), root = null)
        assertEquals(listOf("LifeHelper.exe", "app"), Updates.unpack(flat, into), "a zip without the top folder works too")
        assertFalse(File(into, "runtime").exists(), "what was unpacked before is cleared first")

        val escaping = zipOf(File(dir, "bad.zip"), mapOf("LifeHelper.exe" to byteArrayOf(1), "app/a.jar" to byteArrayOf(2), "../../outside.txt" to byteArrayOf(4)), root = null)
        assertFailsWith<IllegalStateException> { Updates.unpack(escaping, into) }
        assertFalse(File(dir, "outside.txt").exists())

        val notOurs = zipOf(File(dir, "other.zip"), mapOf("readme.txt" to byteArrayOf(1)))
        assertFailsWith<IllegalStateException> { Updates.unpack(notOurs, into) }
    }

    @Test fun theSwapScriptTouchesOnlyTheNewBuildsOwnFiles() {
        val script = Updates.swapScript(
            4242, File("D:\\Apps\\O'Neil\\LifeHelper"), File("D:\\Apps\\O'Neil\\LifeHelper\\.update"),
            listOf("LifeHelper.exe", "app", "runtime"), "LifeHelper.exe", 90, File("C:\\T\\update.log"),
        )
        val lines = script.lines()
        assertTrue(lines.any { it == "try { Wait-Process -Id 4242 -Timeout 120 } catch { }" }, script)
        // A quote in a path is doubled, so PowerShell reads it as part of the path.
        assertTrue(lines.any { it == "\$dir = 'D:\\Apps\\O''Neil\\LifeHelper'" }, script)
        assertTrue(lines.any { it == "\$names = @('LifeHelper.exe', 'app', 'runtime')" }, script)
        val wait = lines.indexOfFirst { it.startsWith("try { Wait-Process") }
        val move = lines.indexOfFirst { it.contains("Move-Item") }
        val reopen = lines.indexOfFirst { it.startsWith("Start-Process -FilePath (Join-Path \$dir 'LifeHelper.exe')") }
        assertTrue(wait in 0 until move && move < reopen, script)
    }

    @Test fun timesReadNaturally() {
        val now = 100L * 24 * 60 * 60_000
        assertEquals("just now", agoText(now - 20_000, now))
        assertEquals("1 minute ago", agoText(now - 60_000, now))
        assertEquals("2 hours ago", agoText(now - 2 * 60 * 60_000, now))
        assertEquals("3 days ago", agoText(now - 3 * 24 * 60 * 60_000L, now))
    }

    /**
     * The real swap, with PowerShell. Runs where the tests run on Windows (the CI's Windows job).
     * The stand-in for the app takes 6 seconds to close, and the swap waits for it.
     */
    @Test fun anUpdateReplacesTheBuildInPlaceOrPutsItBack() {
        if (!DataDir.isWindows) return
        val exeBytes = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\whoami.exe").readBytes()
        val base = File("build/update-test").absoluteFile.apply { deleteRecursively(); mkdirs() }

        // Each case gets its own folder: the copy the script just opened may still be in use.
        fun oldCopy(folder: String): File = File(base, "$folder/LifeHelper").apply {
            File(this, "app").mkdirs(); File(this, "app/old.jar").writeText("old")
            File(this, "runtime").mkdirs(); File(this, "runtime/old.dll").writeText("old")
            File(this, "LifeHelper.exe").writeBytes(exeBytes)
            File(this, "my notes.txt").writeText("someone else's file")
        }

        fun update(home: File, closeSeconds: Int, holdOpen: File? = null): String {
            val zip = zipOf(File(base, "new.zip"), mapOf("LifeHelper.exe" to exeBytes, "app/new.jar" to "new".toByteArray(), "runtime/new.dll" to "new".toByteArray()))
            val staged = File(home, Updates.STAGING)
            val names = Updates.unpack(zip, staged)
            val log = File(base, "update.log").apply { delete() }
            val app = ProcessBuilder("ping", "-n", "${closeSeconds + 1}", "127.0.0.1").redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            val script = File(base, "update.ps1").apply { writeText(Updates.swapScript(app.pid(), home, staged, names, "LifeHelper.exe", 90, log)) }
            var exitedAt: java.time.LocalDateTime? = null
            app.onExit().thenRun { exitedAt = java.time.LocalDateTime.now().withNano(0) }
            val held = holdOpen?.let { java.io.RandomAccessFile(it, "r") }
            try {
                Updates.runScript(script)
                if (app.isAlive) assertTrue(File(home, "app/old.jar").exists(), "nothing moves while the app is still closing")
                val until = System.currentTimeMillis() + 90_000
                while (System.currentTimeMillis() < until && !(log.exists() && log.readText().contains("Done"))) Thread.sleep(250)
            } finally {
                held?.close()
            }
            val text = if (log.exists()) log.readText() else "no log"
            assertTrue(text.contains("Done"), "the swap finished: $text")
            assertFalse(app.isAlive)
            // The swap is noted after the app had gone (the log's times are to the second).
            val swappedAt = java.time.LocalDateTime.parse(text.lines().first { "build 90" in it }.substringBefore(' '))
            assertFalse(swappedAt.isBefore(exitedAt!!.minusSeconds(1)), "swapped at $swappedAt, app closed at $exitedAt")
            return text
        }

        val home = oldCopy("Some Folder")
        val log = update(home, closeSeconds = 6)
        assertTrue(log.contains("Updated to build 90"), log)
        assertTrue(File(home, "app/new.jar").isFile)
        assertFalse(File(home, "app/old.jar").exists())
        assertTrue(File(home, "runtime/new.dll").isFile)
        assertEquals("someone else's file", File(home, "my notes.txt").readText())
        assertFalse(File(home, Updates.STAGING).exists())
        assertEquals(listOf("LifeHelper.exe", "app", "my notes.txt", "runtime"), home.list()!!.sorted())

        // Something still holding a file of the old build: nothing changes, and it still opens.
        val again = oldCopy("Other Folder")
        val failed = update(again, closeSeconds = 2, holdOpen = File(again, "runtime/old.dll"))
        assertTrue(failed.contains("failed"), failed)
        assertTrue(File(again, "app/old.jar").isFile, "the old build is back")
        assertTrue(File(again, "runtime/old.dll").isFile)
        assertFalse(File(again, "app/new.jar").exists())
        assertFalse(File(again, "app.old").exists())
    }

    @Test fun theUpdatesPageDraws() {
        val base = serve { list(it, release("build-97", it, body = "Add a sidebar for the PC"), release("build-96", it, body = "Group unsure journal links by person")) }
        runBlocking { Updates.check(manual = true, api = base, b = Updates.Build(95, "owner/app")) }
        val platform = DesktopPlatform(Ollama("http://fake") { _, _, _ -> 500 to "" })
        val out = File("build/screens").apply { mkdirs() }
        androidx.compose.ui.ImageComposeScene(560, 820, androidx.compose.ui.unit.Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(app.lifehelper.ui.LocalPlatform provides platform) {
                app.lifehelper.ui.theme.LifeHelperTheme {
                    androidx.compose.foundation.layout.Column {
                        platform.UpdateBadge(compact = false)
                        platform.UpdatesCard()
                    }
                }
            }
        }.use { scene ->
            scene.render(0)
            val png = scene.render(500_000_000).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
            File(out, "pc-updates.png").writeBytes(png)
            assertTrue(png.size > 1000)
        }
    }
}
