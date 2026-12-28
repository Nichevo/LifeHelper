package app.lifehelper.desktop

import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class GpuPauseTest {
    private val now = Instant.parse("2026-12-28T05:00:00Z").toEpochMilli()

    @Test fun anEmptyOrUnreadableFileIsAPauseWithTheDefaults() {
        listOf("", "not json", "\uFEFF{}").forEach { t ->
            val p = assertNotNull(GpuPause.parse(t, now), t)
            assertEquals("another program", p.by)
            assertTrue(p.now && p.unload)
            assertNull(p.until)
        }
    }

    @Test fun thePauseFileSaysWhoWhyAndUntilWhen() {
        val p = assertNotNull(GpuPause.parse("""{"by":"Forge","reason":"Render job","until":"2026-12-28T07:00:00Z","now":false,"unload":false}""", now))
        assertEquals("Forge", p.by)
        assertEquals("Render job", p.reason)
        assertEquals(Instant.parse("2026-12-28T07:00:00Z").toEpochMilli(), p.until)
        assertFalse(p.now || p.unload)
        // Epoch seconds and milliseconds both work.
        assertEquals(now + 60_000, GpuPause.parse("""{"until":${(now + 60_000) / 1000}}""", now)!!.until)
        assertEquals(now + 60_000, GpuPause.parse("""{"until":${now + 60_000}}""", now)!!.until)
        // Once until has passed, it isn't a pause any more.
        assertNull(GpuPause.parse("""{"until":"2026-12-28T04:00:00Z"}""", now))
    }

    private fun dir(): File = Files.createTempDirectory("gpu").toFile()

    private class Http : Ollama.Http {
        val calls = mutableListOf<Pair<String, String?>>()
        var cancels = 0
        override fun call(url: String, body: String?, timeoutMs: Int): Pair<Int, String> {
            calls += url to body
            return if (url.endsWith("/api/tags")) 200 to """{"models":[{"name":"m"}]}""" else 200 to """{"response":"Hi"}"""
        }
        override fun cancel() { cancels++ }
    }

    @Test fun aPauseStopsTheAiUnloadsItsModelAndTheRulesCarryOn() = runBlocking {
        val d = dir()
        var t = now
        val gpu = GpuPause(d) { t }
        gpu.setObey(true)
        val http = Http()
        val ollama = Ollama("http://fake", gpu, http)
        ollama.refresh()
        assertEquals("Hi", ollama.generate("x", 10, 0f))
        val state = { Json.parseToJsonElement(File(d, "gpu-state.json").readText()).jsonObject }
        assertEquals("lifehelper", state()["app"]!!.jsonPrimitive.content)
        assertFalse(state()["busy"]!!.jsonPrimitive.boolean)
        // Forge reads calls as the number going now.
        assertEquals(0, state()["calls"]!!.jsonPrimitive.content.toInt())

        File(d, "gpu-pause.json").writeText("""{"by":"Forge","reason":"Game"}""")
        assertNotNull(gpu.check())
        assertEquals(1, http.cancels)
        val unload = http.calls.last()
        assertTrue(unload.second!!.contains("\"keep_alive\":0") && unload.second!!.contains("\"model\":\"m\""), unload.second)
        assertFalse(ollama.ready())
        val before = http.calls.size
        assertNull(ollama.generate("x", 10, 0f))
        assertEquals(before, http.calls.size, "nothing is sent while paused")
        assertTrue(state()["paused"]!!.jsonPrimitive.boolean)
        assertEquals("Forge", state()["pausedBy"]!!.jsonPrimitive.content)

        // Resumes when the file goes.
        var resumed = false
        gpu.onResume = { resumed = true }
        File(d, "gpu-pause.json").delete()
        t += 2_000
        assertNull(gpu.check())
        assertTrue(resumed)
        assertTrue(ollama.ready())
        assertFalse(state()["paused"]!!.jsonPrimitive.boolean)
    }

    @Test fun withTheSettingOffAPauseIsSeenButNotObeyed() = runBlocking {
        val d = dir()
        val gpu = GpuPause(d) { now }
        gpu.setObey(false)
        File(d, "gpu-pause.json").writeText("{}")
        assertNull(gpu.check())
        val s = Json.parseToJsonElement(File(d, "gpu-state.json").readText()).jsonObject
        assertTrue(s["pauseIgnored"]!!.jsonPrimitive.boolean)
        assertFalse(s["paused"]!!.jsonPrimitive.boolean)
        gpu.setObey(true)
        assertTrue(gpu.paused)
    }

    @Test fun anExpiredPauseFileIsMarkedForTidying() {
        val d = dir()
        val gpu = GpuPause(d) { now }
        gpu.setObey(true)
        File(d, "gpu-pause.json").writeText("""{"until":"2026-12-28T04:00:00Z"}""")
        assertNull(gpu.check())
        val s = Json.parseToJsonElement(File(d, "gpu-state.json").readText()).jsonObject
        assertTrue(s["pauseFileExpired"]!!.jsonPrimitive.boolean)
    }
}
