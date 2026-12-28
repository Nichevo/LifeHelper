package app.lifehelper.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ConnectionWeb
import app.lifehelper.core.ConnectionWeb.Kind
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.JournalState
import app.lifehelper.core.PersonRole
import app.lifehelper.core.Tone
import app.lifehelper.core.WebMap
import app.lifehelper.core.WithThem
import app.lifehelper.data.Repo
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LinkEditor
import app.lifehelper.ui.LocalOnDark
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.ManualItemsList
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.PaneScrollbar
import app.lifehelper.ui.Tab
import app.lifehelper.ui.WebAddForm
import app.lifehelper.ui.WithThemView
import app.lifehelper.ui.quadrantDot
import app.lifehelper.ui.sliderColors
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette
import app.lifehelper.ui.toneWord
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** Tones and kinds as they show on the dark map. */
private val WarmLine = Color(0xFF46A995)
private val TenseLine = Color(0xFFE08B6F)
private val MixedLine = Color(0xFFDDAE3A)
private val PlainLine = Color(0xFF8FA6AE)
private val TopicFill = Color(0xFFB3A6DE)
private val NeedFill = Color(0xFFC3D2D7)

private fun onNight(tone: Tone?): Color = when (tone) {
    Tone.WARM -> WarmLine
    Tone.TENSE -> TenseLine
    Tone.MIXED -> MixedLine
    null -> PlainLine
}

private fun nodeLabel(n: ConnectionWeb.Node): String = if (n.kind == Kind.ME) "You" else n.label.replaceFirstChar { it.uppercase() }

/**
 * The connection web across a big PC window. Pick a bubble and what's behind it opens at the
 * side; slide back to see how it looked in earlier weeks.
 */
@Composable
internal fun MapScreen(padding: PaddingValues, onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val frames = remember(state, today) { WebMap.history(state, Repo.byId, today) }
    var weeksBack by remember(frames.size) { mutableIntStateOf(0) }
    val frame = frames[frames.lastIndex - weeksBack]
    val now = frames.last().web
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    val asked by Navigation.mapNode.collectAsState()
    val focus = asked?.let { now.node(it) } ?: now.nodes.filter { it.kind == Kind.PERSON && it.weight > 0 }.maxByOrNull { it.weight } ?: now.node(ConnectionWeb.ME)!!
    val pick = { id: String -> Navigation.mapNode.value = id }

    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val aside = (maxWidth * 0.25f).coerceIn(310.dp, 460.dp)
        val tall = maxHeight
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().background(Palette.Night).padding(horizontal = 28.dp, vertical = 20.dp)) {
                CompositionLocalProvider(LocalOnDark provides true) {
                    MapHeader(frame, today, now.groups().keys.toList(), group, { group = it }, onAdd = { pick(ConnectionWeb.ME) })
                    Bubbles(frames, frame.web, focus.id, group, pick, Modifier.weight(1f).fillMaxWidth())
                    if (frames.size > 1) LookBack(frames, weeksBack, today) { weeksBack = it }
                }
            }
            Drawer(state, frame, focus, today, pick, onOpenPractice, short = tall < 760.dp, Modifier.width(aside).fillMaxHeight())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapHeader(frame: WebMap.Frame, today: Long, groups: List<String>, group: String?, onGroup: (String?) -> Unit, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                frame.web.headline, color = Palette.NightText, lineHeight = 1.2.em, autoSize = TextAutoSize.StepBased(16.sp, 24.sp, 1.sp),
                fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(max = 58.dp),
            )
            Text(
                if (frame.day == today) "Bigger means it comes up more. Pick anything to open it." else "As it looked on ${WebMap.frameLabel(frame, today)}.",
                color = Palette.NightMuted, fontSize = 13.5.sp, lineHeight = 18.sp,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Key("Warm") { drawLine(WarmLine, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round) }
                Key("A bit of both") { drawLine(MixedLine, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round) }
                Key("Tense") { drawLine(TenseLine, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Key("Topics") { drawCircle(TopicFill, 5.dp.toPx()) }
                Key("Needs") { drawCircle(NeedFill, 5.dp.toPx()) }
                Key("What helps") { drawCircle(Palette.Mint, 5.dp.toPx()) }
            }
        }
    }
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (groups.size > 1) (listOf<String?>(null) + groups).forEach { g -> NightChip(g ?: "Everyone", g == group) { onGroup(g) } }
        NightChip("+ Add", false, onAdd)
    }
}

