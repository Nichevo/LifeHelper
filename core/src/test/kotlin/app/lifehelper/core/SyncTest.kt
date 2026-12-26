package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SyncTest {
    private val pass = "correct horse".toCharArray()

    private fun entry(id: String, text: String, day: Long = 10) =
        Entry(id = id, day = day, createdAt = day * 1000, promptId = "p-$id", mood = 3, stress = 2, text = text)

    private fun snap(device: String, at: Long, state: JournalState) = Sync.Snapshot(device, at, state)

    private val start = JournalState(entries = listOf(entry("a", "first"), entry("b", "second")))

    @Test fun firstSyncKeepsEverythingFromBothSides() {
        val phone = start.copy(entries = start.entries + entry("c", "on the phone"))
        val pc = JournalState(entries = listOf(entry("d", "on the pc")))
        val out = Sync.merge(snap("phone", 2, phone), null, snap("pc", 1, pc))
        assertEquals(listOf("a", "b", "c", "d"), out.state.entries.map { it.id })
        assertEquals(0, out.conflicts)
    }

    @Test fun newRecordsFromEachSideAreBothKept() {
        val phone = start.copy(entries = start.entries + entry("c", "phone"))
        val pc = start.copy(entries = start.entries + entry("d", "pc"))
        val out = Sync.merge(snap("phone", 2, phone), start, snap("pc", 3, pc)).state
        assertEquals(listOf("a", "b", "c", "d"), out.entries.map { it.id })
    }

    @Test fun aDeleteOnTheOtherSideIsApplied() {
        val pc = start.copy(entries = start.entries.filterNot { it.id == "a" })
        val out = Sync.merge(snap("phone", 2, start), start, snap("pc", 3, pc)).state
        assertEquals(listOf("b"), out.entries.map { it.id })
    }

    @Test fun aDeleteHereIsNotUndoneByTheOtherSidesOldCopy() {
        val phone = start.copy(entries = start.entries.filterNot { it.id == "a" })
        val out = Sync.merge(snap("phone", 2, phone), start, snap("pc", 3, start)).state
        assertEquals(listOf("b"), out.entries.map { it.id })
    }

    @Test fun anEditWinsOverADeleteSoNothingWrittenIsLost() {
        val phone = Journal.updateEntry(start, "a") { it.copy(text = "first, with more") }
        val pc = start.copy(entries = start.entries.filterNot { it.id == "a" })
        val out = Sync.merge(snap("phone", 2, phone), start, snap("pc", 3, pc)).state
        assertEquals("first, with more", out.entries.first { it.id == "a" }.text)
    }

    @Test fun editsToDifferentDetailsOfOneRecordBothLand() {
        val phone = Journal.updateEntry(start, "a") { it.copy(text = "rewritten") }
        val pc = Journal.updateEntry(start, "a") { it.copy(landed = true) }
        val out = Sync.merge(snap("phone", 2, phone), start, snap("pc", 3, pc))
        val a = out.state.entries.first { it.id == "a" }
        assertEquals("rewritten", a.text)
        assertEquals(true, a.landed)
        assertEquals(0, out.conflicts)
    }

    @Test fun theSameDetailChangedOnBothSidesGoesToTheLaterChange() {
        val phone = Journal.updateEntry(start, "a") { it.copy(text = "phone words") }
        val pc = Journal.updateEntry(start, "a") { it.copy(text = "pc words") }
        val pcLater = Sync.merge(snap("phone", 2, phone), start, snap("pc", 3, pc))
        assertEquals("pc words", pcLater.state.entries.first { it.id == "a" }.text)
        assertEquals(1, pcLater.conflicts)
        val phoneLater = Sync.merge(snap("phone", 4, phone), start, snap("pc", 3, pc))
        assertEquals("phone words", phoneLater.state.entries.first { it.id == "a" }.text)
    }

    @Test fun recordsWithoutIdsMatchByWhatMakesThemOne() {
        val base = WorryMap.rate(JournalState(), "r1", 5, 5, 5, today = 10)
        // Both re-rate the same risk on the same day: one rating, not two.
        val phone = WorryMap.rate(base, "r1", 8, 5, 5, today = 10)
        val pc = WorryMap.rate(base, "r1", 5, 2, 5, today = 10)
        val out = Sync.merge(snap("phone", 2, phone), base, snap("pc", 3, pc)).state
        assertEquals(1, out.worry.ratings.size)
        assertEquals(8, out.worry.ratings[0].worry)
        assertEquals(2, out.worry.ratings[0].likelihood)
    }

    @Test fun moodLogsFromBothDevicesAreAllKept() {
        val phone = Journal.logMood(JournalState(), MoodLog(10, 100, 4))
        val pc = Journal.logMood(JournalState(), MoodLog(10, 200, 2, source = "pc"))
        val out = Sync.merge(snap("phone", 2, phone), JournalState(), snap("pc", 3, pc)).state
        assertEquals(listOf(100L, 200L), out.moodLogs.map { it.createdAt })
    }

    @Test fun setsAndMapsMergeByMember() {
        val base = JournalState(profile = Profile(focus = setOf(FocusArea.STRESS)), shown = mapOf("x" to 1L))
        val phone = base.copy(profile = base.profile.copy(focus = setOf(FocusArea.STRESS, FocusArea.NEEDS)))
        val pc = base.copy(profile = base.profile.copy(focus = emptySet()), shown = mapOf("x" to 1L, "y" to 2L))
        val out = Sync.merge(snap("phone", 2, phone), base, snap("pc", 3, pc)).state
        assertEquals(setOf(FocusArea.NEEDS), out.profile.focus)
        assertEquals(mapOf("x" to 1L, "y" to 2L), out.shown)
    }

    @Test fun aRankingIsKeptWholeNotMixed() {
        val base = JournalState(profile = Profile(themeRanks = listOf("a", "b", "c")))
        val phone = base.copy(profile = base.profile.copy(themeRanks = listOf("b", "a", "c")))
        val pc = base.copy(profile = base.profile.copy(themeRanks = listOf("c", "b", "a")))
        val out = Sync.merge(snap("phone", 2, phone), base, snap("pc", 3, pc)).state
        assertEquals(listOf("c", "b", "a"), out.profile.themeRanks)
    }

    @Test fun deviceSettingsStayWithEachDevice() {
        val phone = JournalState(settings = Settings(widgetPrivate = true))
        val pc = JournalState(settings = Settings(useOnDeviceModel = false, reminders = ReminderSettings(reminders = emptyList())))
        val out = Sync.merge(snap("phone", 2, phone), JournalState(), snap("pc", 3, pc)).state
        assertEquals(Settings(widgetPrivate = true), out.settings)
    }

    @Test fun bothDevicesEndUpTheSameAfterSyncingEachWay() {
        val phone = Journal.updateEntry(start, "a") { it.copy(text = "phone") }.let { Journal.addEntry(it, entry("c", "new")) }
        val pc = Journal.deleteEntry(start, "b").let { Journal.updateEntry(it, "a") { e -> e.copy(landed = false) } }
        val onPhone = Sync.merge(snap("phone", 5, phone), start, snap("pc", 4, pc)).state
        val onPc = Sync.merge(snap("pc", 4, pc), start, snap("phone", 5, phone)).state
        assertEquals(onPhone.entries.sortedBy { it.id }, onPc.entries.sortedBy { it.id })
        assertEquals(listOf("a", "c"), onPhone.entries.map { it.id }.sorted())
    }

    @Test fun aDeleteIsNoticedEvenWhenTheFileThatHadTheRecordWasReplaced() {
        // The PC only ever read the phone's file before "b" reached the phone, but the phone's
        // newer file says it had taken in the PC's data with "b", so dropping "b" was a delete.
        val pc = start
        val phoneNow = Journal.deleteEntry(start, "b")
        val earlierPhone = JournalState(entries = listOf(entry("a", "first")))
        val out = Sync.merge(snap("pc", 1, pc), earlierPhone, Sync.Snapshot("phone", 2, phoneNow, seen = pc)).state
        assertEquals(listOf("a"), out.entries.map { it.id })
    }

    @Test fun aDeleteOfTheOtherDevicesRecordReachesIt() {
        val pc = JournalState(entries = listOf(entry("x", "from the pc")))
        // The phone took in "x", then deleted it, and wrote "a". The PC hasn't merged the phone before.
        val phone = JournalState(entries = listOf(entry("a", "phone")))
        val out = Sync.merge(snap("pc", 1, pc), null, Sync.Snapshot("phone", 3, phone, seen = pc)).state
        assertEquals(listOf("a"), out.entries.map { it.id })
    }

    @Test fun mergingTheSameFileTwiceChangesNothingMore() {
        val phone = start.copy(entries = start.entries + entry("c", "phone"))
        val pc = Sync.Snapshot("pc", 3, start.copy(entries = start.entries + entry("d", "pc")), seen = start)
        val once = Sync.merge(snap("phone", 2, phone), start, pc).state
        val twice = Sync.merge(snap("phone", 2, once), pc.state, pc).state
        assertEquals(once, twice)
    }

    @Test fun snapshotsRoundTripEncrypted() {
        val s = Sync.Snapshot("phone", 42, start, seen = JournalState(entries = listOf(entry("z", "seen"))))
        val bytes = Sync.encode(s, pass)
        assertTrue(!String(bytes, Charsets.ISO_8859_1).contains("first"))
        assertEquals(s, Sync.decode(bytes, pass))
        assertFailsWith<Backup.WrongPassphrase> { Sync.decode(bytes, "wrong passphrase".toCharArray()) }
    }

    @Test fun aBackupFileIsNotTakenForASyncFile() {
        val backup = Backup.encrypt(Journal.encode(start), pass)
        assertFailsWith<Sync.NotASyncFile> { Sync.decode(backup, pass) }
    }

    @Test fun deviceNamesAreChecked() {
        assertEquals("lifehelper-pc.lhsync", Sync.fileName("pc"))
        assertFailsWith<IllegalArgumentException> { Sync.fileName("../x") }
    }
}
