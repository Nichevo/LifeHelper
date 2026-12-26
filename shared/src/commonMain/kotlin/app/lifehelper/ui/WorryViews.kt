package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.JournalState
import app.lifehelper.core.Risk
import app.lifehelper.core.RiskArea
import app.lifehelper.core.Safety
import app.lifehelper.core.Wording
import app.lifehelper.core.WorryMap
import app.lifehelper.core.WorryRating
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.roundToInt

private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy")
private fun monthOf(day: Long): String = LocalDate.ofEpochDay(day).format(monthYear)

fun worryColor(kind: WorryMap.Kind): Color = when (kind) {
    WorryMap.Kind.OVER -> Palette.Tense
    WorryMap.Kind.BLIND -> Palette.LowInk
    WorryMap.Kind.MATCHED -> Palette.Teal
}

@Composable
private fun TenSlider(label: String, low: String, high: String, value: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        Text("$value", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Palette.TealDeep)
    }
    Slider(
        value = value.toFloat(), onValueChange = { onChange(it.roundToInt()) }, valueRange = 0f..10f, steps = 9,
        colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Hint(low)
        Hint(high)
    }
}

/** Three ratings for one risk: worry, then likelihood and impact on their own. */
@Composable
fun WorryRater(risk: Risk, last: WorryRating?, today: Long, onSaved: () -> Unit = {}) {
    var worry by rememberSaveable(risk.id) { mutableIntStateOf(last?.worry ?: 5) }
    var likely by rememberSaveable(risk.id) { mutableIntStateOf(last?.likelihood ?: 5) }
    var impact by rememberSaveable(risk.id) { mutableIntStateOf(last?.impact ?: 5) }
    // Three untouched sliders would save as a real 5, 5 and 5.
    var touched by rememberSaveable(risk.id) { mutableStateOf(last != null) }
    last?.let {
        Hint("Last time, in ${monthOf(it.day)}: worry ${it.worry}, likely ${it.likelihood}, impact ${it.impact}. Has it moved?", Palette.TealDeep)
    }
    TenSlider("How much it worries you", "Not at all", "A lot", worry) { worry = it; touched = true }
    Hint("Now leave the feeling aside for these two.")
    TenSlider(WorryMap.likelihoodQuestion(risk), "Very unlikely", "Very likely", likely) { likely = it; touched = true }
    TenSlider("How bad it would be", "Minor", "Life-changing", impact) { impact = it; touched = true }
    PrimaryButton("Save", {
        Repo.update { WorryMap.rate(it, risk.id, worry, likely, impact, today) }
        onSaved()
    }, Modifier.fillMaxWidth(), enabled = touched)
    if (!touched) Hint("Move a slider to save.")
}

/** Why a gap is there: pick reasons, and for an over-worry, follow it down. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorryWhyBody(point: WorryMap.Point, today: Long, onSafety: (Safety.Level) -> Unit) {
    var picked by rememberSaveable(point.risk.id) { mutableStateOf(listOf<String>()) }
    var meaning by rememberSaveable(point.risk.id) { mutableStateOf("") }
    Hint("You rated it worry ${point.rating.worry}, likely ${point.rating.likelihood}, impact ${point.rating.impact}.")
    Hint("Pick any that fit.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WorryMap.reasonsFor(point.kind).forEach { c ->
            SelectChip(c, c in picked, { picked = if (c in picked) picked - c else picked + c }, pill = false)
        }
    }
    if (point.kind == WorryMap.Kind.OVER) {
        Text(WorryMap.MEANING_QUESTION, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        Hint("Keep asking it of each answer. It often ends at a value or an old fear.")
        OutlinedTextField(meaning, { meaning = it }, Modifier.fillMaxWidth(), placeholder = { Text("Optional") })
    }
    PrimaryButton("Save", {
        Repo.update { WorryMap.answerWhy(it, point.risk.id, point.kind, picked, meaning, today) }
        val level = Safety.check(meaning)
        if (level != Safety.Level.NONE) onSafety(level)
    }, Modifier.fillMaxWidth(), enabled = picked.isNotEmpty() || meaning.isNotBlank())
}

/** The day's worry question on the Today card. */
@Composable
fun WorryQuestionBody(q: WorryMap.Question, today: Long, onSafety: (Safety.Level) -> Unit) {
    when (q) {
        is WorryMap.Question.Rate -> {
            Text(q.risk.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink, lineHeight = 25.sp)
            Hint(q.risk.area.label)
            WorryRater(q.risk, q.last, today)
        }
        is WorryMap.Question.Why -> {
            Text(WorryMap.whyQuestion(q.point), fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink, lineHeight = 25.sp)
            WorryWhyBody(q.point, today, onSafety)
        }
    }
    TextButton(onClick = { Navigation.request.value = Navigation.Practice(TOOL_WORRY_MAP) }) {
        Text("See your worry map", color = Palette.TealDeep)
    }
}

