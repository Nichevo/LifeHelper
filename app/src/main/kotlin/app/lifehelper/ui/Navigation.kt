package app.lifehelper.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** Requests to jump somewhere, for example from a home-screen widget. */
object Navigation {
    sealed interface Target
    data object CheckIn : Target
    data class Practice(val id: String) : Target

    val request = MutableStateFlow<Target?>(null)
}
