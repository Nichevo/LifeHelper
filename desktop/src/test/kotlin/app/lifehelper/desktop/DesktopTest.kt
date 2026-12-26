package app.lifehelper.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Repo
import app.lifehelper.ui.AppShell
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.screens.MeScreen
import app.lifehelper.ui.screens.SyncCard
import app.lifehelper.ui.theme.Palette
import app.lifehelper.ui.theme.LifeHelperTheme
import java.io.File
import java.nio.file.Files
import javax.crypto.AEADBadTagException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat

class DesktopTest {
    private fun tempDir(): File = Files.createTempDirectory("lh-desktop").toFile().apply { deleteOnExit() }

    @Test fun theKeyFileProtectorOpensWhatItSealedEvenAfterARestart() {
        val dir = tempDir()
        val plain = "a test entry".toByteArray()
        val sealed = KeyFileProtector(dir).seal(plain)
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("a test entry"))
        assertContentEquals(plain, KeyFileProtector(dir).open(sealed))
    }

    @Test fun anotherKeyCannotOpenIt() {
        val sealed = KeyFileProtector(tempDir()).seal("x".toByteArray())
        assertFailsWith<AEADBadTagException> { KeyFileProtector(tempDir()).open(sealed) }
    }

    @Test fun windowsOwnEncryptionOpensWhatItSealed() {
        if (!DataDir.isWindows) return // runs on the Windows build
        val sealed = WindowsProtector.seal("a test entry".toByteArray())
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("a test entry"))
        assertEquals("a test entry", String(WindowsProtector.open(sealed)))
        assertTrue(defaultProtector() === WindowsProtector)
    }

    @Test fun theStoreSavesSealedAndReadsItBack() {
        val dir = tempDir()
        val store = DesktopStore(dir, "journal.bin", KeyFileProtector(dir))
        assertNull(store.read())
        store.write("""{"entries":[{"text":"a test entry"}]}""")
        val onDisk = File(dir, "journal.bin").readBytes()
        assertFalse(String(onDisk, Charsets.ISO_8859_1).contains("test entry"), "saved in the clear")
        assertFalse(File(dir, "journal.bin.new").exists())
        assertEquals("""{"entries":[{"text":"a test entry"}]}""", store.read())
        store.write("second")
        assertEquals("second", DesktopStore(dir, "journal.bin", KeyFileProtector(dir)).read())
        store.delete()
        assertNull(store.read())
    }

    @Test fun aDamagedFileIsAnErrorNotEmptyData() {
        val dir = tempDir()
        val store = DesktopStore(dir, "journal.bin", KeyFileProtector(dir))
        store.write("something")
        val f = File(dir, "journal.bin")
        val bytes = f.readBytes()
        bytes[bytes.size - 1] = (bytes.last() + 1).toByte()
        f.writeBytes(bytes)
        assertFailsWith<AEADBadTagException> { store.read() }
    }

    @Test fun onlyOneCopyOfTheAppCanHoldTheData() {
        val first = lockDataDir()
        assertNotNull(first)
        try {
            assertNull(lockDataDir())
        } finally {
            first.release()
        }
        lockDataDir()!!.release()
    }

    private class FakeOllama(var tags: Pair<Int, String>?, var answer: Pair<Int, String> = 200 to """{"response":"Hi"}""") : Ollama.Http {
        val calls = mutableListOf<Pair<String, String?>>()
        override fun call(url: String, body: String?, timeoutMs: Int): Pair<Int, String> {
            calls += url to body
            return if (url.endsWith("/api/tags")) tags ?: throw java.net.ConnectException("refused") else answer
        }
    }

    @Test fun ollamaPicksAModelAndAnswers() = runBlocking {
        val http = FakeOllama(200 to """{"models":[{"name":"llama3.1:latest","size":1},{"name":"qwen3:8b"}]}""")
        val ollama = Ollama("http://fake", http)
        ollama.refresh()
        assertEquals(Ollama.State.READY, ollama.state.value)
        assertEquals(listOf("llama3.1:latest", "qwen3:8b"), ollama.models.value)
        assertTrue(ollama.ready())
        ollama.choose("qwen3:8b")
        assertEquals("Hi", ollama.generate("Say hi", 50, 0.2f))
        val (url, body) = http.calls.last()
        assertEquals("http://fake/api/generate", url)
        assertTrue(body!!.contains("\"model\":\"qwen3:8b\"") && body.contains("\"stream\":false") && body.contains("\"num_predict\":50"), body)
        // The choice is kept for next time.
        assertEquals("qwen3:8b", Ollama("http://fake", http).model.value)
    }

    @Test fun ollamaNotRunningOrEmptyMeansTheRulesCarryOn() = runBlocking {
        val http = FakeOllama(tags = null)
        val ollama = Ollama("http://fake", http)
        ollama.refresh()
        assertEquals(Ollama.State.NOT_RUNNING, ollama.state.value)
        assertFalse(ollama.ready())
        assertNull(ollama.generate("x", 10, 0f))
        assertTrue(http.calls.none { it.first.endsWith("/api/generate") })

        http.tags = 200 to """{"models":[]}"""
        ollama.refresh()
        assertEquals(Ollama.State.NO_MODEL, ollama.state.value)
        assertFalse(ollama.ready())

        http.tags = 200 to """{"models":[{"name":"m"}]}"""
        http.answer = 500 to "boom"
        ollama.refresh()
        assertTrue(ollama.ready())
        assertNull(ollama.generate("x", 10, 0f))
    }

    @Test fun theAppStartsAndDrawsWithThePcCards() {
        // Uses the test data folder (lifehelper.home); no Ollama is running here.
        val ollama = startData(KeyFileProtector(DataDir.dir))
        assertTrue(Repo.ready)
        assertTrue(Repo.library.isNotEmpty(), "the prompt library didn't load from the bundled files")
        assertEquals(ollama, Assistant.model)
        Repo.update { it }
        val saved = java.util.concurrent.CountDownLatch(1)
        Repo.whenSaved { saved.countDown() }
        assertTrue(saved.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(File(DataDir.dir, "journal.bin").exists())

        val platform = DesktopPlatform(ollama)
        val out = File("build/screens").apply { mkdirs() }
        fun draw(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
            ImageComposeScene(width, height, Density(1f)) {
                CompositionLocalProvider(LocalPlatform provides platform) { LifeHelperTheme { content() } }
            }.use { scene ->
                scene.render(0)
                val png = scene.render(500_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes
                File(out, "$name.png").writeBytes(png)
                assertTrue(png.size > 1000, "$name drew nothing")
            }
        }
        draw("pc-window", 1240, 860) { AppShell() }

        // A small vault: dated daily notes, a template and Obsidian's own folder, which are skipped.
        val vault = tempDir()
        val today = java.time.LocalDate.now()
        File(vault, "Daily").mkdirs()
        File(vault, "Daily/${today.minusDays(1)}.md").writeText("# Evening\nHad an argument with [[Partner]] about plans. I felt hurt and ignored.\nLater [[Friend B]] called.")
        File(vault, "Daily/${today.minusDays(2)}.md").writeText("My boss moved the deadline again. So frustrated.\n\n[[Friend B]] and I laughed a lot, felt calm.")
        File(vault, "Daily/${today.minusDays(400)}.md").apply { writeText("My boss was furious.") }
            .setLastModified(System.currentTimeMillis() - 400L * 86_400_000)
        File(vault, "Templates").mkdirs()
        File(vault, "Templates/Daily.md").writeText("My partner and I argued.")
        File(vault, ".obsidian").mkdirs()
        File(vault, ".obsidian/notes.md").writeText("My partner and I argued.")
        assertEquals(2, Notes.readFolder(vault, Repo.today() - 60).size)

        Repo.update { app.lifehelper.core.ProfileLogic.addPerson(it, app.lifehelper.core.Person("p1", "Partner", app.lifehelper.core.PersonRole.PARTNER)) }
        Notes.choose(vault)
        runBlocking { kotlinx.coroutines.withTimeout(10_000) { Notes.view.first { !it.reading && it.notesRead > 0 } } }
        val v = Notes.view.value
        assertEquals(listOf("Partner", null), v.suggestions.map { it.link.personName })
        assertEquals(listOf("Friend B" to 2), v.names)
        draw("pc-notes", 600, 1700) {
            Column(Modifier.background(Palette.Ground).padding(16.dp)) { platform.NotesCard() }
        }
        Repo.update { st -> app.lifehelper.core.JournalNotes.add(st, v.suggestions[0].link) }
        runBlocking { Notes.refresh().join() }
        assertEquals(1, Notes.view.value.suggestions.size)
        assertEquals(1, Repo.state.value.journalLinks.count { it.approved })
        draw("pc-me", 640, 3000) { MeScreen(PaddingValues()) {} }
        draw("pc-cards", 560, 1900) {
            Column(Modifier.background(Palette.Ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                platform.AiCard()
                SyncCard()
                platform.DataCard()
            }
        }
    }
}
