package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ItemType
import app.lifehelper.core.Journal
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.Patterns
import app.lifehelper.core.PracticeLog
import app.lifehelper.data.Repo
import app.lifehelper.ui.BackLink
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.GroupHeading
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.Need
import app.lifehelper.ui.PlatformBackHandler
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.ScaleRow
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.ScrollPane
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.TOOL_WORRY_MAP
import app.lifehelper.ui.ToolItem
import app.lifehelper.ui.Toolbox
import app.lifehelper.ui.WorryMapScreen
import app.lifehelper.ui.isVeryWide
import app.lifehelper.ui.isWide
import app.lifehelper.ui.windowWidth
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette

/**
 * The Tools tab: every tool, skill and learn card, sorted by what you need right now. Pinned and
 * recently used ones sit on top, and search finds anything. What you open shows here too.
 */
@Composable
fun ToolsScreen(padding: PaddingValues, openId: String?, onOpen: (String?) -> Unit) {
    val items = Toolbox.all()
    val need by Navigation.toolsNeed.collectAsState()
    val listScroll = rememberScrollState()
    val openScroll = key(openId) { rememberScrollState() }
    val open = openId?.let { id -> items.firstOrNull { it.id == id } ?: items.firstOrNull { id.startsWith(it.id) } }
    when {
        openId != null -> PlatformBackHandler { onOpen(null) }
        need != null -> PlatformBackHandler { Navigation.toolsNeed.value = null }
    }
    val opened: @Composable () -> Unit = {
        if (open != null) OpenHeader(open)
        OpenTool(openId!!, onOpen)
    }
    when {
        // A big PC window: the room goes to the tool, with what goes well with it on the right.
        isVeryWide() -> if (openId == null) {
            // Three groups to a row once the window has room for them, so the catalogue fills it.
            ScrollPane(
                Modifier.fillMaxSize().padding(padding),
                state = listScroll,
                padding = PaddingValues(24.dp),
                maxWidth = 1700.dp,
            ) { ToolCatalog(items, null, columns = if (windowWidth() >= 1700.dp) 6 else 4) }
        } else {
            // The tool at a comfortable width with what goes well with it right beside it, the
            // two together in the middle of the window rather than at opposite edges.
            Row(Modifier.fillMaxSize().padding(padding), horizontalArrangement = Arrangement.Center) {
                ScrollPane(
                    Modifier.weight(1f, fill = false).widthIn(max = 880.dp).fillMaxHeight(),
                    state = openScroll,
                    padding = PaddingValues(24.dp),
                    maxWidth = 832.dp,
                ) {
                    BackLink("All tools") { Navigation.toolsNeed.value = null; onOpen(null) }
                    opened()
                }
                if (open != null) {
                    ScrollPane(
                        Modifier.width(300.dp).fillMaxHeight().background(Palette.Card.copy(alpha = 0.45f)),
                        padding = PaddingValues(20.dp), spacing = 10.dp,
                    ) { GoesWellWith(open, items) }
                }
            }
        }
        // Unfolded or a smaller PC window: the groups on the left, the open tool beside them.
        isWide() -> Row(Modifier.fillMaxSize().padding(padding)) {
            ScrollPane(
                Modifier.width(if (isVeryWide()) 400.dp else 340.dp).fillMaxHeight().background(Palette.Card.copy(alpha = 0.45f)),
                state = listScroll, padding = PaddingValues(18.dp), spacing = 12.dp,
            ) { ToolCatalog(items, openId, columns = 2) }
            ScrollPane(Modifier.weight(1f).fillMaxHeight(), state = openScroll, padding = PaddingValues(24.dp)) {
                if (openId == null) {
                    LhCard {
                        CardTitle("Pick a tool")
                        Hint("It opens here, with the groups still beside it.")
                    }
                } else {
                    opened()
                }
            }
        }
        else -> ScrollPane(
            Modifier.fillMaxSize().padding(padding),
            state = if (openId == null) listScroll else openScroll,
            padding = PaddingValues(20.dp), center = true,
        ) {
            if (openId == null) {
                ToolCatalog(items, null, columns = 2)
            } else {
                BackLink("Tools") { onOpen(null) }
                opened()
            }
        }
    }
}

/** The group the open tool belongs to, and a pin. */
@Composable
private fun OpenHeader(item: ToolItem) {
    val state by Repo.state.collectAsState()
    val pinned = item.id in state.settings.pinnedTools
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            item.need.title, color = item.need.color, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).tappable { Navigation.toolsNeed.value = item.need; Navigation.request.value = Navigation.ToolsHome },
        )
        TextButton(onClick = { Toolbox.togglePin(item.id) }) {
            Text(if (pinned) "★ Pinned" else "☆ Pin", color = Palette.TealDeep, fontWeight = FontWeight.Bold)
        }
    }
}