@Composable
private fun NightChip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (on) Palette.Night else Palette.NightMuted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(if (on) Palette.Mint else Palette.NightRaised.copy(alpha = 0.6f))
            .semantics { selected = on }.tappable(onClick).padding(horizontal = 13.dp, vertical = 6.dp),
    )
}

@Composable
private fun Key(label: String, mark: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(18.dp, 12.dp), mark)
        Text(label, color = Palette.NightMuted, fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
    }
}

// ---- The bubbles ----

@Composable
private fun Bubbles(frames: List<WebMap.Frame>, web: ConnectionWeb.Web, focus: String, group: String?, onPick: (String) -> Unit, modifier: Modifier) {
    var over by remember { mutableStateOf<String?>(null) }
    BoxWithConstraints(modifier) {
        // Worked out again every 24dp, not at every step while the window is being resized.
        val across = (maxWidth.value / 24).toInt() * 24f
        val down = (maxHeight.value / 24).toInt() * 24f
        val places = remember(frames, across, down) { WebMap.place(frames.map { it.web }, across, down) }
        // While the mouse is on a bubble, or a group is picked, everything it isn't linked to steps back.
        val lit = remember(web, over, group) {
            val kept = over?.let { id -> web.edgesOf(id).flatMap { listOf(it.from, it.to) } + id }
                ?: group?.takeIf { it in web.groups() }?.let { g -> web.onlyGroup(g).nodes.map { it.id } }
            kept?.toSet()
        }
        Canvas(Modifier.fillMaxSize()) {
            val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 7.dp.toPx()))
            web.edges.forEach { e ->
                val a = places.spots[e.from] ?: return@forEach
                val b = places.spots[e.to] ?: return@forEach
                val from = web.node(e.from)?.let(places::radius) ?: return@forEach
                val to = web.node(e.to)?.let(places::radius) ?: return@forEach
                val far = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                val ux = (b.x - a.x) / far
                val uy = (b.y - a.y) / far
                if (far <= from + to + 12) return@forEach
                val on = lit == null || (e.from in lit && e.to in lit && (over == null || e.from == over || e.to == over))
                drawLine(
                    onNight(e.tone).copy(alpha = if (!on) 0.12f else if (e.quiet) 0.45f else 0.8f),
                    Offset((a.x + ux * (from + 6)).dp.toPx(), (a.y + uy * (from + 6)).dp.toPx()), Offset((b.x - ux * (to + 6)).dp.toPx(), (b.y - uy * (to + 6)).dp.toPx()),
                    strokeWidth = (1.5f + min(e.count, 9) * 0.9f).dp.toPx(), cap = StrokeCap.Round, pathEffect = if (e.quiet) dashes else null,
                )
            }
        }
        web.nodes.forEach { n ->
            val spot = places.spots[n.id] ?: return@forEach
            key(n.id) {
                Bubble(
                    n, web.edges.firstOrNull { it.from == ConnectionWeb.ME && it.to == n.id }?.tone, places.radius(n).dp, spot, picked = n.id == focus,
                    dim = lit != null && n.id !in lit, onOver = { on -> if (on) over = n.id else if (over == n.id) over = null }, onPick = { onPick(n.id) },
                )
            }
        }
    }
}

