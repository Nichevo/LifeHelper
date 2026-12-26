package app.lifehelper.desktop

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.use
import kotlinx.coroutines.runBlocking

class UpdatesTest {
    private val msiBytes = ByteArray(200_000) { (it % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(msiBytes).joinToString("") { "%02x".format(it) }
    private var server: HttpServer? = null

    private fun serve(latest: String): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/repos/owner/app/releases/latest") { ex ->
            val body = latest.toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        s.createContext("/download/LifeHelper-build-90.msi") { ex ->
            ex.sendResponseHeaders(200, msiBytes.size.toLong()); ex.responseBody.use { it.write(msiBytes) }
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    @AfterTest fun stop() { server?.stop(0) }

    private fun latest(base: String, digest: String? = "sha256:$sha", withMsi: Boolean = true, tag: String = "build-90"): String {
        val apk = """{"name":"LifeHelper-$tag.apk","size":5,"browser_download_url":"$base/download/x.apk"}"""
        val msi = """{"name":"LifeHelper-build-90.msi","size":${msiBytes.size},"browser_download_url":"$base/download/LifeHelper-build-90.msi"""" +
            (digest?.let { ""","digest":"$it"""" } ?: "") + "}"
        val assets = if (withMsi) "$apk,$msi" else apk
        return """{"tag_name":"$tag","html_url":"https://example.com/releases/$tag","assets":[$assets]}"""
    }

    @Test fun theBuildNumberIsTheLastPartOfTheVersion() {
        assertEquals(87, Updates.buildNumber("1.0.87"))
        assertEquals(0, Updates.buildNumber("1.0.0"))
        assertEquals(0, Updates.buildNumber("dev"))
        assertFalse(Updates.Build(0, "owner/app").canUpdate)
        assertFalse(Updates.Build(87, "").canUpdate)
        assertTrue(Updates.Build(87, "owner/app").canUpdate)
    }

    @Test fun aReleaseCountsOnlyOnceItHasItsInstaller() {
        val r = Updates.parseLatest(latest("https://x"))
        assertNotNull(r)
        assertEquals(90, r.number)
        assertEquals("LifeHelper-build-90.msi", r.msiName)
        assertEquals(msiBytes.size.toLong(), r.size)
        assertEquals(sha, r.sha256)
        assertNull(Updates.parseLatest(latest("https://x", withMsi = false)))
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

    @Test fun theInstallerIsDownloadedAndCheckedBeforeItIsUsed() = runBlocking {
        val base = serve("{}")
        val dir = Files.createTempDirectory("lh-update").toFile()
        val good = Updates.parseLatest(latest(base))!!
        val file = Updates.download(good, dir)
        assertNotNull(file)
        assertTrue(msiBytes.contentEquals(file.readBytes()))
        assertFalse(File(dir, file.name + ".part").exists())

        val tampered = good.copy(sha256 = "0".repeat(64))
        assertNull(Updates.download(tampered, dir))
        assertNotNull(Updates.view.value.message)
        val wrongSize = good.copy(size = 5, sha256 = null)
        assertFalse(Updates.verify(file, wrongSize))
        assertTrue(Updates.verify(file, good.copy(sha256 = null)))
    }

    @Test fun theInstallStepWaitsForTheAppThenOpensItAgain() {
        val script = Updates.installScript(4242, File("C:\\Users\\O'Neil\\Temp\\LifeHelper-build-90.msi"), File("C:\\T\\install.log"), "C:\\Apps\\LifeHelper\\LifeHelper.exe")
        val lines = script.lines()
        assertTrue(lines.any { it == "Wait-Process -Id 4242 -Timeout 120" })
        // A quote in a path is doubled, so PowerShell reads it as part of the path.
        assertTrue(script.contains("'C:\\Users\\O''Neil\\Temp\\LifeHelper-build-90.msi'"), script)
        assertTrue(script.contains("/passive /norestart"))
        val install = lines.indexOfFirst { it.startsWith("Start-Process -FilePath 'msiexec.exe'") }
        val reopen = lines.indexOfFirst { it == "Start-Process -FilePath 'C:\\Apps\\LifeHelper\\LifeHelper.exe'" }
        assertTrue(install in 0 until reopen, script)
        assertTrue(lines[install].endsWith("-Wait"))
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
