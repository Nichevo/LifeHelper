package app.lifehelper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

/** Touch screens scroll by dragging the content, so the phone shows no scrollbar. */
@Composable
actual fun PaneScrollbar(state: ScrollState, modifier: Modifier) = Unit

actual val ScrollbarRoom: Dp = 0.dp