@Composable
private fun Bubble(n: ConnectionWeb.Node, tone: Tone?, radius: Dp, spot: WebMap.Spot, picked: Boolean, dim: Boolean, onOver: (Boolean) -> Unit, onPick: () -> Unit) {
    val r by animateDpAsState(radius)
    val fill = when (n.kind) {
        Kind.ME -> Palette.NightText
        Kind.PERSON -> onNight(tone)
        Kind.TOPIC -> TopicFill
        Kind.HELPER -> Palette.Mint
        Kind.NEED -> NeedFill
    }
    // Someone who hasn't come up this month is still there, as an outline.
    val faded = n.kind == Kind.PERSON && (n.quiet || n.weight == 0)
    val label = nodeLabel(n)
    val note = when {
        n.quiet -> "quiet lately"
        n.change == ConnectionWeb.Change.WARMER -> "warmer"
        n.change == ConnectionWeb.Change.TENSER -> "tenser"
        else -> null
    }
    Box(
        Modifier.offset(spot.x.dp - r - 5.dp, spot.y.dp - r - 5.dp).size((r + 5.dp) * 2).alpha(if (dim) 0.22f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        if (picked) Box(Modifier.fillMaxSize().border(2.5.dp, Color.White, CircleShape))
        Box(
            Modifier.size(r * 2).clip(CircleShape).background(if (faded) Palette.NightRaised else fill).then(if (faded) Modifier.border(1.5.dp, fill, CircleShape) else Modifier)
                .semantics {
                    selected = picked
                    contentDescription = listOfNotNull(label, if (n.kind == Kind.PERSON) toneWord(tone) else null, note).joinToString(", ")
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) when (awaitPointerEvent().type) {
                            PointerEventType.Enter -> onOver(true)
                            PointerEventType.Exit -> onOver(false)
                            else -> Unit
                        }
                    }
                }.tappable(onPick).padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            // As large as the bubble allows without breaking its longest word.
            val word = label.split(' ').maxOf { it.length }.coerceAtLeast(3)
            val size = min(radius.value * if (n.kind == Kind.ME) 0.34f else 0.3f, (radius.value * 2 - 12) / (word * 0.62f)).coerceIn(9f, 20f)
            Text(
                label, color = if (faded) Palette.NightText else Palette.Ink, lineHeight = 1.15.em, fontWeight = FontWeight.ExtraBold,
                autoSize = TextAutoSize.StepBased(8.sp, size.sp, 0.5.sp), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        if (note != null) Text(
            note, color = Palette.NightText, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            modifier = Modifier.align(Alignment.BottomCenter).offset(y = 6.dp).background(Palette.Night, CircleShape).border(1.dp, Palette.NightRaised, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun LookBack(frames: List<WebMap.Frame>, weeksBack: Int, today: Long, onChange: (Int) -> Unit) {
    val last = frames.lastIndex
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("How it looked", color = Palette.NightText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
        Text(WebMap.frameLabel(frames.first(), today), color = Palette.NightMuted, fontSize = 13.sp)
        Slider(
            (last - weeksBack).toFloat(), { onChange(last - it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = "How it looked in earlier weeks" },
            valueRange = 0f..last.toFloat(), steps = (last - 1).coerceAtLeast(0), colors = sliderColors(),
        )
        Text("Today", color = Palette.NightMuted, fontSize = 13.sp)
    }
}

// ---- What's behind the picked bubble ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Drawer(state: JournalState, frame: WebMap.Frame, focus: ConnectionWeb.Node, today: Long, onPick: (String) -> Unit, onOpenPractice: (String) -> Unit, short: Boolean, modifier: Modifier) {
    val then = remember(state, frame.day, today) { if (frame.day == today) state else WebMap.asOf(state, frame.day) }
    val web = frame.web
    // Looking back past when something first came up, there's nothing to say about it yet.
    val node = web.node(focus.id)
    Column(modifier.background(Palette.Card).padding(horizontal = 24.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val about = remember(then, node, frame.day) { node?.let { WebMap.about(then, Repo.byId, it, frame.day, lookingBack = frame.day != today) } }
        val question = about?.question?.takeIf { frame.day == today }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (frame.day != today) Text("As it looked on ${WebMap.frameLabel(frame, today)}", color = Palette.Teal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(nodeLabel(focus), color = Palette.Ink, lineHeight = 1.2.em, autoSize = TextAutoSize.StepBased(17.sp, 25.sp, 1.sp), fontWeight = FontWeight.ExtraBold, maxLines = 2)
            val line = when {
                node == null -> "Hadn't come up yet."
                focus.kind == Kind.ME -> web.basis.ifEmpty { null }
                focus.kind == Kind.HELPER -> "Something that helps you"
                focus.kind == Kind.NEED -> "Something you need"
                else -> about?.counted ?: "Nothing in the last two months"
            }
            line?.let { Hint(it) }
        }
        key(focus.id) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (node != null && about != null) when (node.kind) {
                        Kind.ME -> You(web, onOpenPractice)
                        Kind.HELPER -> Helper(state, node, onOpenPractice)
                        else -> Behind(then, web, node, about, frame.day, onPick, onOpenPractice)
                    }
                    if (question != null && short) Ask(state, focus, question, onOpenPractice)
                }
                PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).offset(x = 16.dp).fillMaxHeight())
            }
        }
        if (question != null && !short) Ask(state, focus, question, onOpenPractice)
    }
}

/** A question about them, to write about or to send. Kept in sight at the bottom, unless the window is too short for that. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Ask(state: JournalState, focus: ConnectionWeb.Node, question: String, onOpenPractice: (String) -> Unit) {
    val write = LocalPlatform.current.noteWriter()
    val partner = state.profile.people.firstOrNull { ConnectionWeb.personId(it.name) == focus.id }?.role == PersonRole.PARTNER || focus.id == "role:partner"
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.LitUp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(question, color = Palette.Ink, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
        if (write != null || partner) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (write != null) DrawerButton("Write in Obsidian", main = true) { write(question) }
            if (partner) DrawerButton("Send them a question", main = write == null) { onOpenPractice(TOOL_PARTNER) }
        }
    }
}

@Composable
private fun DrawerButton(label: String, main: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (main) Color.White else Palette.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(if (main) Palette.Teal else Palette.Card).tappable(onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/** A person, a topic or a need: how it feels, what it goes with, and what was written. */
@Composable
private fun Behind(state: JournalState, web: ConnectionWeb.Web, node: ConnectionWeb.Node, about: WebMap.About, day: Long, onPick: (String) -> Unit, onOpenPractice: (String) -> Unit) {
    if (about.checks.size >= 2) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SmallGrid(about.checks, Modifier.size(136.dp, 118.dp))
            about.felt?.let { Said(it, Modifier.weight(1f)) }
        }
    } else about.felt?.let { Said(it) }

    val links = web.edgesOf(node.id)
    val others = links.mapNotNull { e -> web.node(if (e.from == node.id) e.to else e.from)?.let { it to e } }.filter { (n, _) -> n.kind != Kind.ME }.sortedByDescending { (_, e) -> e.count }
    if (others.isNotEmpty()) Part(if (node.kind == Kind.PERSON) "What comes up with them" else "Who it goes with") {
        others.take(6).forEach { (n, e) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tappable { onPick(n.id) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Canvas(Modifier.size(14.dp)) { toneMark(center, 5.dp.toPx(), e.tone) }
                Text(nodeLabel(n), color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Hint(listOfNotNull(e.tone?.let(::toneWord), if (e.count > 1) "${e.count} times" else null).joinToString(", "))
            }
        }
    }
    web.growth.filter { it.edgeFrom == node.id || it.edgeTo == node.id }.take(1).forEach { g ->
        g.practiceId?.let { Repo.byId[it] }?.let { p -> Part("Worth a try") { Said(g.text); DeskLink("Try ${p.title}") { onOpenPractice(p.id) } } }
    }

    val notes = LocalPlatform.current.notesAbout(about.notes)
    val said = notes.map { Triple(it.day, it.text, it.open as (() -> Unit)?) } + about.quotes.map { Triple(it.day, it.text, null) }
    if (said.isNotEmpty() || about.notes.isNotEmpty()) Part("Lately") {
        said.sortedByDescending { it.first }.take(4).forEach { (on, text, open) ->
            Column {
                Text("“$text”", color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 21.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DeskLink(dayWord(on, day)) { Navigation.timelineDay.value = on; Navigation.request.value = Navigation.GoTab(Tab.TIMELINE) }
                    if (open != null) DeskLink("Open in Obsidian", open)
                }
            }
        }
        // The notes themselves may be on another device.
        if (notes.isEmpty()) about.notes.forEach { l -> Hint("In your note “${l.noteTitle ?: "untitled"}”, ${dayWord(l.day, day).let { if (it == "Today" || it == "Yesterday") it.lowercase() else it }}") }
    }

    if (node.kind == Kind.PERSON) remember(state, node.id, day) { WithThem.of(state, Repo.byId, node, day) }?.let { v ->
        if (!v.isEmpty || v.next != null) Part(v.title) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { WithThemView(v, day, titled = false) } }
    }
    if (links.isNotEmpty()) {
        var fixing by rememberSaveable { mutableStateOf(false) }
        DeskLink(if (fixing) "Done correcting" else "Correct the links") { fixing = !fixing }
        if (fixing) links.forEach { LinkEditor(web, it) }
    }
}

