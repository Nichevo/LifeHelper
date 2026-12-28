package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ItemType
import app.lifehelper.core.JournalState
import app.lifehelper.core.Toolkit
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardFlow
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.LocalToolPanel
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.Need
import app.lifehelper.ui.PaneScrollbar
import app.lifehelper.ui.PlatformBackHandler
import app.lifehelper.ui.ToolItem
import app.lifehelper.ui.Toolbox
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette
import app.lifehelper.ui.timeLabel
import kotlin.math.roundToInt

private val Corner = 22.dp

/** From this width the tool's past uses and what to do next stand beside it instead of below. */
private val SideFrom = 1120.dp

/**
 * Tools on a big PC window: what you need on the left, that need's tools with how much each has
 * helped you, and the open one beside them, ready to use. A half-filled tool is still there after
 * a look at another.
 */
@Composable
internal fun ToolBench(padding: PaddingValues, items: List<ToolItem>, openId: String?, onOpen: (String?) -> Unit) {
    val state by Repo.state.collectAsState()
    val picked by Navigation.toolsNeed.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val today = Repo.today()
    val records = remember(state.practiceLogs, state.unpacks, state.thoughtRecords) { Toolkit.records(state) }
    val offer = remember(state, today) { Toolkit.offer(state, Repo.byId, today) }
    val offered = offer?.let { o -> items.firstOrNull { it.id == o.id } }

    val open = openId?.let { Toolbox.find(items, it) }
    val need = open?.need ?: picked ?: offered?.need ?: Need.FEELING
    val shelf = Toolbox.shelf(items.filter { it.need == need }, state.settings.pinnedTools)
    // Something is always open: what fits today when it's under this need, or else the first one.
    val shown = open ?: offered?.takeIf { it.need == need } ?: shelf.first { it.opensOnBench }
    val shownId = if (open != null) openId else shown.id

    // What each tool has had filled in, kept while others are looked at and dropped once it's finished with.
    val kept = rememberSaveableStateHolder()
    var finished by rememberSaveable { mutableStateOf<String?>(null) }
    var turn by remember { mutableIntStateOf(0) }
    val leave = {
        finished?.let(kept::removeState)
        finished = null
    }
    val show = { item: ToolItem ->
        if (item.opensOnBench) {
            if (item.id != shownId) leave()
            Toolbox.remember(item)
            onOpen(item.id)
        } else Toolbox.open(item)
    }

    val q = query.trim()
    PlatformBackHandler(enabled = query.isNotEmpty()) { query = "" }
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val edge = if (maxWidth < 1200.dp) 18.dp else 28.dp
        val needs = (maxWidth * 0.165f).coerceIn(176.dp, 300.dp)
        val list = (maxWidth * 0.331f).coerceIn(326.dp, 700.dp)
        Row(Modifier.fillMaxSize().padding(horizontal = edge, vertical = 24.dp)) {
            Needs(items, need.takeIf { q.isEmpty() }, query, { query = it }, Modifier.width(needs).fillMaxHeight()) { n ->
                leave()
                query = ""
                Navigation.toolsNeed.value = n
                onOpen(null)
            }
            val found = if (q.isEmpty()) shelf else items.filter { i -> listOf(i.title, i.blurb, i.need.title).any { it.contains(q, ignoreCase = true) } }
            val back = if (q.isEmpty()) need.tint else Palette.Line.copy(alpha = 0.6f)
            Shelf(back, square = q.isEmpty() && need == Need.entries.last(), Modifier.width(list).fillMaxHeight()) {
                if (q.isEmpty() && offer != null && offered != null) OfferCard(offer, offered) { show(offered) }
                key(need, q.isEmpty()) {
                    ShelfList(Modifier.weight(1f)) {
                        if (found.isEmpty()) Hint("Nothing matches \"$q\".", modifier = Modifier.padding(16.dp))
                        found.forEachIndexed { i, item ->
                            if (q.isEmpty() && !item.opensOnBench && item.goes != Navigation.Panic && i > 0 && (found[i - 1].opensOnBench || found[i - 1].goes == Navigation.Panic)) {
                                Text("On other screens", color = need.ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 4.dp))
                            }
                            ToolLine(item, records[item.id], item.id == shown.id, item.id in state.settings.pinnedTools, dot = q.isNotEmpty()) { show(item) }
                        }
                    }
                }
                if (found.any { records[it.id]?.helped != null }) Hint("Bars show how much it helped you.", need.ink, Modifier.padding(horizontal = 18.dp))
            }
            Spacer(Modifier.width(18.dp))
            key(shownId, turn) {
                kept.SaveableStateProvider(shownId!!) {
                    ToolPanel(
                        shown, shownId, records[shown.id], Modifier.weight(1f).fillMaxHeight(), show,
                        onDone = { finished = shownId },
                        onAgain = { leave(); turn++ },
                    )
                }
            }
        }
    }
}

