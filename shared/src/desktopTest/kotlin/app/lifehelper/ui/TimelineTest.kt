package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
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
import app.lifehelper.data.TextStore
import app.lifehelper.ui.theme.LifeHelperTheme
import java.io.File
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/** The PC's Timeline screen: drawn at several window sizes, and used with a mouse and keys. Pictures go to build/screens. */
class TimelineTest {
    private class MemoryStore : TextStore {
        var text: String? = null
        override fun read() = text
        override fun write(text: String) { this.text = text }
        override fun delete() { text = null }
    }

    private val asked = mutableListOf<String>()

    private inner class Pc : Platform {
        override val deviceName = "PC"
        override fun countryCode() = "NZ"
        override val canCall = false
        override fun call(number: String) = Unit
        override fun text(number: String) = Unit
        override fun share(text: String, title: String) = Unit
        override fun copy(text: String, confirmation: String) = Unit
        override fun toast(text: String) = Unit
        override val hasNotes = true
        @Composable override fun RemindersCard() = Unit
        @Composable override fun WidgetsCard() = Unit
        @Composable override fun AiCard() = Unit
        @Composable override fun DataCard() = Unit
        @Composable override fun noteWriter(): (String) -> Unit = { q -> asked += q }
        @Composable override fun notesOn(day: Long): List<NotePeek> =
            Repo.state.value.noteReadings.filter { it.day == day }.map { NotePeek(day, "Snapped over the dishes. It was never about the dishes. I'd been awake since four.", it.noteTitle!!) {} }
    }

    private val out = File("build/screens").apply { mkdirs() }

    @BeforeTest fun data() {
        val assets = File("../app/src/main/assets/library")
        Repo.init(MemoryStore(), File(assets, "library.json").readText(), File(assets, "cards.json").readText())
        Repo.update { sample() }
        Navigation.timelineDay.value = null
    }

    @AfterTest fun clear() {
        Repo.update { JournalState() }
        Navigation.request.value = null
        Navigation.timelineDay.value = null
        Navigation.openMe(MePage.INSIGHTS)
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

    private fun timeline(name: String, width: Int, height: Int, use: (ImageComposeScene) -> Unit = {}) {
        Navigation.request.value = Navigation.GoTab(Tab.TIMELINE)
        ImageComposeScene(width, height, Density(1f)) {
            CompositionLocalProvider(LocalPlatform provides Pc()) { LifeHelperTheme { AppShell() } }
        }.use { scene ->
            scene.render(0)
            scene.render(500_000_000)
            use(scene)
            val png = scene.render(2_000_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(out, "$name.png").writeBytes(png)
            assertTrue(png.size > 1000, "$name drew nothing")
        }
    }

    private fun ImageComposeScene.click(x: Float, y: Float) {
        sendPointerEvent(PointerEventType.Move, Offset(x, y))
        sendPointerEvent(PointerEventType.Press, Offset(x, y))
        sendPointerEvent(PointerEventType.Release, Offset(x, y))
        render(1_000_000_000)
        render(1_500_000_000)
    }

    @Test fun drawsAtEachWindowSize() {
        Navigation.timelineDay.value = Repo.today() - 13
        timeline("timeline-1920", 1920, 1040)
        timeline("timeline-1440", 1440, 810)
        timeline("timeline-1110", 1110, 720)
        timeline("timeline-2560", 2560, 1380)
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
        assertEquals(1, asked.size)
    }
}
