package app.lifehelper.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A PC has no back gesture, so Esc goes back instead (see [AppKeys]), as well as each screen's own back link. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val latest by rememberUpdatedState(onBack)
    if (!enabled) return
    DisposableEffect(Unit) {
        val handler = { latest() }
        BackKeys.add(handler)
        onDispose { BackKeys.remove(handler) }
    }
}

@Composable
actual fun PaneScrollbar(state: ScrollState, modifier: Modifier) {
    VerticalScrollbar(rememberScrollbarAdapter(state), modifier)
}

actual val ScrollbarRoom: Dp = 12.dp
