package app.lifehelper.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** Requests to jump somewhere, for example from a home-screen widget or a reminder. */
object Navigation {
    sealed interface Target
    data object CheckIn : Target
    data object Week : Target
    data class Practice(val id: String) : Target
    data object Panic : Target
    /** Me > How you lean. */
    data object Lean : Target

    val request = MutableStateFlow<Target?>(null)

    /** The prompt the Today widget showed, so the app opens on the same one. */
    val preferredPrompt = MutableStateFlow<String?>(null)

    /** Where Panic help was opened from ("app" or "widget"), or null when it is closed. */
    val panic = MutableStateFlow<String?>(null)

    /** Which part of the Me tab is showing: 0 Reading, 1 How you lean, 2 Details. */
    val meTab = MutableStateFlow(0)
}
