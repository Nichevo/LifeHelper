package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.lifehelper.core.ItemType
import app.lifehelper.data.Repo
import app.lifehelper.ui.screens.TOOL_CARDS
import app.lifehelper.ui.screens.TOOL_EAT
import app.lifehelper.ui.screens.TOOL_PARTNER
import app.lifehelper.ui.screens.TOOL_THOUGHT
import app.lifehelper.ui.screens.TOOL_UNPACK
import app.lifehelper.ui.screens.partnerName

/**
 * What you need right now. Every tool, skill and learn card sits under one of these, and each has
 * its own colour on every screen, so the same kind of help always looks the same. [ink] is for text on [tint].
 */
enum class Need(val title: String, val blurb: String, val color: Color, val tint: Color, val ink: Color) {
    CALM("Calm down now", "For when it's all too much, right now.", Color(0xFFC0705A), Color(0xFFFBE3DC), Color(0xFF8A3B22)),
    FEELING("Make sense of a feeling", "Untangle what you feel and the story behind it.", Color(0xFF7A6BB5), Color(0xFFE9E5F6), Color(0xFF4B3B8F)),
    REFLECT("Reflect and write", "Questions, writing and looking back on the week.", Color(0xFF1F6F6B), Color(0xFFDCECEA), Color(0xFF16524F)),
    CONNECT("Talk and connect", "Before, during and after a talk with someone.", Color(0xFFB07A12), Color(0xFFFBEED2), Color(0xFF7A5A12)),
    UNDERSTAND("Understand me", "What the app has noticed about you.", Color(0xFF516B8F), Color(0xFFE1E9F3), Color(0xFF3B4F66)),
    LEARN("Learn", "Short ideas behind the tools.", Color(0xFF3F8F5A), Color(0xFFE5EFDC), Color(0xFF2C6A40)),
}

/** One thing in the toolbox. */
data class ToolItem(
    val id: String,
    val title: String,
    val blurb: String,
    val need: Need,
    val kind: Kind,
    val minutes: Int? = null,
    /** Where it lives, when that isn't the Tools tab itself. */
    val goes: Navigation.Target? = null,
) {
    enum class Kind { TOOL, SKILL, LEARN }

    /** Opens in the Tools tab, so it can be pinned there. */
    val opensHere: Boolean get() = goes == null

    /** The page of another tab this is, when the PC's Tools screen can show it without leaving. Pages that lead on to others aren't. */
    val page: MePage? get() = (goes as? Navigation.Me)?.page?.takeIf { it in setOf(MePage.READING, MePage.PATTERNS, MePage.FEELINGS, MePage.CHANGES, MePage.WEEK, MePage.PEOPLE) }

    /** Opens beside the list on the PC's Tools screen. */
    val opensOnBench: Boolean get() = opensHere || page != null
}

object Toolbox {
    /** Which need each skill in the library helps with. A skill not listed here goes under Feeling. */
    private val skillNeeds = mapOf(
        "arrival-pause" to Need.CALM, "slow-breathing" to Need.CALM, "sensory-break" to Need.CALM,
        "time-out" to Need.CALM, "tipp" to Need.CALM, "five-senses" to Need.CALM, "wind-down" to Need.CALM,
        "control-circle" to Need.FEELING, "thought-check" to Need.FEELING, "self-compassion-break" to Need.FEELING,
        "worry-window" to Need.FEELING, "leaves-on-stream" to Need.FEELING, "plan-b" to Need.FEELING,
        "values-action" to Need.REFLECT, "one-small-thing" to Need.REFLECT,
        "soft-startup" to Need.CONNECT, "clear-meaning" to Need.CONNECT, "dear-man" to Need.CONNECT,
        "appreciation-note" to Need.CONNECT, "repair-script" to Need.CONNECT, "broken-record" to Need.CONNECT,
    )