/** Opens the worry map in Practices. */
const val TOOL_WORRY_MAP = "tool:worry"

/** Worry up the side, likelihood and impact along the bottom. On the line, worry fits the risk. */
@Composable
private fun WorryPlot(points: List<WorryMap.Point>) {
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 10.sp, color = Palette.Muted)
    val num = TextStyle(fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
    val description = "Worry map. " + points.mapIndexed { i, p -> "${i + 1}: worry ${p.rating.worry}, risk ${WorryMap.rounded(p.size)}" }.joinToString("; ")
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = description }) {
        val pad = 28.dp.toPx()
        val w = size.width - pad
        // Room above for the axis label and for half a dot at the very top.
        val top = 20.dp.toPx()
        val right = 10.dp.toPx()
        val h = size.height - pad - top
        fun at(x: Double, y: Double) = Offset(pad + (x / 10.0 * (w - right)).toFloat(), (top + h - y / 10.0 * h).toFloat())
        val g = WorryMap.GAP
        // Bands: above the line worries more than the risk, below it less.
        val over = Path().apply {
            moveTo(at(0.0, g).x, at(0.0, g).y); lineTo(at(10 - g, 10.0).x, at(10 - g, 10.0).y); lineTo(at(0.0, 10.0).x, at(0.0, 10.0).y); close()
        }
        val blind = Path().apply {
            moveTo(at(g, 0.0).x, at(g, 0.0).y); lineTo(at(10.0, 10 - g).x, at(10.0, 10 - g).y); lineTo(at(10.0, 0.0).x, at(10.0, 0.0).y); close()
        }
        drawPath(over, Palette.WoundUp)
        drawPath(blind, Palette.Low)
        drawLine(Palette.Line, at(0.0, 0.0), at(10.0, 0.0), 2f)
        drawLine(Palette.Line, at(0.0, 0.0), at(0.0, 10.0), 2f)
        drawLine(Palette.Muted, at(0.0, 0.0), at(10.0, 10.0), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
        drawText(measurer, "Worries you more", Offset(pad + 6f, top + 4f), label)
        drawText(measurer, "Worries you less", at(5.6, 0.6), label)
        drawText(measurer, "Worry ↑", Offset(0f, 0f), label)
        drawText(measurer, "Likelihood × impact →", Offset(pad + w / 3, top + h + 8.dp.toPx()), label)
        // Dots with close ratings are nudged apart so every number can be read.
        val gap = 21.dp.toPx() / minOf(w - right, h) * 10.0
        val spots = WorryMap.spread(points.map { it.size to it.rating.worry.toDouble() }, gap)
        points.forEachIndexed { i, p ->
            val c = at(spots[i].first, spots[i].second)
            drawCircle(worryColor(p.kind), 10.dp.toPx(), c)
            val t = measurer.measure("${i + 1}", num)
            drawText(t, topLeft = Offset(c.x - t.size.width / 2, c.y - t.size.height / 2))
        }
    }
}

