package app.lifehelper.core

import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncRunTest {
    /** A pretend Dropbox: one app folder, tokens that can be made to expire. */
    private class FakeDropbox : DropboxApi.Http {
        val files = mutableMapOf<String, ByteArray>()
        val calls = mutableListOf<String>()
        var validAccess = "access-1"
        var refreshWorks = true
        var issued = 1

        override fun post(url: String, headers: Map<String, String>, body: ByteArray): DropboxApi.Response {
            val path = Regex("\"path\":\"([^\"]+)\"").find(headers["Dropbox-API-Arg"] ?: "")?.groupValues?.get(1)
            calls += url.substringAfterLast('/') + (path?.let { " $it" } ?: "")
            if (url.endsWith("/oauth2/token")) {
                val form = body.toString(Charsets.UTF_8).split("&").associate {
                    it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8")
                }
                if (form["grant_type"] == "refresh_token" && !refreshWorks) return DropboxApi.Response(400, """{"error":"invalid_grant"}""".toByteArray())
                validAccess = "access-${++issued}"
                val refresh = if (form["grant_type"] == "authorization_code") ""","refresh_token":"refresh-1"""" else ""
                return DropboxApi.Response(200, """{"access_token":"$validAccess","expires_in":14400$refresh}""".toByteArray())
            }
            if (headers["Authorization"] != "Bearer $validAccess") return DropboxApi.Response(401, "expired".toByteArray())
            return when {
                url.endsWith("/files/download") -> files[path]?.let { DropboxApi.Response(200, it) }
                    ?: DropboxApi.Response(409, """{"error_summary":"path/not_found/"}""".toByteArray())
                url.endsWith("/files/upload") -> { files[path!!] = body; DropboxApi.Response(200, "{}".toByteArray()) }
                else -> DropboxApi.Response(404, ByteArray(0))
            }
        }
    }

    private class Device(var state: JournalState) : SyncRun.Data {
        override fun current() = state
        override fun applyMerge(change: (JournalState) -> JournalState) { state = change(state) }
    }

    private val pass = "shared passphrase"
    private fun entry(id: String) = Entry(id = id, day = 10, createdAt = 1, promptId = "p", mood = 3, stress = 2, text = "words $id")

    private fun connected(device: String, other: String, dropbox: FakeDropbox) =
        SyncSetup("key", pass, device, other, refreshToken = "refresh-1", accessToken = dropbox.validAccess, accessExpiresAt = Long.MAX_VALUE)

    @Test fun signInUsesPkceWithoutASecret() {
        val dropbox = FakeDropbox()
        val (pending, url) = SyncRun.startConnect(SyncSetup("my-key", pass))
        assertTrue(url.startsWith("https://www.dropbox.com/oauth2/authorize?client_id=my-key"))
        assertTrue("code_challenge=${DropboxApi.challenge(pending.pendingVerifier!!)}" in url)
        assertTrue("token_access_type=offline" in url && "code_challenge_method=S256" in url)
        val done = SyncRun.finishConnect(pending, " the-code ", DropboxApi("my-key", dropbox), now = 0)
        assertEquals("refresh-1", done.refreshToken)
        assertNull(done.pendingVerifier)
        assertEquals(14_400_000L, done.accessExpiresAt)
    }

    @Test fun theChallengeIsUnpaddedUrlSafeSha256() {
        // Worked out separately with Python's hashlib and base64.urlsafe_b64encode.
        assertEquals("eDDZkmZzSX_jOPCizjeDIYEHmBUlQl-tKYbUIKKf2PQ", DropboxApi.challenge("dBjftJeZ4CVP-mJ0kSoXyJJxHXbcZKBsgPdo1CSd4lM"))
        val v = DropboxApi.newVerifier()
        assertTrue(v.length in 43..128 && v.all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test fun phoneAndPcEndUpWithEachOthersChanges() {
        val dropbox = FakeDropbox()
        val api = DropboxApi("key", dropbox)
        val phone = Device(JournalState(entries = listOf(entry("a"))))
        val pc = Device(JournalState(entries = listOf(entry("b"))))
        var phoneSetup = connected("phone", "pc", dropbox).copy(changedAt = 1)
        var pcSetup = connected("pc", "phone", dropbox).copy(changedAt = 2)

        val first = SyncRun.run(phoneSetup, api, phone, now = 10).also { phoneSetup = it.first }.second
        assertTrue(first.ok)
        assertTrue("hasn't synced yet" in first.message)
        assertNotNull(dropbox.files["/lifehelper-phone.lhsync"])

        val second = SyncRun.run(pcSetup, api, pc, now = 20).also { pcSetup = it.first }.second
        assertTrue(second.tookIn)
        assertEquals(setOf("a", "b"), pc.state.entries.map { it.id }.toSet())

        val third = SyncRun.run(phoneSetup, api, phone, now = 30).also { phoneSetup = it.first }.second
        assertTrue(third.tookIn)
        assertEquals(setOf("a", "b"), phone.state.entries.map { it.id }.toSet())

        // A delete on the phone reaches the PC and doesn't come back.
        phone.state = Journal.deleteEntry(phone.state, "b")
        phoneSetup = phoneSetup.copy(changedAt = 40)
        phoneSetup = SyncRun.run(phoneSetup, api, phone, now = 40).first
        pcSetup = SyncRun.run(pcSetup, api, pc, now = 50).first
        phoneSetup = SyncRun.run(phoneSetup, api, phone, now = 60).first
        assertEquals(listOf("a"), pc.state.entries.map { it.id })
        assertEquals(listOf("a"), phone.state.entries.map { it.id })
    }

    @Test fun onceInStepNothingIsWrittenAgain() {
        val dropbox = FakeDropbox()
        val api = DropboxApi("key", dropbox)
        val phone = Device(JournalState(entries = listOf(entry("a"))))
        val pc = Device(JournalState(entries = listOf(entry("b"))))
        var ps = connected("phone", "pc", dropbox)
        var cs = connected("pc", "phone", dropbox)
        repeat(3) {
            ps = SyncRun.run(ps, api, phone, now = 10L + it).first
            cs = SyncRun.run(cs, api, pc, now = 20L + it).first
        }
        dropbox.calls.clear()
        ps = SyncRun.run(ps, api, phone, now = 100).first
        cs = SyncRun.run(cs, api, pc, now = 101).first
        assertEquals(listOf("download /lifehelper-pc.lhsync", "download /lifehelper-phone.lhsync"), dropbox.calls)
    }

    @Test fun randomAddsAndDeletesOnBothDevicesSettleExactly() {
        // Each sync derives the passphrase key twice on purpose (slow by design), so keep this to a few runs.
        repeat(12) { seed ->
            val rnd = kotlin.random.Random(seed)
            val dropbox = FakeDropbox()
            val api = DropboxApi("key", dropbox)
            val devices = listOf(Device(JournalState()), Device(JournalState()))
            val setups = arrayOf(connected("phone", "pc", dropbox), connected("pc", "phone", dropbox))
            val added = mutableSetOf<String>()
            val deleted = mutableSetOf<String>()
            var clock = 1L
            var next = 0
            repeat(40) {
                val i = rnd.nextInt(2)
                val d = devices[i]
                when (rnd.nextInt(3)) {
                    0 -> { val id = "e${next++}"; d.state = Journal.addEntry(d.state, entry(id)); added += id; setups[i] = setups[i].copy(changedAt = clock) }
                    1 -> d.state.entries.randomOrNull(rnd)?.let { e -> d.state = Journal.deleteEntry(d.state, e.id); deleted += e.id; setups[i] = setups[i].copy(changedAt = clock) }
                    else -> setups[i] = SyncRun.run(setups[i], api, d, clock).first
                }
                clock++
            }
            repeat(3) { for (i in 0..1) setups[i] = SyncRun.run(setups[i], api, devices[i], clock++).first }
            val expected = added - deleted
            assertEquals(expected, devices[0].state.entries.map { it.id }.toSet(), "seed $seed, phone")
            assertEquals(expected, devices[1].state.entries.map { it.id }.toSet(), "seed $seed, pc")
        }
    }

    @Test fun anExpiredAccessTokenIsRenewedQuietly() {
        val dropbox = FakeDropbox()
        val setup = connected("phone", "pc", dropbox)
        dropbox.validAccess = "something newer"
        val (next, outcome) = SyncRun.run(setup, DropboxApi("key", dropbox), Device(JournalState()), now = 5)
        assertTrue(outcome.ok, outcome.message)
        assertEquals(dropbox.validAccess, next.accessToken)
    }

    @Test fun revokedAccessAsksToConnectAgain() {
        val dropbox = FakeDropbox()
        val setup = connected("phone", "pc", dropbox).copy(accessToken = null)
        dropbox.refreshWorks = false
        val (next, outcome) = SyncRun.run(setup, DropboxApi("key", dropbox), Device(JournalState()), now = 5)
        assertFalse(outcome.ok)
        assertFalse(next.connected)
        assertTrue("Connect again" in outcome.message)
    }

    @Test fun aDifferentPassphraseIsExplainedAndNothingIsOverwritten() {
        val dropbox = FakeDropbox()
        val theirs = Sync.encode(Sync.Snapshot("pc", 1, JournalState(entries = listOf(entry("b")))), "another passphrase".toCharArray())
        dropbox.files["/lifehelper-pc.lhsync"] = theirs
        val phone = Device(JournalState(entries = listOf(entry("a"))))
        val (_, outcome) = SyncRun.run(connected("phone", "pc", dropbox), DropboxApi("key", dropbox), phone, now = 5)
        assertFalse(outcome.ok)
        assertTrue("different passphrase" in outcome.message)
        assertNull(dropbox.files["/lifehelper-phone.lhsync"])
        assertEquals(listOf("a"), phone.state.entries.map { it.id })
    }

    @Test fun headerArgumentsStayAscii() {
        val arg = DropboxApi.arg(kotlinx.serialization.json.buildJsonObject { put("path", kotlinx.serialization.json.JsonPrimitive("/é")) })
        assertEquals("""{"path":"/\u00e9"}""", arg)
    }
}
