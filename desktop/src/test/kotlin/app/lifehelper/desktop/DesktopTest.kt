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
import kotlinx.coroutines.launch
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

    @Test fun thePinLocksAndUnlocksAndOnlyItsHashIsKept() {
        try {
            PcLock.set("2468")
            assertTrue(PcLock.isSet)
            assertFalse(File(DataDir.dir, "prefs.properties").readText().contains("2468"))
            PcLock.start()
            assertTrue(PcLock.locked.value)
            assertFalse(PcLock.unlock("1357"))
            assertTrue(PcLock.locked.value)
            assertTrue(PcLock.unlock("2468"))
            assertFalse(PcLock.locked.value)

            // A short look at another window doesn't lock it; a longer time away does.
            PcLock.setMinutes(5)
            PcLock.wentAway(now = 1_000_000)
            PcLock.cameBack(now = 1_000_000 + 4 * 60_000)
            assertFalse(PcLock.locked.value)
            PcLock.wentAway(now = 2_000_000)
            PcLock.cameBack(now = 2_000_000 + 5 * 60_000)
            assertTrue(PcLock.locked.value)
        } finally {
            PcLock.clear()
        }
        PcLock.start()
        assertFalse(PcLock.locked.value)
    }

    @Test fun pcRemindersComeOnceAtTheirTimeAndNotLongAfter() {
        val state = app.lifehelper.core.JournalState()
        val monday = java.time.LocalDateTime.parse("2026-12-21T08:31")
        val earlier = java.time.LocalDateTime.parse("2026-12-21T07:00")
        assertEquals(listOf(app.lifehelper.core.ReminderKind.MORNING), PcReminders.due(state, monday) { earlier })
        assertEquals(emptyList(), PcReminders.due(state, monday) { monday })
        // Missed by more than an hour (the PC was asleep): it waits for tomorrow.
        assertEquals(emptyList(), PcReminders.due(state, java.time.LocalDateTime.parse("2026-12-21T09:45")) { earlier })
        val sunday = java.time.LocalDateTime.parse("2026-12-27T19:05")
        assertEquals(listOf(app.lifehelper.core.ReminderKind.WEEKLY), PcReminders.due(state, sunday) { sunday.minusHours(1) })

        val shown = mutableListOf<app.lifehelper.core.ReminderKind>()
        PcReminders.setOn(false)
        PcReminders.tick(state, java.time.LocalDateTime.now(), Repo.today()) { shown += it }
        assertTrue(shown.isEmpty())
        // Turning them on doesn't send the ones from earlier today.
        PcReminders.setOn(true)
        PcReminders.tick(state, java.time.LocalDateTime.now(), Repo.today()) { shown += it }
        assertTrue(shown.isEmpty())
        PcReminders.setOn(false)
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
        val ollama = Ollama("http://fake", http = http)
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
        assertEquals("qwen3:8b", Ollama("http://fake", http = http).model.value)
    }

    @Test fun ollamaNotRunningOrEmptyMeansTheRulesCarryOn() = runBlocking {
        val http = FakeOllama(tags = null)
        val ollama = Ollama("http://fake", http = http)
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

    @Test fun aNewNoteGoesToTheVaultTheNotesAreIn() {
        val vault = File(DataDir.dir, "vault-links/My vault").apply { mkdirs() }
        val journal = File(vault, "Life/Journal").apply { mkdirs() }
        assertEquals(null, Obsidian.vaultOf(journal), "a plain folder isn't a vault")
        File(vault, ".obsidian").mkdirs()
        assertEquals(vault.absoluteFile, Obsidian.vaultOf(journal))
        assertEquals(vault.absoluteFile, Obsidian.vaultOf(vault))
        val top = Obsidian.newNoteLink(vault.absoluteFile, vault, "How was it?", 20_000)
        assertTrue(top.startsWith("obsidian://new?vault=My%20vault&name=2024-10-04%20How%20was%20it&content="), top)
        val inside = Obsidian.newNoteLink(vault.absoluteFile, journal, "How was it?", 20_000)
        assertTrue("&file=Life%2FJournal%2F2024-10-04%20How%20was%20it&" in inside, inside)
        java.net.URI(top)
        java.net.URI(inside)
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
        File(vault, "Daily/${today.minusDays(1)}.md").writeText("# Evening\nHad an argument with [[Partner]] about plans. I felt hurt and ignored.\nLater [[Friend B]] called.\n\nA friend texted and I felt left out.")
        File(vault, "Daily/${today.minusDays(2)}.md").writeText("My boss moved the deadline again. So frustrated.\n\n[[Friend B]] and I laughed a lot, felt calm.\n\nMy friend came round and I felt cared for.")
        File(vault, "Daily/${today.minusDays(400)}.md").apply { writeText("My boss was furious.") }
            .setLastModified(System.currentTimeMillis() - 400L * 86_400_000)
        File(vault, "Templates").mkdirs()
        File(vault, "Templates/Daily.md").writeText("My partner and I argued.")
        File(vault, ".obsidian").mkdirs()
        File(vault, ".obsidian/notes.md").writeText("My partner and I argued.")
        // Written a while ago, so they aren't taken for notes still being written.
        listOf(1L, 2L).forEach { File(vault, "Daily/${today.minusDays(it)}.md").setLastModified(System.currentTimeMillis() - it * 3_600_000) }
        assertEquals(2, Notes.readFolder(vault, Repo.today() - 60).size)

        Repo.update { app.lifehelper.core.ProfileLogic.addPerson(it, app.lifehelper.core.Person("p1", "Partner", app.lifehelper.core.PersonRole.PARTNER)) }
        Repo.update { app.lifehelper.core.ProfileLogic.addPerson(it, app.lifehelper.core.Person("p2", "Friend A", app.lifehelper.core.PersonRole.FRIEND)) }
        Notes.choose(vault)
        runBlocking { kotlinx.coroutines.withTimeout(10_000) { Notes.view.first { !it.reading && it.notesRead > 0 } } }
        val v = Notes.view.value
        // Partner by name and "my boss" are clear, so they go straight in; "a friend" with one friend saved is asked about.
        assertEquals(listOf("Friend A", "Friend A"), v.suggestions.map { it.link.personName })
        assertTrue(v.suggestions.none { it.sure })
        assertEquals(2, Repo.state.value.journalLinks.count { it.approved && it.auto })
        assertEquals(2, v.justAdded.size)
        assertEquals(listOf("Friend B" to 2), v.names)
        assertEquals("Daily/${today.minusDays(1)}.md", v.latest?.path)
        draw("pc-desk", 1600, 900) { AppShell() }
        // The timeline shows the picked day's own note, until it's taken out.
        val noteDay = Repo.today() - 1
        assertEquals(listOf("Daily/${today.minusDays(1)}.md"), Notes.on(noteDay).map { it.path })
        assertTrue(Notes.on(Repo.today()).isEmpty())
        app.lifehelper.ui.Navigation.timelineDay.value = noteDay
        app.lifehelper.ui.Navigation.request.value = app.lifehelper.ui.Navigation.GoTab(app.lifehelper.ui.Tab.TIMELINE)
        draw("pc-timeline", 1600, 900) { AppShell() }
        Notes.takeOutReading(app.lifehelper.core.JournalNotes.readingId("Daily/${today.minusDays(1)}.md"))
        assertTrue(Notes.on(noteDay).isEmpty())
        Notes.restoreReadings()
        // The Journal follows along: a note saved in Obsidian is there again within a few seconds,
        // but nothing is saved about it while it may still be half written.
        runBlocking {
            val following = launch(kotlinx.coroutines.Dispatchers.Default) { Notes.follow() }
            val before = Notes.view.value.saves
            val mine = File(vault, "Daily/$today.md")
            mine.writeText("# Quiet evening\nPartner cooked and I felt cared for. So tired after work that I hardly spoke, and nobody minded.")
            kotlinx.coroutines.withTimeout(10_000) { Notes.view.first { it.saves > before } }
            following.cancel()
            assertEquals("Daily/$today.md", Notes.view.value.latest?.path)
            assertTrue(Notes.all().any { it.text == mine.readText() })
            Notes.refresh().join()
            assertTrue(Repo.state.value.noteReadings.none { it.day == Repo.today() })
            assertTrue(Repo.state.value.journalLinks.none { it.day == Repo.today() })
        }
        app.lifehelper.ui.Navigation.request.value = app.lifehelper.ui.Navigation.GoTab(app.lifehelper.ui.Tab.JOURNAL)
        draw("pc-journal", 1600, 900) { AppShell() }
        draw("pc-notes", 600, 1700) {
            Column(Modifier.background(Palette.Ground).padding(16.dp)) { platform.NotesCard() }
        }
        Notes.undoJustAdded()
        runBlocking { Notes.refresh().join() }
        assertEquals(0, Repo.state.value.journalLinks.count { it.approved })
        assertEquals(2, Notes.view.value.suggestions.size, "undone links aren't added or asked about again")
        // One tap settles the whole group.
        Repo.update { st -> app.lifehelper.core.JournalNotes.addAll(st, Notes.view.value.suggestions.map { it.link }) }
        runBlocking { Notes.refresh().join() }
        assertTrue(Notes.view.value.suggestions.isEmpty())
        assertEquals(2, Repo.state.value.journalLinks.count { it.approved && !it.auto })
        draw("pc-me", 640, 3000) { MeScreen(PaddingValues(), {}) }
        PcReminders.setOn(true)
        draw("pc-cards", 560, 3400) {
            Column(Modifier.background(Palette.Ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                platform.RemindersCard()
                platform.AiCard()
                SyncCard()
                platform.DataCard()
            }
        }
        PcReminders.setOn(false)
        PcLock.set("2468")
        PcLock.start()
        draw("pc-locked", 900, 600) { androidx.compose.foundation.layout.Box { AppShell(); PcLockScreen() } }
        PcLock.clear()

        // LifeData's feed folder in a stand-in Dropbox: only the day files there are read, and only their minutes kept.
        val home = tempDir()
        val feed = File(home, "Dropbox/Apps/LifeData/feed").apply { mkdirs() }
        File(home, "Dropbox/Apps/LifeData/exports").mkdirs()
        File(home, "Dropbox/Apps/LifeData/exports/all.geojson").writeText("{}")
        (1..9).forEach { i ->
            val d = today.minusDays(i.toLong())
            File(feed, "$d.json").writeText(
                """{"date":"$d","minutes":{"Home":${600 + i * 10},"Work":${if (i % 7 < 5) 480 else 0},"Social":${if (i % 2 == 0) 200 else 30}},"visits":[{"place":"Somewhere","from":"09:00","to":"17:00"}]}""",
            )
        }
        File(feed, "notes.txt").writeText("not a day")
        assertEquals(feed, TimeFeed.find(home, emptyMap()))
        val firstRead = TimeFeed.readFolder(feed)
        assertEquals(9, firstRead.days.size)
        assertEquals(setOf("Home", "Work", "Social"), firstRead.days.flatMap { it.minutes.keys }.toSet())
        assertTrue(TimeFeed.readFolder(feed).days.isEmpty(), "unchanged files aren't read again")
        TimeFeed.choose(feed)
        runBlocking { kotlinx.coroutines.withTimeout(10_000) { TimeFeed.view.first { !it.reading && it.files > 0 } } }
        assertEquals(9, Repo.state.value.timeDays.size)
        draw("pc-time", 600, 1500) {
            Column(Modifier.background(Palette.Ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { platform.TimeCard() }
        }
        TimeFeed.stop(forgetDays = true)
        assertTrue(Repo.state.value.timeDays.isEmpty())

        // The swap with HealthDashboard: its folder is found, its stress file read, and the mood file written only once sharing is on.
        val swap = File(home, "Dropbox/Apps/HealthDashboard/lifehelper").apply { mkdirs() }
        assertEquals(swap, HealthExchange.find(home, emptyMap()))
        val stressDays = (1..8).joinToString(",") { i ->
            """{"date":"${today.minusDays(i.toLong())}","stressHighMin":${if (i % 2 == 0) 140 else 25},"hrv":${30 + i},"restingHr":55,"readiness":${60 + i}}"""
        }
        File(swap, app.lifehelper.core.Health.STRESS_FILE).writeText("""{"from":"HealthDashboard","version":1,"days":[$stressDays]}""")
        HealthExchange.choose(swap)
        runBlocking { kotlinx.coroutines.withTimeout(10_000) { HealthExchange.view.first { !it.busy && it.stressDays != null } } }
        assertEquals(8, Repo.state.value.healthDays.size)
        val moodFile = File(swap, app.lifehelper.core.Health.MOOD_FILE)
        assertTrue(!moodFile.exists(), "no mood leaves until sharing is on")
        Repo.update { app.lifehelper.core.Journal.logMood(it, app.lifehelper.core.MoodLog(Repo.today() - 1, 1L, 4)) }
        HealthExchange.share(true)
        runBlocking { kotlinx.coroutines.withTimeout(10_000) { HealthExchange.view.first { it.wroteAt > 0 } } }
        assertTrue(HealthExchange.view.value.moodDays > 0)
        assertTrue(moodFile.readText().contains("\"checkins\""))
        draw("pc-health", 600, 1500) {
            Column(Modifier.background(Palette.Ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { platform.HealthCard() }
        }
        HealthExchange.share(false)
        runBlocking { kotlinx.coroutines.withTimeout(10_000) { while (moodFile.exists()) kotlinx.coroutines.delay(50) } }
        HealthExchange.stop(forgetDays = true)
        assertTrue(Repo.state.value.healthDays.isEmpty())
    }
}