/** The whole toolbox: search, pinned, recently used, then one coloured block per need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolCatalog(items: List<ToolItem>, openId: String?, columns: Int) {
    val state by Repo.state.collectAsState()
    val need by Navigation.toolsNeed.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val byId = items.associateBy { it.id }
    ScreenTitle("Tools", "Sorted by what you need")
    OutlinedTextField(
        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("Search ${items.size} tools, skills and ideas") },
    )
    val q = query.trim()
    if (q.isNotEmpty()) {
        val found = items.filter { it.title.contains(q, ignoreCase = true) || it.blurb.contains(q, ignoreCase = true) || it.need.title.contains(q, ignoreCase = true) }
        if (found.isEmpty()) Hint("Nothing matches \"$q\".")
        found.forEach { ToolRow(it, openId == it.id) }
        return
    }
    val shownNeed = need
    if (shownNeed != null) {
        BackLink("All tools") { Navigation.toolsNeed.value = null }
        Text(shownNeed.title, color = shownNeed.color, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Hint(shownNeed.blurb)
        val inNeed = items.filter { it.need == shownNeed }
        listOf(ToolItem.Kind.TOOL to "Tools", ToolItem.Kind.SKILL to "Skills", ToolItem.Kind.LEARN to "Ideas").forEach { (kind, label) ->
            val some = inNeed.filter { it.kind == kind }
            if (some.isNotEmpty()) {
                GroupHeading(label)
                some.forEach { ToolRow(it, openId == it.id) }
            }
        }
        return
    }
    val pins = state.settings.pinnedTools.mapNotNull { byId[it] }
    if (pins.isNotEmpty()) {
        GroupHeading("Pinned")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pins.forEach { ToolChip(it, openId == it.id) }
        }
    }
    val recent = state.settings.recentTools.mapNotNull { byId[it] }.filterNot { it in pins }.take(4)
    if (recent.isNotEmpty()) {
        GroupHeading("Recently used")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            recent.forEach { ToolChip(it, openId == it.id) }
        }
    }
    val blocks = Need.entries.map { n -> n to items.filter { it.need == n } }.filter { it.second.isNotEmpty() }
    // Two or three blocks side by side on a big window, one above the other elsewhere.
    val perRow = when {
        columns >= 6 -> 3
        columns >= 4 -> 2
        else -> 1
    }
    blocks.chunked(perRow).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { (n, inNeed) -> NeedBlock(n, inNeed, openId, if (perRow == 2) 3 else columns.coerceAtMost(3), Modifier.weight(1f).fillMaxHeight()) }
            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** One need: its name, a count that opens all of it, and its first few tools as tiles. */