// ---- What you need ----

@Composable
private fun Needs(items: List<ToolItem>, need: Need?, query: String, onQuery: (String) -> Unit, modifier: Modifier, onPick: (Need) -> Unit) {
    BoxWithConstraints(modifier) {
        val narrow = maxWidth < 240.dp
        // The blocks share the height, and scroll when the window is too short for all of them.
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).height(maxOf(maxHeight, 560.dp)), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "What do you need right now?", color = Palette.Ink, fontSize = if (narrow) 19.sp else 28.sp, lineHeight = if (narrow) 24.sp else 34.sp,
                fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(end = 14.dp),
            )
            SearchBox(query, "Search ${items.size} tools", Modifier.padding(end = 22.dp), onQuery)
            Need.entries.forEach { n ->
                val on = n == need
                Row(
                    // The one picked runs into the list beside it, so the two read as one.
                    Modifier.weight(1f).fillMaxWidth().padding(end = if (on) 0.dp else 22.dp)
                        .clip(if (on) RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp) else RoundedCornerShape(18.dp))
                        .background(n.tint).semantics { selected = on }.tappable { onPick(n) }
                        .padding(start = if (narrow) 14.dp else 22.dp, end = if (on) 22.dp else if (narrow) 12.dp else 22.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val size = if (narrow) 15 else if (on) 21 else 18
                    Text(n.title, color = n.ink, fontSize = size.sp, lineHeight = (size * 1.22f).sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Text("${items.count { it.need == n }}", color = n.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SearchBox(value: String, hint: String, modifier: Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = true, cursorBrush = SolidColor(Palette.Teal),
        textStyle = TextStyle(color = Palette.Ink, fontSize = 14.sp),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().clip(CircleShape).background(Palette.Card).padding(horizontal = 16.dp, vertical = 11.dp)) {
                if (value.isEmpty()) Text(hint, color = Palette.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
        },
    )
}

// ---- That need's tools ----

@Composable
private fun Shelf(back: Color, square: Boolean, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(topStart = Corner, topEnd = Corner, bottomEnd = Corner, bottomStart = if (square) 0.dp else Corner)).background(back)
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

@Composable
private fun ShelfList(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll), content = content)
        // Out in the margin, so it never covers a tool.
        PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).offset(x = 13.dp).fillMaxHeight())
    }
}

