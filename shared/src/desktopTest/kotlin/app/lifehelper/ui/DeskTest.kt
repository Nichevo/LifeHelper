package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import app.lifehelper.core.Entry
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.JournalState
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.Profile
import app.lifehelper.core.QuickStack
import app.lifehelper.data.Repo
import app.lifehelper.data.TextStore
import app.lifehelper.ui.theme.LifeHelperTheme
import java.io.File
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/** The PC's Today screen: drawn at several window sizes, and used with a mouse. Pictures go to build/screens. */
class DeskTest {
    private class MemoryStore : TextStore {
        var text: String? = null
        override fun read() = text
        override fun write(text: String) { this.text = text }
        override fun delete() { text = null }
    }

    private val asked = mutableListOf<String>()

    private inner class Pc(val notes: Boolean) : Platform {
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
        @Composable override fun noteWriter(): ((String) -> Unit)? = if (notes) { q -> asked += q } else null
        @Composable override fun lastNote() = if (!notes) null else
            NotePeek(Repo.today() - 2, "I said I was fine and then went quiet for an hour. I think I wanted to be asked twice.") {}
    }

    private val out = File("build/screens").apply { mkdirs() }

    @BeforeTest fun data() {
        val assets = File("../app/src/main/assets/library")
        Repo.init(MemoryStore(), File(assets, "library.json").readText(), File(assets, "cards.json").readText())
        Repo.update { sample() }
        Navigation.request.value = null
    }

    @AfterTest fun clear() {
        Repo.update { JournalState() }
        Navigation.request.value = null
    }

    /** Eight weeks of check-ins, better on days outside, with a few people in them. */
    private fun sample(): JournalState {
        val today = Repo.today()
        val checks = (today - 55 until today).filter { it % 5 != 2L }.map { d ->
            val outside = d % 2 == 0L
            val p = (35 * sin(d / 6.0) + if (outside) 35 else -25).toInt().coerceIn(-90, 90)
            val who = when { d > today - 6 && d % 2 == 0L -> listOf("Partner"); d == today - 1 -> listOf("Parent"); d in today - 30..today - 25 -> listOf("Friend A"); else -> emptyList() }
            FeelingCheck("s$d", d, 18 * 60, d * 100_000, if (outside) -20 else 45, p, word = if (p > 0) "Calm" else "Anxious", tags = who + if (outside) listOf("Outdoors") else emptyList())
        }
        return JournalState(
            feelings = checks,
            profile = Profile(people = listOf(Person("1", "Partner", PersonRole.PARTNER), Person("2", "Friend A", PersonRole.FRIEND), Person("3", "Parent", PersonRole.FAMILY))),
            entries = listOf(Entry("e1", today - 4, 1, "x", 3, 3, text = "A sentence written in the app.")),
        )
    }

    private fun desk(name: String, width: Int, height: Int, notes: Boolean = true, use: (ImageComposeScene) -> Unit = {}) {
        ImageComposeScene(width, height, Density(1f)) {
            CompositionLocalProvider(LocalPlatform provides Pc(notes)) { LifeHelperTheme { AppShell() } }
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
        desk("desk-1920", 1920, 1040)
        desk("desk-1440", 1440, 810)
        desk("desk-1110", 1110, 720)
        desk("desk-1240", 1240, 880)
        desk("desk-2560", 2560, 1380)
        desk("desk-no-notes", 1600, 900, notes = false)
    }

    @Test fun drawsWithNothingSavedYet() {
        Repo.update { JournalState() }
        desk("desk-empty", 1600, 900, notes = false)
    }

    @Test fun everyKindOfQuestionDrawsOnTheDarkPanel() {
        val today = Repo.today()
        // Answers or skips the day's set one at a time, drawing each as it comes.
        repeat(6) { i ->
            desk("desk-question-$i", 1600, 900)
            val q = QuickStack.build(Repo.state.value, Repo.library, Repo.byId, today)
            q.current?.let { slot -> Repo.update { QuickStack.skip(it, slot, today) } }
        }
    }

    @Test fun aTapOnTheGridSavesACheckInAndOpensItsSteps() {
        val before = Repo.state.value.feelings.size
        // Low in the settled corner of the grid.
        desk("desk-checked-in", 1920, 1040) { it.click(1330f, 640f) }
        val added = Repo.state.value.feelings.drop(before)
        assertEquals(1, added.size)
        assertTrue(added[0].pleasant > 0 && added[0].energy < 0, added.toString())
    }

    @Test fun theMouseReadsOutADayOnTheLine() =
        desk("desk-hover", 1920, 1040) {
            it.sendPointerEvent(PointerEventType.Move, Offset(700f, 900f))
            it.render(1_000_000_000)
        }

    @Test fun aClickOnTheLineOpensThatDayOnTheTimeline() {
        Navigation.timelineDay.value = null
        desk("desk-to-timeline", 1920, 1040) { it.click(700f, 900f) }
        assertTrue(Navigation.timelineDay.value!! in Repo.today() - 40..Repo.today() - 25, "${Navigation.timelineDay.value}")
        Navigation.timelineDay.value = null
    }

    @Test fun aQuestionCanBeWrittenAboutInObsidian() {
        val slot = QuickStack.build(Repo.state.value, Repo.library, Repo.byId, Repo.today()).current!!
        desk("desk-asked", 1920, 1040) { it.click(240f, 712f) }
        assertEquals(listOf(slot.item.text), asked)
    }

    @Test fun withTheQuestionsDoneThereIsSomethingToWriteAbout() {
        Repo.update { QuickStack.pause(it, Repo.today()) }
        val before = Repo.state.value.shown
        desk("desk-write", 1920, 1040) { it.click(240f, 712f) }
        assertEquals(1, asked.size)
        // It counts as asked, so the next one is different.
        assertEquals(asked[0], (Repo.state.value.shown.keys - before.keys).single().let { Repo.byId.getValue(it).text })
    }

    @Test fun withoutObsidianTheWritingBoxOpensHere() {
        Repo.update { QuickStack.pause(it, Repo.today()) }
        desk("desk-write-here", 1920, 1040, notes = false) { it.click(200f, 712f) }
        assertTrue(asked.isEmpty())
    }
}
