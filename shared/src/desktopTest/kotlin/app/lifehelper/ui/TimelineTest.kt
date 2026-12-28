package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import app.lifehelper.core.Entry
import app.lifehelper.core.EntryTags
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.JournalState
import app.lifehelper.core.NoteReading
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.PracticeLog
import app.lifehelper.core.Profile
import app.lifehelper.core.Unpack
import app.lifehelper.data.Repo
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The PC's Timeline screen: drawn at several window sizes, and used with a mouse and keys. Pictures go to build/screens. */
class TimelineTest {
    private val pc = object : TestPc() {
        @Composable override fun notesOn(day: Long): List<NotePeek> =
            Repo.state.value.noteReadings.filter { it.day == day }.map { NotePeek(day, "Snapped over the dishes. It was never about the dishes. I'd been awake since four.", it.noteTitle!!) {} }
    }

    @BeforeTest fun data() = startWith { sample() }

    @AfterTest fun clear() {
        Repo.update { JournalState() }
        resetPlaces()
    }

    /** [weeks] weeks with two hard patches, each after bad nights, and better days outside. */
    private fun sample(weeks: Int = 8): JournalState {
        val today = Repo.today()
        val first = today - weeks * 7 + 1
        val dips = listOf(today - 38..today - 33, today - 14..today - 10)
        val checks = (first..today).filter { it % 6 != 1L }.flatMap { d ->
            val low = dips.any { d in it }
            val poorNight = dips.any { d in it.first - 2..it.first + 1 }
            val outside = !low && (today - d) % 9 in 0L..2L
            val p = if (low) -75 else (25 * sin(d / 5.0) + if (outside) 50 else 5).toInt()
            val who = when {
                d == today - 13 || d == today - 34 -> listOf("Parent")
                d % 4 == 0L -> listOf("Partner")
                d % 11 == 0L && d < today - 23 -> listOf("Friend A")
                else -> emptyList()
            }
            val tags = who + listOfNotNull("Slept badly".takeIf { poorNight }, "Outdoors".takeIf { outside }, "Work stress".takeIf { low && d % 2 == 0L }, "Busy day".takeIf { d % 13 < 3 })
            listOfNotNull(
                FeelingCheck("s$d", d, 18 * 60, d * 100_000, if (low) 60 else if (outside) -30 else 10, p, word = if (low) "Anxious" else if (outside) "Calm" else null, tags = tags),
                if (low) FeelingCheck("t$d", d, 21 * 60, d * 100_000 + 1, -50, -60, word = "Drained") else null,
            )
        }
        val skills = Repo.library.filter { it.id in setOf("slow-breathing", "soft-startup", "wind-down") }.map { it.id }
        return JournalState(
            feelings = checks,
            profile = Profile(people = listOf(Person("1", "Partner", PersonRole.PARTNER), Person("2", "Friend A", PersonRole.FRIEND), Person("3", "Parent", PersonRole.FAMILY))),
            entries = listOf(6L, 13L, 20L, 41L).map { Entry("e$it", today - it, 1, "x", 3, 3, text = "A sentence written in the app, " + "and more ".repeat(it.toInt())) },
            noteReadings = (0..52).filter { it % 3 == 0 || it == 13 }.map { NoteReading("n$it", today - it, "Note $it", EntryTags(themes = if (it % 9 == 0) listOf("conflict") else emptyList())) },
            practiceLogs = listOf(36L to 4, 25L to 3, 12L to 5, 8L to 4).mapIndexed { i, (ago, helped) -> PracticeLog(skills[i % skills.size], today - ago, 1, helped) },
            unpacks = listOf(Unpack("u", today - 11, 1), Unpack("v", today - 46, 1)),
        )
    }

    private fun timeline(name: String, width: Int, height: Int, use: (ImageComposeScene) -> Unit = {}) = drawApp(name, Tab.TIMELINE, width, height, pc, use)

    @Test fun drawsAtEachWindowSize() {
        Navigation.timelineDay.value = Repo.today() - 13
        timeline("timeline-1920", 1920, 1040)
        timeline("timeline-1440", 1440, 810)
        timeline("timeline-1110", 1110, 720)
        timeline("timeline-2560", 2560, 1380)
    }