@Composable
private fun Helper(state: JournalState, node: ConnectionWeb.Node, onOpenPractice: (String) -> Unit) {
    val id = node.id.removePrefix("helper:")
    val marks = state.practiceLogs.filter { it.practiceId == id }.mapNotNull { it.helped }
    if (marks.isNotEmpty()) Said("You gave it ${"%.1f".format(marks.average()).removeSuffix(".0")} out of 5 over ${marks.size} go${if (marks.size == 1) "" else "es"}.")
    Repo.byId[id]?.let { Said(it.text) }
    DrawerButton("Open it", main = true) { onOpenPractice(id) }
}

/** The whole web at a glance, and adding to it. */
@Composable
private fun You(web: ConnectionWeb.Web, onOpenPractice: (String) -> Unit) {
    if (web.nodes.size <= 1) Said("This fills in as you check in, answer questions and say who they're about. You can also add people, needs and topics yourself.")
    if (web.growth.isNotEmpty()) Part("Places that are often hard") {
        web.growth.forEach { g ->
            Said(g.text)
            g.practiceId?.let { Repo.byId[it] }?.let { p -> DeskLink("Try ${p.title}") { onOpenPractice(p.id) } }
        }
    }
    WebAddForm()
    ManualItemsList()
}

/** Each check-in with them, on a feeling grid too small to need labels: the words beside it say the same. */
@Composable
private fun SmallGrid(checks: List<FeelingCheck>, modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(14.dp)).semantics { contentDescription = "${checks.size} check-ins on the feeling grid" }) {
        val gap = 1.dp.toPx()
        val half = Size(size.width / 2 - gap, size.height / 2 - gap)
        drawRect(Palette.WoundUp, Offset.Zero, half)
        drawRect(Palette.LitUp, Offset(size.width / 2 + gap, 0f), half)
        drawRect(Palette.Low, Offset(0f, size.height / 2 + gap), half)
        drawRect(Palette.Settled, Offset(size.width / 2 + gap, size.height / 2 + gap), half)
        val r = 4.5.dp.toPx()
        checks.take(30).reversed().forEach { c ->
            val at = Offset(((c.pleasant + 100) / 200f * size.width).coerceIn(r * 1.5f, size.width - r * 1.5f), ((100 - c.energy) / 200f * size.height).coerceIn(r * 1.5f, size.height - r * 1.5f))
            drawCircle(Palette.Card, r + 1.5.dp.toPx(), at)
            drawCircle(quadrantDot(c.quadrant), r, at)
        }
    }
}