@Composable
private fun NeedBlock(need: Need, items: List<ToolItem>, openId: String?, columns: Int, modifier: Modifier) {
    val shown = items.take(columns * 2)
    Column(modifier.background(need.tint, RoundedCornerShape(18.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().tappable { Navigation.toolsNeed.value = need }, verticalAlignment = Alignment.CenterVertically) {
            Text(need.title, color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("All ${items.size} ›", color = Palette.Ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
        shown.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { ToolTile(it, openId == it.id, Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ToolTile(item: ToolItem, selected: Boolean, modifier: Modifier) {
    Column(
        modifier.background(if (selected) Palette.TealSoft else Palette.Card, RoundedCornerShape(12.dp))
            .tappable { Toolbox.open(item) }.heightIn(min = 64.dp).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(8.dp).background(item.need.color, CircleShape))
        Text(item.title, color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp)
        item.minutes?.let { Hint("$it min") }
    }
}

/** A tool as one row of a list: search results and a whole need. */
@Composable
private fun ToolRow(item: ToolItem, selected: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) Palette.TealSoft else Palette.Card, RoundedCornerShape(14.dp))
            .tappable { Toolbox.open(item) }.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.padding(top = 5.dp).size(9.dp).background(item.need.color, CircleShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.title, color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                item.minutes?.let { Hint("$it min") }
            }
            Hint(item.blurb.let { if (it.length > 110) it.take(108) + "…" else it })
        }
    }
}

@Composable
private fun ToolChip(item: ToolItem, selected: Boolean) {
    Row(
        Modifier.background(if (selected) Palette.TealSoft else Palette.Card, RoundedCornerShape(50))
            .tappable { Toolbox.open(item) }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).background(item.need.color, CircleShape))
        Text(item.title, color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Beside an open tool on a big window: others for the same need, and a pin. */
@Composable
private fun GoesWellWith(item: ToolItem, items: List<ToolItem>) {
    val state by Repo.state.collectAsState()
    val pinned = item.id in state.settings.pinnedTools
    GroupHeading("Goes well with")
    items.filter { it.need == item.need && it.id != item.id }
        .sortedBy { if (it.kind == item.kind) 1 else 0 }
        .take(3)
        .forEach { ToolRow(it, false) }
    if (item.opensHere) SecondaryButton(if (pinned) "★ Unpin" else "☆ Pin to the top", { Toolbox.togglePin(item.id) }, Modifier.fillMaxWidth())
    TextButton(onClick = { Navigation.toolsNeed.value = item.need; Navigation.request.value = Navigation.ToolsHome }) {
        Text("All of ${item.need.title.lowercase()} ›", color = item.need.color, fontWeight = FontWeight.Bold)
    }
}

/** Tools pinned on the Tools tab, shown again on Today so they're a tap away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PinnedToolsRow() {
    val state by Repo.state.collectAsState()
    val items = Toolbox.all().associateBy { it.id }
    val pins = state.settings.pinnedTools.mapNotNull { items[it] }
    if (pins.isEmpty()) return
    Hint("Your pinned tools")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        pins.forEach { ToolChip(it, false) }
    }
}

@Composable
private fun OpenTool(openId: String, onOpen: (String?) -> Unit) {
    val open = Repo.byId[openId]
    when {
        openId == TOOL_THOUGHT -> ThoughtRecordScreen(onBack = { onOpen(null) })
        openId == TOOL_CARDS -> ConversationCardsScreen(onBack = { onOpen(null) })
        openId == TOOL_PARTNER -> PartnerQuestionsScreen(onBack = { onOpen(null) })
        openId == TOOL_WORRY_MAP -> WorryMapScreen(onBack = { onOpen(null) })
        openId.startsWith(TOOL_UNPACK) ->
            UnpackScreen(openId.removePrefix(TOOL_UNPACK).removePrefix(":").ifEmpty { null }, onBack = { onOpen(null) })
        open != null && open.type == ItemType.LEARN -> LearnDetail(open)
        open != null -> PracticeDetail(open, onBack = { onOpen(null) })
        else -> Hint("That isn't in the toolbox any more.")
    }
}

@Composable
private fun LearnDetail(card: LibraryItem) {
    ScreenTitle(card.title ?: "Learn", "AN IDEA")
    LhCard {
        Text(card.text, color = Palette.Ink, fontSize = 15.sp, lineHeight = 22.sp)
        card.source?.let { Hint("Source: $it") }
    }
}

const val TOOL_THOUGHT = "tool:thought"
const val TOOL_UNPACK = "tool:unpack"
const val TOOL_CARDS = "tool:cards"
const val TOOL_PARTNER = "tool:partner"

@Composable
private fun PracticeDetail(p: LibraryItem, onBack: () -> Unit) {
    var finished by rememberSaveable(p.id) { mutableStateOf(false) }
    var helped by rememberSaveable(p.id) { mutableStateOf<Int?>(null) }
    var saved by rememberSaveable(p.id) { mutableStateOf(false) }

    ScreenTitle(p.title ?: "Practice", listOfNotNull(p.minutes?.let { "About $it minute${if (it == 1) "" else "s"}" }, "based on ${Patterns.approachLabel(p.approach)}").joinToString(", ").replaceFirstChar { it.uppercase() })
    LhCard {
        Hint(p.text)
    }
    LhCard {
        CardTitle("Steps")
        p.steps.forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${i + 1}", color = Palette.Teal, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(step, color = Palette.Ink, fontSize = 15.sp)
            }
        }
    }
    when {
        saved -> LhCard(dark = true) {
            CardTitle("Logged. Nice work.", Palette.NightText)
            Hint("Your ratings shape what the weekly review suggests and what shows under What helps you.", Palette.NightMuted)
        }
        !finished -> PrimaryButton("I did it", { finished = true }, Modifier.fillMaxWidth())
        else -> LhCard {
            ScaleRow("How much did it help? (1 not at all, 5 a lot)", helped) { helped = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Save", {
                    val now = System.currentTimeMillis()
                    Repo.update { Journal.logPractice(it, PracticeLog(p.id, Repo.today(), now, helped)) }
                    saved = true
                }, Modifier.weight(1f))
                SecondaryButton("Skip rating", {
                    val now = System.currentTimeMillis()
                    Repo.update { Journal.logPractice(it, PracticeLog(p.id, Repo.today(), now, null)) }
                    saved = true
                }, Modifier.weight(1f))
            }
        }
    }
}
