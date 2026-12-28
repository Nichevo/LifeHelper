package app.lifehelper.core

import app.lifehelper.core.Toolkit.Basis
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolkitTest {
    private val today = 20_000L
    private val library = Library.parse(File("../app/src/main/assets/library/library.json").readText()).associateBy { it.id }

    private fun check(day: Long, energy: Int, pleasant: Int, word: String? = null) =
        FeelingCheck("$day$energy$pleasant", day, 1040, day * 100_000 + 50_000, energy, pleasant, word)

    private fun log(id: String, day: Long, helped: Int?) = PracticeLog(id, day, day * 100_000 + 60_000, helped)

    private val drained = check(today, -60, -50, "Drained")

    @Test fun recordsHowEachToolWent() {
        val state = JournalState(
            practiceLogs = listOf(log("slow-breathing", today - 9, 5), log("slow-breathing", today - 2, 3), log("slow-breathing", today - 1, null), log("tipp", today, null)),
            unpacks = listOf(Unpack("u1", today - 4, 4, howItWent = "better"), Unpack("u2", today - 3, 5, howItWent = "same"), Unpack("u3", today, 6)),
            thoughtRecords = listOf(ThoughtRecord("t1", today, 7, before = 8, after = 4), ThoughtRecord("t2", today, 8, before = 5, after = 6), ThoughtRecord("t3", today, 9)),
        )
        val r = Toolkit.records(state)
        assertEquals(setOf("slow-breathing", "tipp", Toolkit.UNPACK, Toolkit.THOUGHT), r.keys)
        assertEquals(4.0, r.getValue("slow-breathing").helped)
        assertEquals(today - 1, r.getValue("slow-breathing").last.day)
        assertNull(r.getValue("slow-breathing").last.helped)
        assertNull(r.getValue("tipp").helped)
        assertEquals(3.5, r.getValue(Toolkit.UNPACK).helped)
        // Down by four counts as a lot, and up as not at all.
        assertEquals(listOf(null, 1, 5), r.getValue(Toolkit.THOUGHT).times.map { it.helped })
    }

    @Test fun offersWhatHelpedOnDaysLikeThis() {
        val low = listOf(3L, 6L, 9L, 12L)
        val state = JournalState(
            feelings = low.map { check(today - it, -40, -40) } + check(today - 20, 60, -60) + check(today - 21, 60, -60) + drained,
            practiceLogs = listOf(
                log("self-compassion-break", today - 3, 5), log("self-compassion-break", today - 6, 4),
                log("control-circle", today - 9, 3), log("control-circle", today - 12, 4),
                // Went better, but on days that felt different.
                log("tipp", today - 20, 5), log("tipp", today - 21, 5),
            ),
        )
        assertEquals(Toolkit.Offer("self-compassion-break", drained, Basis.BEST), Toolkit.offer(state, library, today))
        val only = state.copy(practiceLogs = state.practiceLogs.filter { it.practiceId == "self-compassion-break" })
        assertEquals(Basis.HELPED, Toolkit.offer(only, library, today)?.basis)
        // Once used after the check-in, it makes way for the next one.
        val used = state.copy(practiceLogs = state.practiceLogs + log("self-compassion-break", today, 4))
        assertEquals(Toolkit.Offer("control-circle", drained, Basis.HELPED), Toolkit.offer(used, library, today))
    }

    @Test fun offersOneMadeForTheFeelingWithNothingToGoOn() {
        val state = JournalState(feelings = listOf(drained))
        assertEquals(Toolkit.Offer("wind-down", drained, Basis.MADE_FOR), Toolkit.offer(state, library, today))
        val meh = state.copy(practiceLogs = listOf(log("wind-down", today - 30, 1)))
        assertEquals(Toolkit.UNPACK, Toolkit.offer(meh, library, today)?.id)
        val noWord = JournalState(feelings = listOf(check(today, 50, -50)))
        assertEquals("slow-breathing", Toolkit.offer(noWord, library, today)?.id)
    }

    @Test fun offersNothingWithoutACheckInOrForAGoodFeeling() {
        assertNull(Toolkit.offer(JournalState(), library, today))
        assertNull(Toolkit.offer(JournalState(feelings = listOf(check(today - 1, -60, -50, "Drained"))), library, today))
        assertNull(Toolkit.offer(JournalState(feelings = listOf(check(today, -50, 60, "Calm"))), library, today))
        assertNull(Toolkit.offer(JournalState(feelings = listOf(check(today, -50, 60))), library, today))
    }

    @Test fun everyToolLeadsSomewhereReal() {
        val skills = library.values.filter { it.type == ItemType.PRACTICE }.map { it.id }
        val tools = listOf(Toolkit.UNPACK, Toolkit.THOUGHT, Toolkit.WORRY, Toolkit.CARDS, Toolkit.PARTNER)
        (skills + tools).forEach { id ->
            val after = Toolkit.after(id, JournalState(), library)
            assertEquals(2, after.size, "after $id")
            assertFalse(id in after)
            assertTrue(after.all { it in skills || it in tools }, "after $id: $after")
        }
        library.values.filter { it.type == ItemType.LEARN }.forEach { idea ->
            val after = Toolkit.after(idea.id, JournalState(), library)
            assertTrue(after.isNotEmpty() && after.all { it in skills }, "after ${idea.id}: $after")
        }
    }

    @Test fun leavesOutWhatHasNotHelped() {
        val state = JournalState(practiceLogs = listOf(log("clear-meaning", today - 2, 1), log("clear-meaning", today - 3, 2)))
        assertEquals(listOf("slow-breathing"), Toolkit.after(Toolkit.UNPACK, state, library))
    }

    @Test fun aLogCanBeTakenBack() {
        val a = log("tipp", today, 4)
        val state = Journal.logPractice(JournalState(practiceLogs = listOf(log("tipp", today - 1, 4))), a)
        assertEquals(listOf(today - 1), Journal.unlogPractice(state, a).practiceLogs.map { it.day })
    }
}