@Composable
private fun Bullet(n: Int, color: Color) {
    Box(Modifier.size(22.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text("$n", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorryMapScreen(onBack: () -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    var rating by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf("") }
    var addArea by rememberSaveable { mutableStateOf(RiskArea.SELF) }
    var addSlow by rememberSaveable { mutableStateOf(false) }
    var showOff by rememberSaveable { mutableStateOf(false) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }
    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
    val points = WorryMap.points(state)

    SecondaryButton("Back to practices", onBack)
    ScreenTitle("Worry map", "How much a risk worries you, beside how likely and how bad it is.")
    LhCard {
        Hint("Worry tends to follow how a risk feels: how vivid, how out of your control, whether it happened before. " +
            "Rating it apart from likelihood and impact shows where those come apart.")
        CardTitle(WorryMap.summary(state))
    }
    if (points.isNotEmpty()) {
        LhCard { WorryPlot(points) }
        LhCard {
            CardTitle("Your risks")
            points.forEachIndexed { i, p -> PointRow(state, i + 1, p, rating == p.risk.id, { rating = if (rating == p.risk.id) null else p.risk.id }, today) }
        }
    }
    WorryMap.matchedPair(state)?.let { (hi, lo) ->
        LhCard(dark = true) {
            Hint("Compare a pair", Palette.NightMuted)
            CardTitle("\"${hi.risk.text}\" and \"${lo.risk.text}\" are about the same size for you, but the first worries you more.", Palette.NightText)
            Hint("What differs? Control, how vivid it is, whether it happened before, or what it would say about you.", Palette.NightMuted)
        }
    }
    WorryMap.drivers(state).takeIf { it.isNotEmpty() }?.let { drivers ->
        LhCard {
            CardTitle("What drives the gaps")
            drivers.take(4).forEach { (reason, n) -> Hint("$reason · $n time${if (n == 1) "" else "s"}") }
            state.worry.whys.filter { it.meaning.isNotBlank() }.maxByOrNull { it.day }?.let { w ->
                Hint("Following one down, you wrote: ${w.meaning}", Palette.TealDeep)
            }
        }
    }
    val unrated = WorryMap.unrated(state)
    if (unrated.isNotEmpty()) {
        LhCard {
            CardTitle("Not rated yet")
            Hint("One comes each day in Today's questions. Or rate one now. Include ones you never think about: those are where blind spots hide.")
            unrated.forEach { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.text, fontSize = 14.sp, color = Palette.Ink)
                        Hint(r.area.label)
                    }
                    TextButton(onClick = { rating = if (rating == r.id) null else r.id }) { Text("Rate", color = Palette.TealDeep) }
                    TextButton(onClick = { Repo.update { WorryMap.setOff(it, r.id, true) } }) { Text("Not for me", color = Palette.Muted) }
                }
                if (rating == r.id) WorryRater(r, null, today) { rating = null }
            }
        }
    }
    LhCard {
        CardTitle("Add your own")
        OutlinedTextField(adding, { adding = it.take(80) }, Modifier.fillMaxWidth(), placeholder = { Text("Something that could go wrong") })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RiskArea.entries.forEach { a -> SelectChip(a.label, addArea == a, { addArea = a }) }
        }
        SelectChip("Builds up over years", addSlow, { addSlow = !addSlow }, pill = false)
        PrimaryButton("Add", {
            val text = adding
            val slow = addSlow
            Repo.update { WorryMap.addRisk(it, text, addArea, UUID.randomUUID().toString(), slow) }
            safety = Safety.check(text)
            adding = ""
            addSlow = false
        }, enabled = adding.isNotBlank())
    }
    if (state.worry.off.isNotEmpty()) {
        TextButton(onClick = { showOff = !showOff }) { Text("Hidden as not for me (${state.worry.off.size})", color = Palette.Muted) }
        if (showOff) state.worry.off.mapNotNull { WorryMap.riskById(state, it) }.forEach { r ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(r.text, fontSize = 14.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                TextButton(onClick = { Repo.update { WorryMap.setOff(it, r.id, false) } }) { Text("Bring back", color = Palette.TealDeep) }
                if (state.worry.custom.any { it.id == r.id }) {
                    TextButton(onClick = { Repo.update { WorryMap.removeOwn(it, r.id) } }) { Text("Delete", color = Palette.Tense) }
                }
            }
        }
    }
    Hint("Also worth trying: write down what you predict will happen with a worry, and check later what did. " +
        "Or ask someone close what you worry about too much, and what too little.")
}

@Composable
private fun PointRow(state: JournalState, n: Int, p: WorryMap.Point, open: Boolean, onToggle: () -> Unit, today: Long) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Bullet(n, worryColor(p.kind))
        Column(Modifier.weight(1f)) {
            Text(p.risk.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            val verdict = when (p.kind) {
                WorryMap.Kind.OVER -> "Worries you more than its risk"
                WorryMap.Kind.BLIND -> "May deserve more thought"
                WorryMap.Kind.MATCHED -> "Worry fits the risk"
            }
            Hint("Worry ${p.rating.worry} · risk ${WorryMap.rounded(p.size)} · $verdict", worryColor(p.kind))
            WorryMap.drift(p, ::monthOf)?.let { Hint(it) }
            WorryMap.reasonsNow(state, p).takeIf { it.isNotEmpty() }
                ?.let { Hint("Why: " + it.joinToString("; ", transform = Wording::midSentence)) }
        }
        TextButton(onClick = onToggle) { Text(if (open) "Close" else "Re-rate", color = Palette.TealDeep) }
    }
    if (open) WorryRater(p.risk, p.rating, today, onToggle)
}
