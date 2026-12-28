package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import app.lifehelper.ai.Assistant
import app.lifehelper.core.Safety
import app.lifehelper.ui.screens.JournalScreen
import app.lifehelper.ui.screens.MapScreen
import app.lifehelper.ui.screens.MeScreen
import app.lifehelper.ui.screens.TimelineScreen
import app.lifehelper.ui.screens.TodayScreen
import app.lifehelper.ui.screens.ToolsScreen
import app.lifehelper.ui.theme.Palette

/**
 * The tabs: today's check-in, every tool by need, what the app has noticed, and you. The ones with
 * an [instead] need more than that: a big window, or for the journal a device that can read the
 * person's own notes. Anywhere else shows that page in their place.
 */
enum class Tab(val label: String, val instead: MePage? = null) {
    TODAY("Today"), JOURNAL("Journal", MePage.ENTRIES), TIMELINE("Timeline", MePage.PATTERNS), MAP("Map", MePage.WEB), TOOLS("Tools"), INSIGHTS("Insights"), ME("Me");

    companion object {
        /** The four that fit any screen. */
        val everywhere: List<Tab> = entries.filter { it.instead == null }
    }
}

/** The tabs there's room for here. The journal also fits a window half as wide, to sit beside the app the notes are written in. */
@Composable
internal fun tabsHere(): List<Tab> {
    val big = isVeryWide()
    val journal = isWide() && LocalPlatform.current.hasNotes
    return Tab.entries.filter { t -> if (t == Tab.JOURNAL) journal else t.instead == null || big }
}

/** True when the phone is unfolded (or any window at least 600dp wide). */
@Composable
fun isWide(): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp

@Composable
fun AppShell() {
    var picked by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var openTool by rememberSaveable { mutableStateOf<String?>(null) }
    // Goes up each time something opens a tool from elsewhere, so it starts fresh rather than
    // showing the finished state from last time.
    var toolVisit by rememberSaveable { mutableIntStateOf(0) }
    val goToTool = { id: String ->
        openTool = id
        toolVisit++
        picked = Tab.TOOLS
    }
    // Keeps what each tab was showing, such as a half-written answer, while another tab or Panic help is open.
    val kept = rememberSaveableStateHolder()
    val wide = isWide()
    // A big PC window gets the slim dark rail, and screens laid out to fill the rest.
    val big = isVeryWide()
    val tabs = tabsHere()
    // A tab that needs a bigger window comes back when the window is made big again.
    val instead = picked.instead.takeIf { picked !in tabs }
    LaunchedEffect(instead) { if (instead != null) Navigation.openMe(instead) }
    val tab = instead?.tab ?: picked
    val nav by Navigation.request.collectAsState()
    LaunchedEffect(nav) {
        when (val n = nav) {
            Navigation.CheckIn -> picked = Tab.TODAY
            Navigation.Week -> { Navigation.openMe(MePage.WEEK); picked = Tab.INSIGHTS }
            is Navigation.Practice -> goToTool(n.id)
            Navigation.ToolsHome -> { openTool = null; picked = Tab.TOOLS }
            Navigation.Lean -> { Navigation.openMe(MePage.PROFILES); picked = Tab.INSIGHTS }
            is Navigation.GoTab -> picked = n.tab
            // A big window has the whole map instead of the web's page.
            is Navigation.Me -> if (big && n.page == MePage.WEB) picked = Tab.MAP else { Navigation.openMe(n.page); picked = n.page.tab }
            Navigation.Panic -> if (Navigation.panic.value == null) Navigation.panic.value = "widget"
            null -> {}
        }
        Navigation.request.value = null
    }
    val panic by Navigation.panic.collectAsState()
    val openPanic = { Navigation.panic.value = "app" }
    val panicSource = panic
    if (panicSource != null) {
        PanicHelpScreen(panicSource) { Navigation.panic.value = null }
        return
    }
    val jumping by Navigation.jumpOpen.collectAsState()
    if (jumping) JumpDialog { Navigation.jumpOpen.value = false }
    val modelSafety by Assistant.safety.collectAsState()
    if (modelSafety != Safety.Level.NONE) SafetyDialog(modelSafety) { Assistant.dismissSafety() }
    val platform = LocalPlatform.current
    val content: @Composable (PaddingValues) -> Unit = { padding ->
        kept.SaveableStateProvider(tab.name) {
            when (tab) {
                Tab.TODAY -> TodayScreen(wide = wide, padding = padding, onOpenPractice = goToTool, onPanic = openPanic)
                Tab.JOURNAL -> JournalScreen(padding, onOpenPractice = goToTool)
                Tab.TIMELINE -> TimelineScreen(padding)
                Tab.MAP -> MapScreen(padding, onOpenPractice = goToTool)
                Tab.TOOLS -> key(toolVisit) { ToolsScreen(padding, openId = openTool, onOpen = { openTool = it }) }
                Tab.INSIGHTS -> MeScreen(padding, onOpenPractice = goToTool, section = Tab.INSIGHTS)
                Tab.ME -> MeScreen(padding, onOpenPractice = goToTool, section = Tab.ME)
            }
        }
    }
    val pickTab = { t: Tab ->
        if (t == Tab.TOOLS && tab == Tab.TOOLS) { openTool = null; Navigation.toolsNeed.value = null }
        picked = t
    }

    // One layout for both screens of the foldable, so opening or closing the phone keeps the content
    // (and anything being typed) in place. Only the navigation moves.
    Scaffold(
        containerColor = Palette.Ground,
        bottomBar = {
            if (!wide) Column {
                platform.UpdateBadge(compact = false)
                NavigationBar(containerColor = Palette.Card) {
                    Tab.everywhere.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { pickTab(t) },
                            icon = { Dot(tab == t) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().background(Palette.Ground)) {
            // The PC keeps its rail in a smaller window, so nothing moves when it's put beside another app.
            if (big || (wide && platform.hasNotes)) {
                DarkRail(tabs, tab, pickTab, openPanic)
            } else if (wide) {
                NavigationRail(containerColor = Palette.Card, header = { platform.UpdateBadge(compact = true) }) {
                    Tab.everywhere.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { pickTab(t) },
                            icon = { Dot(tab == t) },
                            label = { Text(t.label) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    RailFooter(tab)
                }
            }
            // Shrinks above the keyboard so the box being typed in stays in view.
            Box(Modifier.weight(1f).consumeWindowInsets(padding).imePadding()) { content(padding) }
        }
    }
}

@Composable
private fun Dot(selected: Boolean) {
    Box(
        Modifier.size(10.dp).clip(CircleShape)
            .background(if (selected) Palette.Teal else Palette.Line),
    )
}