    @Test fun timeFromLifeDataGetsItsOwnLane() {
        val today = Repo.today()
        // Finished days only, as LifeData sends them: weekdays at work, more time out on the good days.
        val days = (today - 55..today - 1).map { d ->
            val weekday = Math.floorMod(d + 3, 7) < 5
            val social = if (d % 3 == 0L) 200 else 40
            val work = if (weekday) 480 else 0
            val gym = if (d % 4 == 0L) 60 else 0
            app.lifehelper.core.TimeDay(d, mapOf("Home" to 1440 - work - social - gym - 10, "Work" to work, "Social" to social, "Exercise" to gym, "Shops" to 10).filterValues { it > 0 })
        }
        Repo.update { app.lifehelper.core.TimeSpent.merge(it, days) }
        val lanes = app.lifehelper.core.Timeline.lanes(Repo.state.value, Repo.byId, app.lifehelper.core.Timeline.Span.WEEKS, today)
        assertEquals(listOf("Home", "Work", "Social", "Exercise"), lanes.timeGroups)
        assertTrue(lanes.time.isNotEmpty() && (today - 1) in lanes.busy)
        Navigation.timelineDay.value = today - 3
        timeline("timeline-time-1920", 1920, 1040)
        timeline("timeline-time-1110", 1110, 720)
    }

    @Test fun bodyStressFromHealthDashboardGetsItsOwnLane() {
        val today = Repo.today()
        // The ring's readings: a busier stretch now and then, as most weeks have.
        val days = (today - 55..today - 1).map { d ->
            val busy = Math.floorMod(d, 9) < 2
            app.lifehelper.core.HealthDay(d, stressMin = if (busy) 170 else 30 + Math.floorMod(d * 37, 50).toInt(), recoveryMin = 45, hrv = if (busy) 29 else 40, restingHr = 54, readiness = if (busy) 63 else 79)
        }
        Repo.update { app.lifehelper.core.Health.merge(it, days) }
        val lanes = app.lifehelper.core.Timeline.lanes(Repo.state.value, Repo.byId, app.lifehelper.core.Timeline.Span.WEEKS, today)
        assertTrue(lanes.body.isNotEmpty() && (today - 1) in lanes.busy)
        val busyDay = (today - 10..today - 1).first { Math.floorMod(it, 9) < 2 }
        assertTrue(app.lifehelper.core.Health.dayLine(Repo.state.value, busyDay, lanes.bodyHigh)!!.endsWith("More high stress than most of your days."))
        Navigation.timelineDay.value = busyDay
        timeline("timeline-body-1920", 1920, 1040)
        timeline("timeline-body-1110", 1110, 720)
        Repo.update { app.lifehelper.core.Health.forget(it) }
    }

    @Test fun eachSpanDraws() {
        timeline("timeline-week", 1920, 1040) { it.click(1205f, 44f) }
        Repo.update { sample(weeks = 30) }
        timeline("timeline-all", 1920, 1040) { it.click(1395f, 44f) }
    }

    @Test fun drawsWithNothingSavedYetAndAfterAFewDays() {
        Repo.update { JournalState() }
        timeline("timeline-empty", 1600, 900)
        Repo.update { sample(weeks = 1) }
        timeline("timeline-few-days", 1600, 900)
    }

    @OptIn(InternalComposeUiApi::class)
    @Test fun aClickPicksTheDayUnderItAndTheArrowsMoveOn() {
        timeline("timeline-picked", 1920, 1040) { scene ->
            scene.click(700f, 400f)
            val day = assertNotNull(Navigation.timelineDay.value)
            scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown))
            scene.render(1_600_000_000)
            assertTrue(Navigation.timelineDay.value!! > day)
            scene.sendKeyEvent(KeyEvent(Key.DirectionLeft, KeyEventType.KeyDown))
            scene.render(1_700_000_000)
            assertTrue(Navigation.timelineDay.value!! <= day)
        }
    }

    @Test fun aSmallerWindowShowsPatternsInstead() {
        timeline("timeline-unfolded", 840, 900)
        assertEquals(MePage.PATTERNS, Navigation.insightsPage.value)
        assertNull(Navigation.request.value)
    }

    @Test fun whatStandsOutShowsItsDaysAndTheMouseNamesTheDayUnderIt() {
        timeline("timeline-marked", 1920, 1040) {
            it.click(700f, 985f)
            it.sendPointerEvent(PointerEventType.Move, Offset(560f, 500f))
            it.render(1_600_000_000)
        }
    }

    @Test fun theDaysQuestionCanBeWrittenAboutInObsidian() {
        Navigation.timelineDay.value = Repo.today() - 13
        timeline("timeline-asked", 1920, 1040) { it.click(1600f, 980f) }
        assertEquals(1, pc.asked.size)
    }
}
