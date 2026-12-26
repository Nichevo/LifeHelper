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

    private fun serve(latest: String): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/repos/owner/app/releases/latest") { ex ->
            val body = latest.toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        s.createContext("/download/LifeHelper-build-90-windows.zip") { ex ->
            ex.sendResponseHeaders(200, zipBytes.size.toLong()); ex.responseBody.use { it.write(zipBytes) }
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    @AfterTest fun stop() { server?.stop(0) }

    private fun latest(base: String, digest: String? = "sha256:$sha", withZip: Boolean = true, tag: String = "build-90"): String {
        val apk = """{"name":"LifeHelper-$tag.apk","size":5,"browser_download_url":"$base/download/x.apk"}"""
        val msi = """{"name":"LifeHelper-$tag.msi","size":5,"browser_download_url":"$base/download/x.msi"}"""
        val zip = """{"name":"LifeHelper-build-90-windows.zip","size":${zipBytes.size},"browser_download_url":"$base/download/LifeHelper-build-90-windows.zip"""" +
            (digest?.let { ""","digest":"$it"""" } ?: "") + "}"
        val assets = if (withZip) "$apk,$msi,$zip" else "$apk,$msi"
        return """{"tag_name":"$tag","html_url":"https://example.com/releases/$tag","assets":[$assets]}"""
    }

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

    @Test fun aReleaseCountsOnlyOnceItHasThePcZip() {
        val r = Updates.parseLatest(latest("https://x"))
        assertNotNull(r)
        assertEquals(90, r.number)
        assertEquals("LifeHelper-build-90-windows.zip", r.zipName)
        assertEquals(zipBytes.size.toLong(), r.size)
        assertEquals(sha, r.sha256)
        assertNull(Updates.parseLatest(latest("https://x", withZip = false)), "an installer alone isn't used")
        assertNull(Updates.parseLatest(latest("https://x", tag = "v2")))
        assertNull(Updates.parseLatest(latest("https://x", digest = null))?.sha256)
    }

    @Test fun onlyANewerBuildIsOffered() = runBlocking {
        val base = serve(latest("http://placeholder"))
        assertEquals(90, Updates.check(base, Updates.Build(89, "owner/app"))?.number)
        assertEquals(90, Updates.view.value.available?.number)
        assertNull(Updates.check(base, Updates.Build(90, "owner/app")))
        assertNull(Updates.view.value.available)
        assertNull(Updates.check(base, Updates.Build(0, "")), "a copy built by hand doesn't ask")
    }

    @Test fun theDownloadIsCheckedBeforeItIsUsed() = runBlocking {
        val base = serve("{}")
        val dir = Files.createTempDirectory("lh-update").toFile()
        val good = Updates.parseLatest(latest(base))!!
        val file = Updates.download(good, dir)
        assertNotNull(file)
        assertTrue(zipBytes.contentEquals(file.readBytes()))
        assertFalse(File(dir, file.name + ".part").exists())

        val tampered = good.copy(sha256 = "0".repeat(64))
        assertNull(Updates.download(tampered, dir))
        assertNotNull(Updates.view.value.message)
        assertFalse(Updates.verify(file, good.copy(size = 5, sha256 = null)))
        assertTrue(Updates.verify(file, good.copy(sha256 = null)))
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
        assertFalse(script.contains("msiexec"))
    }

    /** The real swap, with PowerShell. Runs where the tests run on Windows (the CI's Windows job). */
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

        fun update(home: File, holdOpen: File? = null): String {
            val zip = zipOf(File(base, "new.zip"), mapOf("LifeHelper.exe" to exeBytes, "app/new.jar" to "new".toByteArray(), "runtime/new.dll" to "new".toByteArray()))
            val staged = File(home, Updates.STAGING)
            val names = Updates.unpack(zip, staged)
            val log = File(base, "update.log").apply { delete() }
            val app = ProcessBuilder("ping", "-n", "3", "127.0.0.1").redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            val script = File(base, "update.ps1").apply { writeText(Updates.swapScript(app.pid(), home, staged, names, "LifeHelper.exe", 90, log)) }
            val held = holdOpen?.let { java.io.RandomAccessFile(it, "r") }
            try {
                Updates.runScript(script)
                val until = System.currentTimeMillis() + 90_000
                while (System.currentTimeMillis() < until && !(log.exists() && log.readText().contains("Done"))) Thread.sleep(250)
            } finally {
                held?.close()
            }
            assertTrue(log.exists() && log.readText().contains("Done"), "the swap finished: " + (if (log.exists()) log.readText() else "no log"))
            assertFalse(app.isAlive)
            return log.readText()
        }

        val home = oldCopy("Some Folder")
        val log = update(home)
        assertTrue(log.contains("Updated to build 90"), log)
        assertTrue(File(home, "app/new.jar").isFile)
        assertFalse(File(home, "app/old.jar").exists())
        assertTrue(File(home, "runtime/new.dll").isFile)
        assertEquals("someone else's file", File(home, "my notes.txt").readText())
        assertFalse(File(home, Updates.STAGING).exists())
        assertEquals(listOf("LifeHelper.exe", "app", "my notes.txt", "runtime"), home.list()!!.sorted())

        // Something still holding a file of the old build: nothing changes, and it still opens.
        val again = oldCopy("Other Folder")
        val failed = update(again, holdOpen = File(again, "runtime/old.dll"))
        assertTrue(failed.contains("failed"), failed)
        assertTrue(File(again, "app/old.jar").isFile, "the old build is back")
        assertTrue(File(again, "runtime/old.dll").isFile)
        assertFalse(File(again, "app/new.jar").exists())
        assertFalse(File(again, "app.old").exists())
    }

    @Test fun theUpdatesPageDraws() {
        val base = serve(latest("http://placeholder"))
        runBlocking { Updates.check(base, Updates.Build(Updates.build.number.coerceAtLeast(1), "owner/app")) }
        val platform = DesktopPlatform(Ollama("http://fake") { _, _, _ -> 500 to "" })
        val out = File("build/screens").apply { mkdirs() }
        androidx.compose.ui.ImageComposeScene(560, 700, androidx.compose.ui.unit.Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(app.lifehelper.ui.LocalPlatform provides platform) {
                app.lifehelper.ui.theme.LifeHelperTheme { platform.UpdatesCard() }
            }
        }.use { scene ->
            scene.render(0)
            val png = scene.render(500_000_000).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
            File(out, "pc-updates.png").writeBytes(png)
            assertTrue(png.size > 1000)
        }
    }
}
