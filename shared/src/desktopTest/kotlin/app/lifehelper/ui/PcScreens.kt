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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import app.lifehelper.core.JournalState
import app.lifehelper.data.Repo
import app.lifehelper.data.TextStore
import app.lifehelper.ui.theme.LifeHelperTheme
import java.io.File
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/** A PC with nothing of its own, for tests that draw the app in a big window. */
open class TestPc : Platform {
    /** Questions sent to the notes app. */
    val asked = mutableListOf<String>()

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
    @Composable override fun noteWriter(): ((String) -> Unit)? = { q -> asked += q }
}

private class MemoryStore : TextStore {
    var text: String? = null
    override fun read() = text
    override fun write(text: String) { this.text = text }
    override fun delete() { text = null }
}

/** Starts the app's data afresh, with [state] in it. */
fun startWith(state: () -> JournalState) {
    val assets = File("../app/src/main/assets/library")
    Repo.init(MemoryStore(), File(assets, "library.json").readText(), File(assets, "cards.json").readText())
    Repo.update { state() }
    resetPlaces()
}

/** Forgets where the last test left the app. */
fun resetPlaces() {
    Navigation.request.value = null
    Navigation.timelineDay.value = null
    Navigation.mapNode.value = null
    Navigation.journalNote.value = null
    Navigation.toolsNeed.value = null
    Navigation.openMe(MePage.INSIGHTS)
    Navigation.openMe(MePage.HOME)
}

/** Draws the whole app on [tab] to build/screens/[name].png, after [use] has clicked about in it. */
fun drawApp(name: String, tab: Tab, width: Int, height: Int, platform: Platform, use: (ImageComposeScene) -> Unit = {}) {
    Navigation.request.value = Navigation.GoTab(tab)
    ImageComposeScene(width, height, Density(1f)) {
        CompositionLocalProvider(LocalPlatform provides platform) { LifeHelperTheme { AppShell() } }
    }.use { scene ->
        scene.render(0)
        scene.render(500_000_000)
        use(scene)
        scene.render(2_000_000_000)
        val png = scene.render(3_000_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File("build/screens").apply { mkdirs() }.resolve("$name.png").writeBytes(png)
        assertTrue(png.size > 1000, "$name drew nothing")
    }
}

fun ImageComposeScene.click(x: Float, y: Float) {
    sendPointerEvent(PointerEventType.Move, Offset(x, y))
    sendPointerEvent(PointerEventType.Press, Offset(x, y))
    sendPointerEvent(PointerEventType.Release, Offset(x, y))
    render(1_000_000_000)
    render(1_500_000_000)
}

/**
 * Clicks the first thing on screen with these words on it, or this description. Each computer's
 * font takes different room, so this finds things that a fixed spot would miss.
 */
fun ImageComposeScene.tap(words: String) = tap("\"$words\"") { it == words }

fun ImageComposeScene.tap(what: String, fits: (String) -> Boolean) {
    fun find(node: SemanticsNode): SemanticsNode? {
        val said = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        return if (said.any(fits) && !node.boundsInRoot.isEmpty) node else node.children.firstNotNullOfOrNull(::find)
    }
    val spot = semanticsOwners.firstNotNullOfOrNull { find(it.unmergedRootSemanticsNode) }?.boundsInRoot?.center
    assertNotNull(spot, "$what isn't on the screen")
    click(spot.x, spot.y)
}

/** Types into whatever has the cursor. */
fun ImageComposeScene.type(text: String) {
    text.forEach { c -> sendKeyEvent(typed(c)) }
    render(1_600_000_000)
    render(1_800_000_000)
}

private val keyboard = object : java.awt.Component() {}

@OptIn(InternalComposeUiApi::class)
private fun typed(c: Char) = KeyEvent(
    Key.Unknown, KeyEventType.Unknown, codePoint = c.code,
    nativeEvent = java.awt.event.KeyEvent(keyboard, java.awt.event.KeyEvent.KEY_TYPED, 0, 0, java.awt.event.KeyEvent.VK_UNDEFINED, c),
)
