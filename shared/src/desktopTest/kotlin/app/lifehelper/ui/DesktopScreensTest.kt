package app.lifehelper.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import app.lifehelper.data.Repo
import app.lifehelper.data.TextStore
import app.lifehelper.ui.screens.MeScreen
import app.lifehelper.ui.screens.ToolsScreen
import app.lifehelper.ui.screens.TodayScreen
import app.lifehelper.ui.theme.LifeHelperTheme
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/**
 * Draws every tab with the shared screens on the JVM, as the Windows app will. Catches a screen
 * that only works on Android. Pictures go to build/screens for a look by eye.
 */
class DesktopScreensTest {
    private class MemoryStore : TextStore {
        var text: String? = null
        override fun read() = text
        override fun write(text: String) { this.text = text }
        override fun delete() { text = null }
    }

    private object TestPlatform : Platform {
        override val deviceName = "PC"
        override fun countryCode() = "NZ"
        override val canCall = false
        override fun call(number: String) = Unit
        override fun text(number: String) = Unit
        override fun share(text: String, title: String) = Unit
        override fun copy(text: String, confirmation: String) = Unit
        override fun toast(text: String) = Unit
        @Composable override fun RemindersCard() = Unit
        @Composable override fun WidgetsCard() = Unit
        @Composable override fun AiCard() = Unit
        @Composable override fun DataCard() = Unit
    }

    private val out = File("build/screens").apply { mkdirs() }

    @BeforeTest fun data() {
        val assets = File("../app/src/main/assets/library")
        Repo.init(MemoryStore(), File(assets, "library.json").readText(), File(assets, "cards.json").readText())
    }

    private fun draw(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
        ImageComposeScene(width, height, Density(1f)) {
            CompositionLocalProvider(LocalPlatform provides TestPlatform) { LifeHelperTheme { content() } }
        }.use { scene ->
            // A couple of frames, so anything started in a LaunchedEffect gets drawn too.
            scene.render(0)
            val image = scene.render(500_000_000)
            val png = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(out, "$name.png").writeBytes(png)
            assertTrue(png.size > 1000, "$name drew nothing")
        }
    }

    private val none = PaddingValues()

    @Test fun theWholeAppDrawsInAPcWindow() = draw("app-wide", 1280, 860) { AppShell() }

    @Test fun theWholeAppDrawsInANarrowWindow() = draw("app-narrow", 420, 900) { AppShell() }

    @Test fun eachTabDraws() {
        draw("today", 600, 2200) { TodayScreen(wide = false, padding = none, onOpenPractice = {}, onPanic = {}) }
        draw("tools", 420, 2200) { ToolsScreen(none, openId = null, onOpen = {}) }
        draw("tools-open", 420, 1400) { ToolsScreen(none, openId = "slow-breathing", onOpen = {}) }
        draw("insights", 420, 1400) { MeScreen(none, {}, Tab.INSIGHTS) }
        draw("me", 600, 3200) { MeScreen(none, {}) }
    }

    @Test fun patternsAndFeelingsShowChangeOverTime() {
        val today = Repo.today()
        var n = 0
        // Six weeks that start tense and ease, with a tag that comes up more often lately.
        val checks = (today - 41..today).flatMap { d ->
            val ease = ((d - (today - 41)) * 3).toInt()
            listOf(8 * 60, 20 * 60).mapIndexed { i, minute ->
                val tags = if ((d + i) % 3 == 0L || (d > today - 14 && i == 0)) listOf("Outdoors") else emptyList()
                app.lifehelper.core.FeelingCheck(
                    "t${n++}", d, minute, d * 100_000 + minute,
                    (60 - ease).coerceIn(-90, 90), (-50 + ease + if (tags.isEmpty()) 0 else 25).coerceIn(-90, 90),
                    word = if (ease < 60) "Anxious" else "Calm", tags = tags,
                )
            }
        }
        Repo.update { it.copy(feelings = checks) }
        // Time from LifeData for the last three weeks: evenings out on the days that went better.
        val time = (today - 21..today - 1).map { d ->
            val out = (app.lifehelper.core.Feelings.dayMood(Repo.state.value, d) ?: 0.0) >= 4.5
            app.lifehelper.core.TimeDay(d, mapOf("Home" to 720, "Work" to if (d % 7 < 5) 470 else 0, "Social" to if (out) 190 else 25))
        }
        Repo.update { app.lifehelper.core.TimeSpent.merge(it, time) }
        // Ring readings from HealthDashboard: more high stress on the harder days.
        val body = (today - 21..today - 1).map { d ->
            val hard = (app.lifehelper.core.Feelings.dayMood(Repo.state.value, d) ?: 5.0) < 4.5
            app.lifehelper.core.HealthDay(d, stressMin = if (hard) 150 else 40, hrv = if (hard) 31 else 42, restingHr = 55, readiness = if (hard) 64 else 78)
        }
        Repo.update { app.lifehelper.core.Health.merge(it, body) }
        draw("patterns-over-time", 420, 3600) { androidx.compose.foundation.layout.Column { PatternsTab(Repo.state.value) } }
        draw("feelings-over-time", 420, 1700) { androidx.compose.foundation.layout.Column { FeelingsWeekTab(Repo.state.value) } }
    }

    @Test fun profilesShowMovementOverTheFirstWeeks() {
        val today = Repo.today()
        var s = app.lifehelper.core.JournalState()
        repeat(3) { i -> s = app.lifehelper.core.ProfileLogic.answerSpectrum(s, Repo.byId.getValue("qq-lens-kind-voice"), 20, 20, 20, today - 30 + i) }
        repeat(6) { i -> s = app.lifehelper.core.ProfileLogic.answerSpectrum(s, Repo.byId.getValue("qq-lens-kind-friend"), 80, 80, 80, today - 12 + 2 * i) }
        Repo.update { s }
        Navigation.openMe(MePage.PROFILES)
        draw("profiles-moving", 420, 1600) { MeScreen(none, {}, Tab.INSIGHTS) }
        Repo.update { app.lifehelper.core.JournalState() }
    }

    @Test fun eachMePageDrawsOnItsOwn() {
        MePage.entries.forEach { page ->
            Navigation.openMe(page)
            draw("me-${page.name.lowercase()}", 420, 1400) { MeScreen(none, {}, page.tab) }
        }
        app.lifehelper.core.Lens.entries.take(3).forEach { lens ->
            Navigation.openMe(MePage.PROFILES, lens)
            draw("me-lens-${lens.name.lowercase()}", 420, 1600) { MeScreen(none, {}, Tab.INSIGHTS) }
        }
        Navigation.openMe(MePage.HOME)
    }

    @Test fun listAndPageSitSideBySideWhenWide() {
        Navigation.openMe(MePage.PROFILES)
        Navigation.request.value = Navigation.GoTab(Tab.INSIGHTS)
        draw("unfolded-insights", 840, 900) { AppShell() }
        Navigation.openMe(MePage.SYNC)
        Navigation.request.value = Navigation.GoTab(Tab.ME)
        draw("pc-big-me", 1400, 900) { AppShell() }
        Navigation.request.value = Navigation.GoTab(Tab.TODAY)
        draw("pc-big-today", 1400, 900) { AppShell() }
        Navigation.request.value = Navigation.GoTab(Tab.TOOLS)
        draw("pc-big-tools", 1400, 900) { AppShell() }
        Navigation.request.value = Navigation.Practice("tool:unpack")
        draw("pc-big-tool-open", 1400, 900) { AppShell() }
        Navigation.request.value = Navigation.GoTab(Tab.TOOLS)
        draw("unfolded-tools", 840, 900) { AppShell() }
        Navigation.request.value = Navigation.GoTab(Tab.INSIGHTS)
        draw("pc-big-insights", 1400, 900) { AppShell() }
        Navigation.openMe(MePage.HOME)
        Navigation.openMe(MePage.INSIGHTS)
    }

    @Test fun goToFindsSettings() {
        draw("jump", 700, 700) { JumpDialog {} }
    }

    @Test fun panicHelpAndTheSafetyCardDrawWithoutCalling() {
        draw("panic", 600, 1400) { PanicHelpScreen("test") {} }
        draw("eat-urge", 600, 1400) { androidx.compose.foundation.layout.Column { app.lifehelper.ui.screens.EatUrgeScreen {} } }
        draw("safety", 600, 1000) { SafetyDialog(app.lifehelper.core.Safety.Level.URGENT) {} }
    }
}
