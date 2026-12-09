package app.lifehelper.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** Requests to jump somewhere, for example from a home-screen widget or a reminder. */
object Navigation {
    sealed interface Target
    data object CheckIn : Target
    data object Week : Target
    data class Practice(val id: String) : Target

    val request = MutableStateFlow<Target?>(null)

    /** The prompt the Today widget showed, so the app opens on the same one. */
    val preferredPrompt = MutableStateFlow<String?>(null)
}