/** What fits today's latest check-in, in a line saying why. */
@Composable
private fun OfferCard(offer: Toolkit.Offer, item: ToolItem, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(item.need.ink).tappable(onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val felt = offer.check.word?.lowercase() ?: offer.check.quadrant.lower
        Text("You checked in as $felt at ${timeLabel(offer.check.minute)}", color = item.need.tint, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            when (offer.basis) {
                Toolkit.Basis.BEST -> "${item.title} has helped you most on days like this."
                Toolkit.Basis.HELPED -> "${item.title} has helped you on days like this."
                Toolkit.Basis.MADE_FOR -> "${item.title} is one to try when you feel $felt."
            },
            color = Color.White, fontSize = 16.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ToolLine(item: ToolItem, record: Toolkit.Record?, on: Boolean, pinned: Boolean, dot: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Card else Color.Transparent).semantics { selected = on }
            .tappable(onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (dot) Box(Modifier.padding(top = 7.dp).size(9.dp).background(item.need.color, CircleShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (pinned) "${item.title}  ★" else item.title, color = Palette.Ink, fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            Text(item.blurb, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) { record?.helped?.let { HelpedBars(it, item.need) } }
            when {
                item.minutes != null -> Text("${item.minutes} min", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1)
                !item.opensOnBench -> Text("›", color = item.need.ink, fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** How much something helped, as five dashes with that many filled in. */
@Composable
internal fun HelpedBars(helped: Double, need: Need) {
    val n = helped.roundToInt().coerceIn(1, 5)
    Row(Modifier.semantics { contentDescription = "Helped $n out of 5" }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(5) { i -> Box(Modifier.size(width = 15.dp, height = 5.dp).background(if (i < n) need.ink else need.color.copy(alpha = 0.22f), CircleShape)) }
    }
}

// ---- The open tool ----

/**
 * One tool, ready to use, with its past uses and what to do next. [onDone] means what was filled in
 * is saved, and [onAgain] starts it over.
 */
@Composable
private fun ToolPanel(item: ToolItem, id: String, record: Toolkit.Record?, modifier: Modifier, onOpen: (ToolItem) -> Unit, onDone: () -> Unit, onAgain: () -> Unit) {
    val state by Repo.state.collectAsState()
    BoxWithConstraints(modifier.clip(RoundedCornerShape(Corner)).background(Palette.Card)) {
        val sides = if (maxWidth < 560.dp) 22.dp else 36.dp
        val inside = maxWidth - sides * 2
        val beside = maxWidth >= SideFrom
        // A page of cards takes all the room there is. Anything to read or fill in stops at a comfortable width.
        val cards = item.page != null || item.id in listOf(Toolkit.CARDS, Toolkit.PARTNER, Toolkit.WORRY)
        Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
            ToolHeader(item, record, Modifier.padding(horizontal = sides))
            Row(Modifier.weight(1f).fillMaxWidth()) {
                val scroll = rememberScrollState()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = sides, vertical = 22.dp).widthIn(max = if (cards) Dp.Infinity else 820.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        CompositionLocalProvider(LocalToolPanel provides inside) { ToolBody(item, id, onDone, onAgain) }
                        if (!beside) PastTimes(item, record)
                    }
                    PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                }
                if (beside && !cards) {
                    val sideScroll = rememberScrollState()
                    Column(Modifier.width(360.dp).fillMaxHeight().verticalScroll(sideScroll).padding(end = sides, top = 22.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        PastTimes(item, record)
                    }
                }
            }
            NextBar(item, state, onOpen, narrow = inside < 480.dp, Modifier.padding(horizontal = sides))
        }
    }
}

@Composable
private fun ToolHeader(item: ToolItem, record: Toolkit.Record?, modifier: Modifier) {
    val state by Repo.state.collectAsState()
    val pinned = item.id in state.settings.pinnedTools
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, color = Palette.Ink, fontSize = 29.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold)
            val used = record?.last?.let { last ->
                val day = dayWord(last.day, Repo.today()).let { if (Repo.today() - last.day < 2) it.lowercase() else "on $it" }
                listOfNotNull("Last used $day.", last.helped?.let(Toolkit::verdict)).joinToString(" ")
            }
            Text(used ?: if (item.kind == ToolItem.Kind.LEARN) "A short idea" else item.blurb, color = Palette.Muted, fontSize = 14.5.sp, lineHeight = 20.sp)
        }
        Text(
            if (pinned) "★ On Today" else "Pin to Today", color = item.need.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.clip(CircleShape).background(item.need.tint).semantics { selected = pinned }.tappable { Toolbox.togglePin(item.id) }.padding(horizontal = 18.dp, vertical = 11.dp),
        )
    }
}

@Composable
private fun ToolBody(item: ToolItem, id: String, onDone: () -> Unit, onAgain: () -> Unit) {
    val library = Repo.byId[item.id]
    when {
        item.page != null -> CardFlow { MePageBody(item.page!!, null, onOpenPractice = { Navigation.request.value = Navigation.Practice(it) }) }
        item.id == Toolkit.UNPACK -> UnpackBench(id.removePrefix(TOOL_UNPACK).removePrefix(":").ifEmpty { null }, item.need, onDone, onAgain)
        item.id == Toolkit.THOUGHT -> ThoughtBench(item.need, onDone, onAgain)
        library?.type == ItemType.LEARN -> IdeaBench(library)
        library != null -> SkillBench(library, item.need, onDone)
        else -> CardFlow { OpenTool(item.id) {} }
    }
}

/** What goes well after the open tool, and somewhere to write about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextBar(item: ToolItem, state: JournalState, onOpen: (ToolItem) -> Unit, narrow: Boolean, modifier: Modifier) {
    val items = Toolbox.all()
    val write = LocalPlatform.current.noteWriter()
    val next = remember(item.id, state.practiceLogs, state.unpacks, state.thoughtRecords) { Toolkit.after(item.id, state, Repo.byId) }.mapNotNull { id -> items.firstOrNull { it.id == id } }
    if (next.isEmpty() && write == null) return
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(color = Palette.Line, thickness = 1.dp)
        FlowRow(
            Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (next.isNotEmpty()) Text("Good to do next", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 6.dp))
            (if (narrow) next.take(1) else next).forEach { t -> NextChip(t.title, t.need) { onOpen(t) } }
            if (write != null) NextChip("Write about it", Need.REFLECT) {
                write(if (item.page != null) "What stood out to me in ${item.title}?" else "What did I notice after ${item.title}?")
            }
        }
    }
}

@Composable
private fun NextChip(label: String, need: Need, onClick: () -> Unit) {
    Text(
        label, color = need.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(need.tint).tappable(onClick).heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 11.dp),
    )
}
