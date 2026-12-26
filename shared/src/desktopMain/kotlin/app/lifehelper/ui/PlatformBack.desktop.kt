package app.lifehelper.ui

import androidx.compose.runtime.Composable

/** A PC has no back gesture; screens there show their own close or back buttons. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit
