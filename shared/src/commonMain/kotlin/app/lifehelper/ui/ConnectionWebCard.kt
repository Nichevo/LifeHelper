package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Changes
import app.lifehelper.core.ConnectionWeb
import app.lifehelper.core.ConnectionWeb.Kind
import app.lifehelper.core.Tone
import app.lifehelper.core.WithThem
import app.lifehelper.core.Wording
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private fun toneColor(t: Tone?): Color = when (t) {
    Tone.WARM -> Palette.Teal
    Tone.TENSE -> Palette.Tense
    Tone.MIXED -> Palette.Mixed
    null -> Palette.Line
}

internal fun toneWord(t: Tone?): String = when (t) {
    Tone.WARM -> "warm"
    Tone.TENSE -> "tense"
    Tone.MIXED -> "mixed"
    null -> "no clear tone"
}

private fun nodeRadius(kind: Kind): Dp = when (kind) {
    Kind.ME -> 20.dp; Kind.PERSON -> 15.dp; Kind.TOPIC -> 11.dp; Kind.HELPER -> 11.dp; Kind.NEED -> 9.dp
}

/** What changed, under a person's name. */
private fun noteFor(n: ConnectionWeb.Node): Pair<String, Color>? = when {
    n.quiet -> "quiet lately" to Palette.Muted
    n.change == ConnectionWeb.Change.WARMER -> "warmer" to Palette.TealDeep
    n.change == ConnectionWeb.Change.TENSER -> "tenser" to Palette.WoundUpInk
    else -> null
}

/** One person as a screen reader says it. */
private fun spoken(web: ConnectionWeb.Web, n: ConnectionWeb.Node): String {
    val tone = web.edges.firstOrNull { it.from == ConnectionWeb.ME && it.to == n.id }?.tone
    return listOfNotNull(n.label, toneWord(tone), noteFor(n)?.first).joinToString(", ")
}

