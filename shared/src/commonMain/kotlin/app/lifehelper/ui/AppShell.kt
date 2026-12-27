package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ai.Assistant
import app.lifehelper.core.Safety
import app.lifehelper.data.Repo
import app.lifehelper.ui.screens.MeScreen
import app.lifehelper.ui.screens.TodayScreen
import app.lifehelper.ui.screens.ToolsScreen
import app.lifehelper.ui.theme.Palette

/** The four tabs: today's check-in, every tool by need, what the app has noticed, and you. */
enum class Tab(val label: String) { TODAY("Today"), TOOLS("Tools"), INSIGHTS("Insights"), ME("Me") }

/** True when the phone is unfolded (or any window at least 600dp wide). */
@Composable
fun isWide(): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp

@Composable
fun AppShell() {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var openTool by rememberSaveable { mutableStateOf<String?>(null) }
    // Goes up each time something opens a tool from elsewhere, so it starts fresh rather than
    // showing the finished state from last time.
    var toolVisit by rememberSaveable { mutableIntStateOf(0) }
    val goToTool = { id: String ->
        openTool = id
        toolVisit++
        tab = Tab.TOOLS
    }
    // Keeps what each tab was showing, such as a half-written answer, while another tab or Panic help is open.
    val kept = rememberSaveableStateHolder()
    val wide = isWide()
    // A big PC window gets a sidebar that names every tool, in place of the four-tab rail.
    val sidebar = isVeryWide()
    val nav by Navigation.request.collectAsState()
    LaunchedEffect(nav) {
        when (val n = nav) {
            Navigation.CheckIn -> tab = Tab.TODAY
            Navigation.Week -> { Navigation.openMe(MePage.WEEK); tab = Tab.INSIGHTS }
            is Navigation.Practice -> goToTool(n.id)
            Navigation.ToolsHome -> { openTool = null; tab = Tab.TOOLS }
            Navigation.Lean -> { Navigation.openMe(MePage.PROFILES); tab = Tab.INSIGHTS }
            is Navigation.GoTab -> tab = n.tab
            is Navigation.Me -> { Navigation.openMe(n.page); tab = n.page.tab }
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
                Tab.TOOLS -> key(toolVisit) { ToolsScreen(padding, openId = openTool, onOpen = { openTool = it }) }
                Tab.INSIGHTS -> MeScreen(padding, onOpenPractice = goToTool, section = Tab.INSIGHTS)
                Tab.ME -> MeScreen(padding, onOpenPractice = goToTool, section = Tab.ME)
            }
        }
    }
    val pickTab = { t: Tab ->
        if (t == Tab.TOOLS && tab == Tab.TOOLS) { openTool = null; Navigation.toolsNeed.value = null }
        tab = t
    }

    // One layout for both screens of the foldable, so opening or closing the phone keeps the content
    // (and anything being typed) in place. Only the navigation moves.
    Scaffold(
        containerColor = Palette.Ground,
        bottomBar = {
            if (!wide) Column {
                platform.UpdateBadge(compact = false)
                NavigationBar(containerColor = Palette.Card) {
                    Tab.entries.forEach { t ->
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
            if (sidebar) {
                Sidebar(tab, if (tab == Tab.TOOLS) openTool else null, pickTab)
            } else if (wide) {
                NavigationRail(containerColor = Palette.Card, header = { platform.UpdateBadge(compact = true) }) {
                    Tab.entries.forEach { t ->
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

/**
 * The PC's sidebar: the four tabs, your pinned tools, then every tool under its need, so
 * nothing is more than one click away.
 */
@Composable
private fun Sidebar(tab: Tab, openTool: String?, onTab: (Tab) -> Unit) {
    val state by Repo.state.collectAsState()
    val items = Toolbox.all()
    val byId = items.associateBy { it.id }
    Column(Modifier.width(260.dp).fillMaxHeight().background(Palette.Card)) {
        ScrollPane(
            Modifier.weight(1f).fillMaxWidth(),
            padding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
            spacing = 1.dp,
        ) {
            Row(
                Modifier.fillMaxWidth().background(Palette.Ground, RoundedCornerShape(50)).tappable { Navigation.jumpOpen.value = true }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Go to anything", color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("Ctrl K", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            LocalPlatform.current.UpdateBadge(compact = false)
            SideHeading("")
            Tab.entries.forEach { t -> SideItem(t.label, null, tab == t && (t != Tab.TOOLS || openTool == null)) { onTab(t) } }
            val pins = state.settings.pinnedTools.mapNotNull { byId[it] }
            if (pins.isNotEmpty()) {
                SideHeading("Pinned")
                pins.forEach { item -> SideItem(item.title, item.need.color, openTool == item.id) { Toolbox.open(item) } }
            }
            Need.entries.forEach { need ->
                val inNeed = items.filter { it.need == need }
                if (inNeed.isEmpty()) return@forEach
                SideHeading(need.title)
                val first = inNeed.filter { it.kind == ToolItem.Kind.TOOL }.ifEmpty { inNeed.take(3) }
                first.forEach { item -> SideItem(item.title, need.color, openTool == item.id) { Toolbox.open(item) } }
                val rest = inNeed.size - first.size
                if (rest > 0) {
                    SideItem("${if (need == Need.LEARN) "All" else "+ $rest"} ${if (need == Need.LEARN) "${inNeed.size} ideas" else "skills and ideas"} ›", null, false, muted = true) {
                        Navigation.toolsNeed.value = need
                        Navigation.request.value = Navigation.ToolsHome
                    }
                }
            }
        }
        // Settings and sync stay in view however far the tool list scrolls.
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
        SideFooter(tab)
    }
}

@Composable
private fun SideHeading(text: String) {
    Text(
        text.uppercase(), color = Palette.Muted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 3.dp),
    )
}

@Composable
private fun SideItem(text: String, dot: Color?, selected: Boolean, muted: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (selected) Palette.TealSoft else Color.Transparent)
            .tappable(onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (dot != null) Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(dot))
        Text(
            text, fontSize = 13.sp,
            color = if (selected) Palette.TealDeep else if (muted) Palette.Muted else Palette.Ink,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun Dot(selected: Boolean) {
    Box(
        Modifier.size(10.dp).clip(CircleShape)
            .background(if (selected) Palette.Teal else Palette.Line),
    )
}
