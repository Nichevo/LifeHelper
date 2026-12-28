package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ui.theme.Palette

/** The line icons on the PC's rail, drawn on a 24 by 24 grid. */
private object RailIcons {
    private fun icon(vararg paths: String): ImageVector = ImageVector.Builder(defaultWidth = 22.dp, defaultHeight = 22.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            paths.forEach {
                addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }.build()

    private fun circle(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    val today = icon(circle(12f, 12f, 4f), "M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4L7 17M17 7l1.4-1.4")
    val journal = icon("M4 20l1-4L16 5l3 3L8 19l-4 1z", "M14 7l3 3")
    val timeline = icon("M3 15c3 0 3-7 6-7s3 9 6 9 3-6 6-6")
    val map = icon(circle(12f, 12f, 3f), circle(5f, 5f, 2f), circle(19f, 6f, 2f), circle(18f, 19f, 2f), "M6.5 6.5l3.3 3.3M17.4 7.4l-3 2.6M16.7 17.5l-2.6-3.2")
    val tools = icon("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z")
    val insights = icon("M4 20h16M7 16v-5M12 16V6M17 16v-8")
    val find = icon(circle(11f, 11f, 6f), "M20 20l-4.5-4.5")
    val panic = icon("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.5A4 4 0 0 1 19 10c0 5.6-7 10-7 10z")
    val me = icon(circle(12f, 8f, 4f), "M4.5 20c1.5-4 4-5.5 7.5-5.5s6 1.5 7.5 5.5")
    val settings = icon("M4 7h9M17 7h3M4 17h3M11 17h9", circle(15f, 7f, 2f), circle(9f, 17f, 2f))
    val sync = icon("M20 11a8 8 0 0 0-14-4L4 9M4 4v5h5M4 13a8 8 0 0 0 14 4l2-2M20 20v-5h-5")
}

/**
 * The PC's navigation: one slim dark strip, so the screens get the width. Every tool
 * is on Tools, and "Go to" (Ctrl+K) opens anything by name.
 */
@Composable
internal fun DarkRail(tabs: List<Tab>, tab: Tab, onTab: (Tab) -> Unit, onPanic: () -> Unit) {
    val page by Navigation.mePage.collectAsState()
    val settingsOpen = inSettings(tab)
    Column(
        Modifier.width(92.dp).fillMaxHeight().background(Palette.Night).verticalScroll(rememberScrollState()).padding(horizontal = 9.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            tabs.filter { it != Tab.ME }.forEach { t -> RailButton(railIcon(t), t.label, tab == t) { onTab(t) } }
            RailButton(RailIcons.find, "Go to", false) { Navigation.jumpOpen.value = true }
        }
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LocalPlatform.current.UpdateBadge(compact = true)
            RailButton(RailIcons.panic, "Panic help", false, back = Palette.WoundUp, ink = Palette.WoundUpInk, onClick = onPanic)
            RailButton(RailIcons.me, "Me", tab == Tab.ME && !settingsOpen) { onTab(Tab.ME) }
            RailButton(RailIcons.settings, "Settings", settingsOpen && page != MePage.SYNC, onClick = ::openSettings)
            RailButton(RailIcons.sync, syncShort(), tab == Tab.ME && page == MePage.SYNC, onClick = ::openSync)
        }
    }
}

private fun railIcon(t: Tab): ImageVector = when (t) {
    Tab.TODAY -> RailIcons.today
    Tab.JOURNAL -> RailIcons.journal
    Tab.TIMELINE -> RailIcons.timeline
    Tab.MAP -> RailIcons.map
    Tab.TOOLS -> RailIcons.tools
    Tab.INSIGHTS -> RailIcons.insights
    Tab.ME -> RailIcons.me
}

@Composable
private fun RailButton(icon: ImageVector, label: String, on: Boolean, back: Color? = null, ink: Color? = null, onClick: () -> Unit) {
    val color = ink ?: if (on) Color.White else Palette.NightMuted
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(back ?: if (on) Palette.NightRaised else Color.Transparent)
            .semantics { selected = on }.tappable(onClick).heightIn(min = 58.dp).padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(label, color = color, fontSize = 11.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
