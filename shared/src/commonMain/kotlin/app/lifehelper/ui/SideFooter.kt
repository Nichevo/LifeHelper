package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.data.SyncManager
import app.lifehelper.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the sync line beside the tabs says, such as "Synced 12:50". */
@Composable
internal fun syncShort(): String {
    val setup by SyncManager.setup.collectAsState()
    val busy by SyncManager.busy.collectAsState()
    val s = setup
    return when {
        s == null -> "Sync off"
        busy -> "Syncing…"
        !s.connected -> "Sync not set up"
        else -> s.lastSyncAt?.let { "Synced ${shortWhen(it)}" } ?: "Not synced yet"
    }
}

private fun shortWhen(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return if (t.toLocalDate() == LocalDate.now()) t.format(DateTimeFormatter.ofPattern("HH:mm"))
    else t.format(DateTimeFormatter.ofPattern("d MMM"))
}

/** Opens Sync, and syncs straight away when sync is set up. */
internal fun openSync() {
    if (SyncManager.setup.value?.connected == true) SyncManager.syncNow()
    Navigation.request.value = Navigation.Me(MePage.SYNC)
}

internal fun openSettings() {
    Navigation.request.value = Navigation.Me(MePage.SETTINGS)
}

@Composable
internal fun inSettings(tab: Tab): Boolean {
    val page by Navigation.mePage.collectAsState()
    return tab == Tab.ME && (page == MePage.SETTINGS || page.group == MePage.Group.SETTINGS)
}

/** Settings and the sync line, kept in view at the bottom of the smaller window's rail. */
@Composable
internal fun RailFooter(tab: Tab) {
    val settingsOpen = inSettings(tab)
    val page by Navigation.mePage.collectAsState()
    Column(Modifier.padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.width(48.dp).height(1.dp).background(Palette.Line))
        RailItem("⚙", "Settings", settingsOpen && page != MePage.SYNC, ::openSettings)
        RailItem("⟳", syncShort(), tab == Tab.ME && page == MePage.SYNC, ::openSync)
    }
}

@Composable
private fun RailItem(icon: String, text: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) Palette.TealSoft else Color.Transparent)
            .tappable(onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 16.sp, color = if (selected) Palette.TealDeep else Palette.Muted)
        Text(text, fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, color = if (selected) Palette.TealDeep else Palette.Ink)
    }
}