/** "You with them": how you are with one person or group, next to how you are elsewhere. */
@Composable
internal fun WithThemView(v: WithThem.View, today: Long, titled: Boolean = true) {
    if (titled) Text(v.title, color = Palette.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    if (v.months.count { it.second != null } >= 2) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            v.months.forEach { (day, tone) ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.fillMaxWidth().height(10.dp).background(toneColor(tone), RoundedCornerShape(5.dp)))
                    Text(Changes.monthLabel(day) + (tone?.let { ": ${toneWord(it)}" } ?: ""), color = Palette.Muted, fontSize = 11.sp)
                }
            }
        }
    }
    v.lines.forEach { l ->
        Column(
            Modifier.fillMaxWidth().background(Palette.Ground, RoundedCornerShape(12.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Hint(l.title + if (l.early) " · early guess" else "")
            Text(l.text, color = Palette.Ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    if (v.topic != null || v.worries.isNotEmpty()) {
        Column(
            Modifier.fillMaxWidth().background(Palette.WoundUp, RoundedCornerShape(12.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            v.topic?.let { Text("Comes up most: ${Wording.midSentence(it)}.", color = Palette.WoundUpInk, fontSize = 14.sp, lineHeight = 20.sp) }
            v.helped?.let { Text("$it helped around then.", color = Palette.WoundUpInk, fontSize = 14.sp, lineHeight = 20.sp) }
            v.worries.forEach { Text("On your worry map: ${Wording.midSentence(it)}.", color = Palette.WoundUpInk, fontSize = 14.sp, lineHeight = 20.sp) }
        }
    }
    if (v.isEmpty) Hint("Nothing here yet. Tag them when you check in, or answer a question below.")
    val next = v.next ?: return
    var asking by rememberSaveable(v.title) { mutableStateOf(false) }
    if (asking) {
        QuickQuestionBody(next, today)
        TextButton(onClick = { asking = false }) { Text("Done for now", color = Palette.TealDeep, fontWeight = FontWeight.Bold) }
    } else {
        PrimaryButton("Answer a question about this", { asking = true })
    }
}

/** Places me in the middle, people on an inner ring, everything else on an outer ring. */
private fun layout(web: ConnectionWeb.Web, w: Float, h: Float, sideRoom: Float, endRoom: Float): Map<String, Offset> {
    val c = Offset(w / 2, h / 2)
    // An oval that fills the card, with room for the labels at its edges.
    val rx = w / 2 - sideRoom
    val ry = h / 2 - endRoom
    val people = web.nodes.filter { it.kind == Kind.PERSON }.sortedBy { it.group ?: "~" }
    val outer = web.nodes.filter { it.kind != Kind.PERSON && it.kind != Kind.ME }
    val pos = mutableMapOf(ConnectionWeb.ME to c)
    fun ring(list: List<ConnectionWeb.Node>, start: Double, radius: (Int) -> Float) {
        list.forEachIndexed { i, n ->
            val a = start + 2 * Math.PI * i / list.size.coerceAtLeast(1)
            pos[n.id] = Offset(c.x + rx * radius(i) * cos(a).toFloat(), c.y + ry * radius(i) * sin(a).toFloat())
        }
    }
    ring(people, -Math.PI / 2) { 0.45f }
    // Neighbours sit at two depths, so their labels don't run into each other.
    ring(outer, -Math.PI / 2 + Math.PI / outer.size.coerceAtLeast(1)) { i ->
        when {
            outer.size < 8 -> 1f
            outer.size % 2 == 1 && i == outer.lastIndex -> 0.88f
            i % 2 == 0 -> 1f
            else -> 0.76f
        }
    }
    return pos
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionWebCard(onOpenPractice: (String) -> Unit, tall: Boolean = false) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val full = remember(state, today) { ConnectionWeb.build(state, Repo.byId, today) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    val web = remember(full, group) { group?.takeIf { it in full.groups() }?.let { full.onlyGroup(it) } ?: full }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink, textAlign = TextAlign.Center)

    LhCard {
        CardTitle("My connection web")
        if (web.nodes.size <= 1) {
            Hint("This fills in as you check in, answer questions and say who they're about. You can also add people, needs and topics yourself.")
            WebAddForm()
            return@LhCard
        }
        Column(
            Modifier.fillMaxWidth().background(Palette.TealSoft, RoundedCornerShape(14.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("THIS MONTH", color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(full.headline, color = Palette.Ink, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
            if (full.basis.isNotEmpty()) Hint(full.basis)
        }
        Hint("Line colour is the usual tone. Tap a person to see how you are with them.")
        val groups = full.groups()
        if (groups.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("All", group == null, { group = null; selected = null })
                groups.keys.forEach { g -> SelectChip(g, group == g, { group = g; selected = null }) }
            }
        }
        val positions = remember { mutableMapOf<String, Offset>() }
        Canvas(
            Modifier.fillMaxWidth().height(if (tall) 460.dp else 340.dp)
                .semantics { contentDescription = "Connection web. " + web.nodes.filter { it.kind == Kind.PERSON }.joinToString(". ") { n -> spoken(web, n) } }
                .pointerInput(web) {
                    detectTapGestures { tap ->
                        val hit = positions.minByOrNull { (_, p) -> (p - tap).getDistance() }
                        selected = hit?.takeIf { (it.value - tap).getDistance() < 32.dp.toPx() }?.key
                            ?.takeIf { it != selected }
                    }
                },
        ) {
            val pos = layout(web, size.width, size.height, 38.dp.toPx(), 28.dp.toPx())
            positions.clear()
            positions.putAll(pos)
            val focus = selected
            val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
            web.edges.forEach { e ->
                val a = pos[e.from] ?: return@forEach
                val b = pos[e.to] ?: return@forEach
                val on = focus == null || e.from == focus || e.to == focus
                drawLine(
                    toneColor(e.tone).copy(alpha = if (!on) 0.15f else if (e.quiet) 0.4f else 0.9f), a, b,
                    strokeWidth = (1.5f + min(e.count, 6)).dp.toPx(),
                    pathEffect = if (e.quiet) dashes else null,
                )
            }
            web.nodes.forEach { n ->
                val p = pos[n.id] ?: return@forEach
                val on = focus == null || n.id == focus || web.edgesOf(focus).any { it.from == n.id || it.to == n.id }
                val alpha = if (on) 1f else 0.3f
                val radius = nodeRadius(n.kind).toPx()
                val fill = when (n.kind) {
                    Kind.ME -> Palette.Night; Kind.PERSON -> Palette.TealDeep; Kind.TOPIC -> Palette.Card
                    Kind.HELPER -> Palette.Mint; Kind.NEED -> Palette.TealSoft
                }
                if (n.quiet) {
                    // Still there, only faded: nothing with them this month.
                    drawCircle(Palette.Card, radius, p)
                    drawCircle(Palette.Muted.copy(alpha = alpha), radius, p, style = Stroke(1.5.dp.toPx(), pathEffect = dashes))
                } else {
                    drawCircle(fill.copy(alpha = alpha), radius, p)
                    drawCircle(Palette.Ink.copy(alpha = 0.5f * alpha), radius, p, style = Stroke(1.dp.toPx()))
                }
                if (n.id == focus) drawCircle(Palette.Teal, radius + 4.dp.toPx(), p, style = Stroke(2.dp.toPx()))
            }
            val placed = mutableListOf<Rect>()
            val circles = web.nodes.mapNotNull { n -> pos[n.id]?.let { n.id to Rect(it, nodeRadius(n.kind).toPx()) } }
            // Labels go on last, each on a light patch, so lines and circles don't cut through them.
            web.nodes.forEach { n ->
                val p = pos[n.id] ?: return@forEach
                val on = focus == null || n.id == focus || web.edgesOf(focus).any { it.from == n.id || it.to == n.id }
                val alpha = if (on) 1f else 0.3f
                val radius = nodeRadius(n.kind).toPx()
                val text = (if (n.label.length > 16) n.label.take(15).trimEnd() + "…" else n.label).replaceFirstChar { it.uppercase() }
                val m = measurer.measure(
                    buildAnnotatedString {
                        append(text)
                        noteFor(n)?.let { (note, color) ->
                            append("\n")
                            withStyle(SpanStyle(color = color.copy(alpha = alpha), fontWeight = FontWeight.Bold)) { append(note) }
                        }
                    },
                    labelStyle.copy(color = labelStyle.color.copy(alpha = alpha)),
                )
                val edge = 2.dp.toPx()
                val below = (p.y + radius + edge).coerceAtMost(size.height - m.size.height)
                val above = (p.y - radius - edge - m.size.height).coerceAtLeast(0f)
                // Under the circle, unless another label or circle is already there. Then over it, or a little to one side.
                val spots = listOf(0f, -0.3f, 0.3f).flatMap { aside ->
                    val left = (p.x + m.size.width * (aside - 0.5f)).coerceIn(0f, size.width - m.size.width)
                    listOf(below, above).map { top -> Rect(Offset(left, top), Size(m.size.width.toFloat(), m.size.height.toFloat())) }
                }
                val spot = spots.minBy { s -> placed.count { it.overlaps(s) } * 2 + circles.count { (id, c) -> id != n.id && c.overlaps(s) } }
                placed += spot
                val x = spot.left
                val y = spot.top
                drawRoundRect(
                    Palette.Card.copy(alpha = 0.8f * alpha), Offset(x - edge, y),
                    Size(m.size.width + 2 * edge, m.size.height.toFloat()), CornerRadius(4.dp.toPx()),
                )
                drawText(m, topLeft = Offset(x, y))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Tone.WARM, Tone.MIXED, Tone.TENSE).forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(10.dp).background(toneColor(t), CircleShape))
                    Hint(toneWord(t))
                }
            }
        }

        val focus = selected?.let { web.node(it) }
        if (focus != null) {
            val them = remember(state, focus.id, today) { WithThem.of(state, Repo.byId, focus, today) }
            if (them != null) WithThemView(them, today) else CardTitle(focus.label)
            // The web says enough by itself most of the time, so corrections open on request.
            var fixing by rememberSaveable(focus.id) { mutableStateOf(focus.kind != Kind.PERSON) }
            val links = web.edgesOf(focus.id)
            if (fixing) links.forEach { e -> LinkEditor(web, e) }
            if (focus.kind == Kind.PERSON && links.isNotEmpty()) {
                TextButton(onClick = { fixing = !fixing }) { Text(if (fixing) "Done correcting" else "Correct the links", color = Palette.TealDeep) }
            }
        } else {
            // Only groups with names in them: "Work: Work" says nothing.
            web.groups().filter { (g, people) -> people.any { it.label != g } }.forEach { (g, people) ->
                Hint("$g: " + people.joinToString(", ") { it.label })
            }
        }

        WebAddForm()
        ManualItemsList()

        if (web.growth.isNotEmpty()) {
            CardTitle("Growth edges")
            Hint("Places that are often hard, with one thing to try.")
            web.growth.forEach { g ->
                Text(g.text, color = Palette.Ink, fontSize = 14.sp)
                g.practiceId?.let { pid ->
                    Repo.byId[pid]?.let { p -> SecondaryButton("Try: ${p.title}", { onOpenPractice(pid) }, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
