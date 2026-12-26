package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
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
import app.lifehelper.ui.screens.MeScreen
import app.lifehelper.ui.screens.PracticesScreen
import app.lifehelper.ui.screens.TodayScreen
import app.lifehelper.ui.screens.WeekScreen
import app.lifehelper.ui.theme.Palette

enum class Tab(val label: String) { TODAY("Today"), WEEK("Week"), PRACTICES("Practices"), ME("Me") }

/** True when the phone is unfolded (or any window at least 600dp wide). */
@Composable
fun isWide(): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp

@Composable
fun AppShell() {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var openPractice by rememberSaveable { mutableStateOf<String?>(null) }
    // Goes up each time something opens a practice from elsewhere, so it starts fresh rather than
    // showing the finished state from last time.
    var practiceVisit by rememberSaveable { mutableIntStateOf(0) }
    val goToPractice = { id: String ->
        openPractice = id
        practiceVisit++
        tab = Tab.PRACTICES
    }
    // Keeps what each tab was showing, such as a half-written answer, while another tab or Panic help is open.
    val kept = rememberSaveableStateHolder()
    val wide = isWide()
    val nav by Navigation.request.collectAsState()
    LaunchedEffect(nav) {
        when (val n = nav) {
            Navigation.CheckIn -> tab = Tab.TODAY
            Navigation.Week -> tab = Tab.WEEK
            is Navigation.Practice -> goToPractice(n.id)
            Navigation.Lean -> { Navigation.openMe(MePage.PROFILES); tab = Tab.ME }
            is Navigation.GoTab -> tab = n.tab
            is Navigation.Me -> { Navigation.openMe(n.page); tab = Tab.ME }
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
    val content: @Composable (PaddingValues) -> Unit = { padding ->
        kept.SaveableStateProvider(tab.name) {
            when (tab) {
                Tab.TODAY -> TodayScreen(wide = wide, padding = padding, onOpenPractice = goToPractice, onPanic = openPanic)
                Tab.WEEK -> WeekScreen(padding, onOpenPractice = goToPractice)
                Tab.PRACTICES -> key(practiceVisit) {
                    PracticesScreen(padding, openId = openPractice, onOpen = { openPractice = it }, onPanic = openPanic)
                }
                Tab.ME -> MeScreen(padding, onOpenPractice = goToPractice)
            }
        }
    }

    // One layout for both screens of the foldable, so opening or closing the phone keeps the content
    // (and anything being typed) in place. Only the navigation moves.
    Scaffold(
        containerColor = Palette.Ground,
        bottomBar = {
            if (!wide) {
                NavigationBar(containerColor = Palette.Card) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Dot(tab == t) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().background(Palette.Ground)) {
            if (wide) {
                NavigationRail(containerColor = Palette.Card) {
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Dot(tab == t) },
                            label = { Text(t.label) },
                        )
                    }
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
