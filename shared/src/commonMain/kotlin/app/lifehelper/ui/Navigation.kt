package app.lifehelper.ui

import app.lifehelper.core.Lens
import kotlinx.coroutines.flow.MutableStateFlow

/** Requests to jump somewhere, for example from a home-screen widget, a reminder or a key. */
object Navigation {
    sealed interface Target
    data object CheckIn : Target
    data object Week : Target
    data class Practice(val id: String) : Target
    data object Panic : Target
    /** Me > Profiles. */
    data object Lean : Target
    /** One of the four tabs. */
    data class GoTab(val tab: Tab) : Target
    /** A page on the Me tab. */
    data class Me(val page: MePage) : Target

    val request = MutableStateFlow<Target?>(null)

    /** The prompt the Today widget showed, so the app opens on the same one. */
    val preferredPrompt = MutableStateFlow<String?>(null)

    /** Where Panic help was opened from ("app" or "widget"), or null when it is closed. */
    val panic = MutableStateFlow<String?>(null)

    /** Which page of the Me tab is showing. */
    val mePage = MutableStateFlow(MePage.HOME)

    /** The one profile open on Me > Profiles, or null for the overview of them all. */
    val meLens = MutableStateFlow<Lens?>(null)

    /** Whether the "Go to" box (Ctrl+K on a PC) is open. */
    val jumpOpen = MutableStateFlow(false)

    fun openMe(page: MePage, lens: Lens? = null) {
        mePage.value = page
        meLens.value = lens
    }
}

/** The pages of the Me tab. Each one opens on its own, so no page has to hold everything. */
enum class MePage(val title: String, val group: Group) {
    HOME("Me", Group.NONE),
    READING("Reading", Group.UNDERSTANDING),
    PROFILES("Profiles", Group.UNDERSTANDING),
    TOGETHER("You, taken together", Group.UNDERSTANDING),
    WEB("Connection web", Group.UNDERSTANDING),
    CHANGES("How you've changed", Group.UNDERSTANDING),
    FOCUS("Focus and progress", Group.ABOUT),
    KNOW("What I know about me", Group.ABOUT),
    PEOPLE("People in my life", Group.ABOUT),
    NOTES("Journal notes", Group.ABOUT),
    SETTINGS("Settings", Group.NONE),
    REMINDERS("Check-in reminders", Group.SETTINGS),
    WIDGETS("Home-screen widgets", Group.SETTINGS),
    AI("AI", Group.SETTINGS),
    SYNC("Sync", Group.SETTINGS),
    DATA("My data", Group.SETTINGS),
    TOPICS("Quick question topics", Group.SETTINGS),
    UPDATES("Updates", Group.SETTINGS),
    ;

    enum class Group { NONE, UNDERSTANDING, ABOUT, SETTINGS }

    /** Where Back goes from here. */
    val parent: MePage
        get() = when {
            this == HOME -> HOME
            this == TOGETHER -> PROFILES
            group == Group.SETTINGS -> SETTINGS
            else -> HOME
        }
}
