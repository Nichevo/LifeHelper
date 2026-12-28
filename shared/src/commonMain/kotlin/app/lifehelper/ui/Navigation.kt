package app.lifehelper.ui

import app.lifehelper.core.Lens
import kotlinx.coroutines.flow.MutableStateFlow

/** Requests to jump somewhere, for example from a home-screen widget, a reminder or a key. */
object Navigation {
    sealed interface Target
    data object CheckIn : Target
    /** Insights > This week. */
    data object Week : Target
    /** A tool, skill or learn card, opened on the Tools tab. */
    data class Practice(val id: String) : Target
    data object Panic : Target
    /** Insights > Profiles. */
    data object Lean : Target
    /** The Tools tab with nothing open, showing [toolsNeed] if one is set. */
    data object ToolsHome : Target
    /** One of the tabs. */
    data class GoTab(val tab: Tab) : Target
    /** A page on the Insights or Me tab. */
    data class Me(val page: MePage) : Target

    val request = MutableStateFlow<Target?>(null)

    /** The prompt the Today widget showed, so the app opens on the same one. */
    val preferredPrompt = MutableStateFlow<String?>(null)

    /** Where Panic help was opened from ("app" or "widget"), or null when it is closed. */
    val panic = MutableStateFlow<String?>(null)

    /** Which page of the Me tab is showing. */
    val mePage = MutableStateFlow(MePage.HOME)

    /** Which page of the Insights tab is showing. */
    val insightsPage = MutableStateFlow(MePage.INSIGHTS)

    /** The one profile open on Insights > Profiles, or null for the overview of them all. */
    val meLens = MutableStateFlow<Lens?>(null)

    /** The day picked on the PC's timeline, or null for the latest with something in it. */
    val timelineDay = MutableStateFlow<Long?>(null)

    /** The bubble picked on the PC's map, by its id on the connection web, or null for whoever comes up most. */
    val mapNode = MutableStateFlow<String?>(null)

    /** The note open on the PC's Journal, by its path, or null to follow the newest as it's saved. */
    val journalNote = MutableStateFlow<String?>(null)

    /** Opens the map on one person or thing. A smaller window shows the connection web. */
    fun openMap(id: String) {
        mapNode.value = id
        request.value = GoTab(Tab.MAP)
    }

    /** One need on the Tools tab shown in full, or null for all of them. */
    val toolsNeed = MutableStateFlow<Need?>(null)

    /** Whether the "Go to" box (Ctrl+K on a PC) is open. */
    val jumpOpen = MutableStateFlow(false)

    /** Opens a page on whichever of Insights or Me holds it. Doesn't switch tabs; see [Me] for that. */
    fun openMe(page: MePage, lens: Lens? = null) {
        if (page.tab == Tab.INSIGHTS) {
            insightsPage.value = page
            meLens.value = lens
        } else {
            mePage.value = page
        }
    }
}

/**
 * The pages of the Insights and Me tabs. Each one opens on its own, so no page has to hold
 * everything. Insights is what the app has noticed; Me is what you tell it, and the settings.
 */
enum class MePage(val title: String, val group: Group) {
    HOME("Me", Group.NONE),
    INSIGHTS("Insights", Group.NONE),
    WEEK("This week", Group.WEEK),
    ENTRIES("Your entries", Group.WEEK),
    PATTERNS("Patterns", Group.WEEK),
    FEELINGS("Feelings this week", Group.WEEK),
    READING("Reading", Group.UNDERSTANDING),
    PROFILES("Profiles", Group.UNDERSTANDING),
    TOGETHER("You, taken together", Group.UNDERSTANDING),
    WEB("Connection web", Group.UNDERSTANDING),
    CHANGES("How you've changed", Group.UNDERSTANDING),
    FOCUS("Focus and progress", Group.ABOUT),
    KNOW("What I know about me", Group.ABOUT),
    PEOPLE("People in my life", Group.ABOUT),
    NOTES("Journal notes", Group.ABOUT),
    TIME("Time from LifeData", Group.ABOUT),
    HEALTH("Body stress from HealthDashboard", Group.ABOUT),
    SETTINGS("Settings", Group.NONE),
    REMINDERS("Check-in reminders", Group.SETTINGS),
    WIDGETS("Home-screen widgets", Group.SETTINGS),
    AI("AI", Group.SETTINGS),
    SYNC("Sync", Group.SETTINGS),
    DATA("My data", Group.SETTINGS),
    TOPICS("Quick question topics", Group.SETTINGS),
    UPDATES("Updates", Group.SETTINGS),
    ;

    enum class Group { NONE, WEEK, UNDERSTANDING, ABOUT, SETTINGS }

    /** The tab this page lives on. */
    val tab: Tab
        get() = if (this == INSIGHTS || group == Group.WEEK || group == Group.UNDERSTANDING) Tab.INSIGHTS else Tab.ME

    /** Where Back goes from here. */
    val parent: MePage
        get() = when {
            this == HOME || this == INSIGHTS -> this
            this == TOGETHER -> PROFILES
            group == Group.SETTINGS -> SETTINGS
            tab == Tab.INSIGHTS -> INSIGHTS
            else -> HOME
        }
}
