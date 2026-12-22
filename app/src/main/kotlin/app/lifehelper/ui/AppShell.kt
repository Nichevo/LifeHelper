package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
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
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

@Composable
fun AppShell() {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var openPractice by rememberSaveable { mutableStateOf<String?>(null) }
    val wide = isWide()
    val nav by Navigation.request.collectAsState()
    LaunchedEffect(nav) {
        when (val n = nav) {
            Navigation.CheckIn -> tab = Tab.TODAY
            Navigation.Week -> tab = Tab.WEEK
            is Navigation.Practice -> { openPractice = n.id; tab = Tab.PRACTICES }
            Navigation.Lean -> { Navigation.meTab.value = 1; tab = Tab.ME }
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
    val modelSafety by Assistant.safety.collectAsState()
    if (modelSafety != Safety.Level.NONE) SafetyDialog(modelSafety) { Assistant.dismissSafety() }
    val content: @Composable (PaddingValues) -> Unit = { padding ->
        when (tab) {
            Tab.TODAY -> TodayScreen(wide = wide, padding = padding, onOpenPractice = { id ->
                openPractice = id
                tab = Tab.PRACTICES
            }, onPanic = openPanic)
            Tab.WEEK -> WeekScreen(padding, onOpenPractice = { id ->
                openPractice = id
                tab = Tab.PRACTICES
            })
            Tab.PRACTICES -> PracticesScreen(padding, openId = openPractice, onOpen = { openPractice = it }, onPanic = openPanic)
            Tab.ME -> MeScreen(padding, onOpenPractice = { id ->
                openPractice = id
                tab = Tab.PRACTICES
            })
        }
    }

    if (wide) {
        Scaffold(containerColor = Palette.Ground) { padding ->
            Row(Modifier.fillMaxSize().background(Palette.Ground)) {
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
                Box(Modifier.weight(1f)) { content(padding) }
            }
        }
    } else {
        Scaffold(
            containerColor = Palette.Ground,
            bottomBar = {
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
            },
        ) { padding -> content(padding) }
    }
}

@Composable
private fun Dot(selected: Boolean) {
    Box(
        Modifier.size(10.dp).clip(CircleShape)
            .background(if (selected) Palette.Teal else Palette.Line),
    )
}
