package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ConnectionWeb
import app.lifehelper.core.ConnectionWeb.Kind
import app.lifehelper.core.Tone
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

private fun toneWord(t: Tone?): String = when (t) {
    Tone.WARM -> "warm"
    Tone.TENSE -> "tense"
    Tone.MIXED -> "mixed"
    null -> "no clear tone"
}

private fun nodeRadius(kind: Kind): Dp = when (kind) {
    Kind.ME -> 20.dp; Kind.PERSON -> 15.dp; Kind.TOPIC -> 11.dp; Kind.HELPER -> 11.dp; Kind.NEED -> 9.dp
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
    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)

    LhCard {
        CardTitle("My connection web")
        Hint("You in the middle, people around you, then topics and what helps. Line colour is the usual tone. Tap anything to see or correct its links.")
        if (web.nodes.size <= 1) {
            Hint("This fills in as you answer prompts and say who they're about. You can also add people, needs and topics yourself.")
            WebAddForm()
            return@LhCard
        }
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
                .semantics { contentDescription = "Connection web with ${web.nodes.size - 1} people and topics. Details are listed below." }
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
            web.edges.forEach { e ->
                val a = pos[e.from] ?: return@forEach
                val b = pos[e.to] ?: return@forEach
                val on = focus == null || e.from == focus || e.to == focus
                drawLine(
                    toneColor(e.tone).copy(alpha = if (on) 0.9f else 0.15f), a, b,
                    strokeWidth = (1.5f + min(e.count, 6)).dp.toPx(),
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
                drawCircle(fill.copy(alpha = alpha), radius, p)
                drawCircle(Palette.Ink.copy(alpha = 0.5f * alpha), radius, p, style = Stroke(1.dp.toPx()))
                if (n.id == focus) drawCircle(Palette.Teal, radius + 4.dp.toPx(), p, style = Stroke(2.dp.toPx()))
            }
            val placed = mutableListOf<Rect>()
            // Labels go on last, each on a light patch, so lines and circles don't cut through them.
            web.nodes.forEach { n ->
                val p = pos[n.id] ?: return@forEach
                val on = focus == null || n.id == focus || web.edgesOf(focus).any { it.from == n.id || it.to == n.id }
                val alpha = if (on) 1f else 0.3f
                val radius = nodeRadius(n.kind).toPx()
                val text = if (n.label.length > 16) n.label.take(15) + "…" else n.label
                val m = measurer.measure(text, labelStyle.copy(color = labelStyle.color.copy(alpha = alpha)))
                val x = (p.x - m.size.width / 2).coerceIn(0f, size.width - m.size.width)
                val edge = 2.dp.toPx()
                val below = (p.y + radius + edge).coerceAtMost(size.height - m.size.height)
                val above = (p.y - radius - edge - m.size.height).coerceAtLeast(0f)
                // Under the circle, unless another label is already there.
                fun at(y: Float) = Rect(Offset(x, y), Size(m.size.width.toFloat(), m.size.height.toFloat()))
                val y = listOf(below, above).firstOrNull { c -> placed.none { it.overlaps(at(c)) } } ?: below
                placed += at(y)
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
            CardTitle(focus.label + (focus.group?.let { " · $it" } ?: ""))
            web.edgesOf(focus.id).forEach { e -> LinkEditor(web, e) }
        } else {
            web.groups().forEach { (g, people) ->
                Hint("$g: " + people.joinToString(", ") { it.label })
            }
            web.edges.sortedByDescending { it.count }.take(6).forEach { e ->
                val a = web.node(e.from)?.label ?: e.from
                val b = web.node(e.to)?.label ?: e.to
                Hint("$a – $b: ${toneWord(e.tone)}" + if (e.edited) " (set by you)" else ", ${e.count} time${if (e.count == 1) "" else "s"}")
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