    /** Every tool, skill and learn card, grouped by need, tools first in each group. */
    @Composable
    fun all(): List<ToolItem> {
        val platform = LocalPlatform.current
        val state = Repo.state.value
        val partner = partnerName(state) ?: "your partner"
        val tools = listOfNotNull(
            ToolItem("go:panic", "Panic help", "A calm guide through a panic wave.", Need.CALM, ToolItem.Kind.TOOL, goes = Navigation.Panic),
            ToolItem(TOOL_EAT, "Urge to eat", "When you want to eat because you're bored or stressed: look at the urge and choose.", Need.CALM, ToolItem.Kind.TOOL, 5),
            ToolItem("go:checkin", "Feeling check-in", "One tap on the feeling grid, on Today.", Need.FEELING, ToolItem.Kind.TOOL, goes = Navigation.CheckIn),
            ToolItem(TOOL_UNPACK, "Unpack a feeling", "What happened, the story, the body and the urge. Does it fit the facts?", Need.FEELING, ToolItem.Kind.TOOL, 5),
            ToolItem(TOOL_THOUGHT, "Thought record", "Catch a thought, spot the thinking trap, and find a fairer one.", Need.FEELING, ToolItem.Kind.TOOL, 5),
            ToolItem(TOOL_WORRY_MAP, "Worry map", "How much a risk worries you, beside how likely and how bad it is.", Need.FEELING, ToolItem.Kind.TOOL),
            ToolItem("go:questions", "Today's questions", "A few quick questions that fill in your profiles.", Need.REFLECT, ToolItem.Kind.TOOL, goes = Navigation.CheckIn),
            ToolItem("go:write", "Write about it", "Today's question to write about, on Today.", Need.REFLECT, ToolItem.Kind.TOOL, goes = Navigation.CheckIn),
            ToolItem("go:week", "Weekly review", "Look back on the week and pick one thing for next week.", Need.REFLECT, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.WEEK)),
            if (platform.hasNotes) ToolItem("go:notes", "Journal notes", "Links from your own notes on ${platform.deviceName.let { "this $it" }}.", Need.REFLECT, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.NOTES)) else null,
            ToolItem(TOOL_CARDS, "Conversation cards", "Card decks for talking together.", Need.CONNECT, ToolItem.Kind.TOOL),
            ToolItem(TOOL_PARTNER, "Questions for $partner", "Send a few this-or-that questions, then compare answers.", Need.CONNECT, ToolItem.Kind.TOOL),
            ToolItem("go:web", "Connection web", "Who and what is on your mind, and how they link.", Need.CONNECT, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.WEB)),
            ToolItem("go:people", "People in my life", "The people you talk about.", Need.CONNECT, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.PEOPLE)),
            ToolItem("go:reading", "Reading", "Plain lines from your own entries.", Need.UNDERSTAND, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.READING)),
            ToolItem("go:profiles", "Profiles", "Ways of looking at yourself, built from your answers.", Need.UNDERSTAND, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.PROFILES)),
            ToolItem("go:patterns", "Patterns", "What goes with better and worse days.", Need.UNDERSTAND, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.PATTERNS)),
            ToolItem("go:feelings", "Feelings this week", "Your check-ins by time of day.", Need.UNDERSTAND, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.FEELINGS)),
            ToolItem("go:changes", "How you've changed", "The long view since your first day.", Need.UNDERSTAND, ToolItem.Kind.TOOL, goes = Navigation.Me(MePage.CHANGES)),
        )
        val skills = Repo.library.filter { it.type == ItemType.PRACTICE }.map { p ->
            ToolItem(p.id, p.title ?: p.text, p.text, skillNeeds[p.id] ?: Need.FEELING, ToolItem.Kind.SKILL, p.minutes)
        }
        val learn = Repo.library.filter { it.type == ItemType.LEARN }.sortedBy { it.title }.map { c ->
            ToolItem(c.id, c.title ?: "", c.text, Need.LEARN, ToolItem.Kind.LEARN)
        }
        return (tools + skills + learn).sortedBy { it.need.ordinal }
    }

    /** The tool an id opens. Unpacking a feeling adds the check-in it's for to the end of its id. */
    fun find(items: List<ToolItem>, id: String): ToolItem? = items.firstOrNull { it.id == id } ?: items.firstOrNull { id.startsWith(it.id) }

    /** One need's tools on the PC: pinned ones first, and ones that open on another screen last. Panic help is always first. */
    fun shelf(items: List<ToolItem>, pinned: List<String>): List<ToolItem> = items.sortedBy { i ->
        when {
            i.goes == Navigation.Panic -> -1
            i.id in pinned && i.opensOnBench -> pinned.indexOf(i.id)
            i.opensOnBench -> pinned.size
            else -> pinned.size + 1
        }
    }

    /** Puts a tool under "Recently used". */
    fun remember(item: ToolItem) = Repo.update { s ->
        val recent = (listOf(item.id) + s.settings.recentTools.filterNot { it == item.id }).take(RECENT_KEPT)
        s.copy(settings = s.settings.copy(recentTools = recent))
    }

    /** Opens a tool where it lives, and remembers it under "Recently used". */
    fun open(item: ToolItem) {
        remember(item)
        when (val goes = item.goes) {
            null -> Navigation.request.value = Navigation.Practice(item.id)
            Navigation.Panic -> Navigation.panic.value = "app"
            else -> Navigation.request.value = goes
        }
    }

    /** What the desk keeps close: pinned tools, then recent ones, then a few to start from. Not what the desk already shows. */
    fun withinReach(items: List<ToolItem>, pinned: List<String>, recent: List<String>, max: Int = 5): List<ToolItem> {
        val byId = items.associateBy { it.id }
        return (listOf("slow-breathing") + pinned + recent + listOf(TOOL_UNPACK, TOOL_CARDS, TOOL_WORRY_MAP)).distinct()
            .mapNotNull { byId[it] }.filter { it.goes != Navigation.CheckIn && it.goes != Navigation.Panic }.take(max)
    }

    fun isPinned(id: String): Boolean = id in Repo.state.value.settings.pinnedTools

    fun togglePin(id: String) = Repo.update { s ->
        val pins = s.settings.pinnedTools
        s.copy(settings = s.settings.copy(pinnedTools = if (id in pins) pins - id else pins + id))
    }

    private const val RECENT_KEPT = 6
}
