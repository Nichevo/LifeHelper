package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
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
    val wide = isWide()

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
                Box(Modifier.weight(1f)) { TabContent(tab, wide = true, padding = padding) }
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
        ) { padding -> TabContent(tab, wide = false, padding = padding) }
    }
}

@Composable
private fun TabContent(tab: Tab, wide: Boolean, padding: androidx.compose.foundation.layout.PaddingValues) {
    when (tab) {
        Tab.TODAY -> TodayScreen(wide = wide, padding = padding)
        Tab.WEEK -> WeekScreen(padding)
        Tab.PRACTICES -> PracticesScreen(padding)
        Tab.ME -> MeScreen(padding)
    }
}

@Composable
private fun Dot(selected: Boolean) {
    Box(
        Modifier.size(10.dp).clip(CircleShape)
            .background(if (selected) Palette.Teal else Palette.Line),
    )
}
