package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.Feelings
import app.lifehelper.core.JournalState
import app.lifehelper.core.PersonRole
import app.lifehelper.core.Quadrant
import app.lifehelper.core.Wording
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalTime
import java.util.UUID
import kotlin.math.roundToInt

fun quadrantColor(q: Quadrant): Color = when (q) {
    Quadrant.WOUND_UP -> Palette.WoundUp
    Quadrant.LIT_UP -> Palette.LitUp
    Quadrant.LOW -> Palette.Low
    Quadrant.SETTLED -> Palette.Settled
}

fun quadrantInk(q: Quadrant): Color = when (q) {
    Quadrant.WOUND_UP -> Palette.WoundUpInk
    Quadrant.LIT_UP -> Palette.LitUpInk
    Quadrant.LOW -> Palette.LowInk
    Quadrant.SETTLED -> Palette.SettledInk
}

/** The same four areas as solid dots. */
fun quadrantDot(q: Quadrant): Color = when (q) {
    Quadrant.WOUND_UP -> Palette.WoundUpDot
    Quadrant.LIT_UP -> Palette.LitUpDot
    Quadrant.LOW -> Palette.LowDot
    Quadrant.SETTLED -> Palette.SettledDot
}

/** "5:45 pm" from minutes after midnight. */
fun timeLabel(minute: Int): String {
    val h = minute / 60
    val m = minute % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m, if (h < 12) "am" else "pm")
}

fun nowMinute(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

/**
 * The energy x pleasantness grid. A tap anywhere reports a spot from -100 to 100 on both axes.
 * [path] is drawn as numbered dots joined in time order. With [fill] the grid takes the whole
 * height it's given, edge to edge, and [earlier] check-ins show as small dots behind today's.
 */
@Composable
fun FeelingGrid(
    path: List<FeelingCheck>,
    onTap: ((energy: Int, pleasant: Int) -> Unit)?,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
    compact: Boolean = false,
    fill: Boolean = false,
    earlier: List<FeelingCheck> = emptyList(),
) {
    val plain = compact || fill
    val tap by rememberUpdatedState(onTap)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!plain) Text("More energy", fontSize = 11.sp, color = Palette.Muted, modifier = Modifier.align(Alignment.CenterHorizontally))
        BoxWithConstraints(
            (if (fill) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().aspectRatio(if (compact) 1.6f else 1.15f)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, Palette.Line, RoundedCornerShape(16.dp)))
                .semantics { contentDescription = "Feeling grid. Tap where you are: up for more energy, right for more pleasant." }
                .pointerInput(Unit) {
                    detectTapGestures { o ->
                        val t = tap ?: return@detectTapGestures
                        val p = (o.x / size.width * 200 - 100).roundToInt().coerceIn(-100, 100)
                        val e = ((1 - o.y / size.height) * 200 - 100).roundToInt().coerceIn(-100, 100)
                        t(e, p)
                    }
                },
        ) {
            val w = maxWidth
            val h = maxHeight
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f)) {
                    QuadrantCell(Quadrant.WOUND_UP, Modifier.weight(1f), compact, Alignment.TopStart, fill)
                    QuadrantCell(Quadrant.LIT_UP, Modifier.weight(1f), compact, Alignment.TopEnd, fill)
                }
                Row(Modifier.weight(1f)) {
                    QuadrantCell(Quadrant.LOW, Modifier.weight(1f), compact, Alignment.BottomStart, fill)
                    QuadrantCell(Quadrant.SETTLED, Modifier.weight(1f), compact, Alignment.BottomEnd, fill)
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                if (fill) {
                    val gap = 3.dp.toPx()
                    drawLine(Palette.Card, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), gap)
                    drawLine(Palette.Card, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), gap)
                } else {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                    drawLine(Palette.Line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2f, pathEffect = dash)
                    drawLine(Palette.Line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2f, pathEffect = dash)
                }
                earlier.forEach { c ->
                    val o = Offset((c.pleasant + 100) / 200f * size.width, (1 - (c.energy + 100) / 200f) * size.height)
                    drawCircle(Palette.Card, 9.dp.toPx(), o)
                    drawCircle(quadrantDot(c.quadrant), 7.dp.toPx(), o)
                }
                val pts = path.map { Offset((it.pleasant + 100) / 200f * size.width, (1 - (it.energy + 100) / 200f) * size.height) }
                pts.zipWithNext().forEach { (a, b) -> drawLine(Palette.TealDeep.copy(alpha = 0.55f), a, b, 5f) }
            }
            path.forEachIndexed { i, c ->
                val x = w * ((c.pleasant + 100) / 200f)
                val y = h * (1 - (c.energy + 100) / 200f)
                val selected = c.id == selectedId
                val d = if (selected) 30.dp else 24.dp
                Box(
                    Modifier.offset(x - d / 2, y - d / 2).size(d)
                        .background(if (selected) Palette.Teal else Palette.TealDeep, CircleShape)
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold) }
            }
        }
        if (!plain) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Unpleasant", fontSize = 11.sp, color = Palette.Muted)
                Text("Less energy", fontSize = 11.sp, color = Palette.Muted)
                Text("Pleasant", fontSize = 11.sp, color = Palette.Muted)
            }
        }
    }
}

@Composable
private fun QuadrantCell(q: Quadrant, modifier: Modifier, compact: Boolean, align: Alignment, large: Boolean) {
    Box(modifier.fillMaxSize().background(quadrantColor(q)).padding(if (large) 18.dp else 10.dp), contentAlignment = align) {
        Column(horizontalAlignment = if (align == Alignment.TopEnd || align == Alignment.BottomEnd) Alignment.End else Alignment.Start) {
            Text(q.label, color = quadrantInk(q), fontWeight = FontWeight.ExtraBold, fontSize = if (compact) 12.sp else if (large) 17.sp else 14.sp)
            if (!compact) Text(q.hint, color = quadrantInk(q), fontSize = if (large) 12.5.sp else 11.sp, textAlign = if (align == Alignment.TopEnd || align == Alignment.BottomEnd) TextAlign.End else TextAlign.Start)
        }
    }
}

private val roleTags = listOf(PersonRole.PARTNER to "Partner", PersonRole.FAMILY to "Family", PersonRole.FRIEND to "Friend", PersonRole.WORK to "Work")

/** People offered as tags: saved names, plus a plain role unless exactly one saved person has it. */
fun peopleTags(state: JournalState): List<String> =
    state.profile.people.map { it.name } +
        roleTags.filter { (role, _) -> state.profile.people.count { it.role == role } != 1 }.map { it.second }

/** Which of today's check-ins is open and how far through its steps. Held by the screen, so changing layout keeps it. */
class OpenCheckIn(val id: MutableState<String?>, val step: MutableIntState) {
    fun open(check: String) { id.value = check; step.intValue = 1 }
    fun close() { id.value = null }

    /** Saves a check-in at a spot on the grid, now, and opens its steps. */
    fun tapped(energy: Int, pleasant: Int, today: Long) {
        val check = FeelingCheck(
            id = UUID.randomUUID().toString(),
            day = today,
            minute = nowMinute(),
            createdAt = System.currentTimeMillis(),
            energy = energy,
            pleasant = pleasant,
        )
        Repo.update { Feelings.add(it, check) }
        open(check.id)
    }
}

@Composable
fun rememberOpenCheckIn(): OpenCheckIn {
    val id = rememberSaveable { mutableStateOf<String?>(null) }
    val step = rememberSaveable { mutableIntStateOf(1) }
    return remember(id, step) { OpenCheckIn(id, step) }
}

/** The optional steps after a tap on the grid: a word and how strong, what's going on, then what it's telling you. */
@Composable
private fun CheckInSteps(state: JournalState, editing: FeelingCheck, open: OpenCheckIn, onPanic: () -> Unit, onUnpack: (String) -> Unit) {
    fun change(f: (FeelingCheck) -> FeelingCheck) = Repo.update { Feelings.update(it, editing.id, f) }
    when (open.step.intValue) {
        1 -> WordStep(editing, ::change, onNext = { open.step.intValue = 2 }, onDone = open::close)
        2 -> ContextStep(state, editing, ::change, onPanic, onSave = {
            if (Feelings.find(editing.word) != null) open.step.intValue = 3 else open.close()
        })
        else -> FeelingCardView(editing, ::change, onUnpack = { onUnpack(editing.id) }, onDone = open::close)
    }
    TextButton(onClick = {
        Repo.update { Feelings.delete(it, editing.id) }
        open.close()
    }) { Text("Delete this check-in", color = Palette.Muted) }
}

/**
 * Today's feeling check-in: tap the grid to save a time-stamped check-in at once.
 * A word, strength, context and body are optional steps after that.
 */
@Composable
fun FeelingCheckInCard(state: JournalState, today: Long, open: OpenCheckIn, onPanic: () -> Unit, onUnpack: (String) -> Unit) {
    val path = Feelings.dayPath(state, today)
    val editing = path.firstOrNull { it.id == open.id.value }
    LhCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CardTitle("How are you feeling?")
                Hint(if (path.isEmpty()) "Tap the grid where you are. That's a whole check-in." else "Tap again any time to add to today's path.")
            }
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onPanic) { Text("Panic help", color = Palette.Tense, fontWeight = FontWeight.Bold) }
                TextButton(onClick = { Navigation.request.value = Navigation.Practice(app.lifehelper.ui.screens.TOOL_EAT) }) {
                    Text("Urge to eat", color = Palette.Tense, fontWeight = FontWeight.Bold)
                }
            }
        }
        FeelingGrid(path, onTap = { e, p -> open.tapped(e, p, today) }, selectedId = open.id.value)
        if (editing != null) CheckInSteps(state, editing, open, onPanic, onUnpack)

        if (path.isNotEmpty()) {
            Hint("Today, ${path.size} check-in${if (path.size == 1) "" else "s"}")
            path.forEachIndexed { i, c ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { open.open(c.id) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PathNumber(i + 1)
                    Text(timeLabel(c.minute), fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.width(64.dp))
                    Text(c.label(), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = quadrantInk(c.quadrant))
                    c.tags.firstOrNull()?.let { Text(Feelings.tagText(it), fontSize = 13.sp, color = Palette.Muted) }
                }
            }
        }
    }
}

@Composable
private fun PathNumber(n: Int) {
    Box(Modifier.size(22.dp).background(Palette.TealDeep, CircleShape), contentAlignment = Alignment.Center) {
        Text("$n", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * The same check-in as a whole panel on the PC's desk: the grid fills it, with the last seven
 * days as dots. After a tap the grid makes room below for the optional steps.
 */
@Composable
fun FeelingPanel(state: JournalState, today: Long, open: OpenCheckIn, onPanic: () -> Unit, onUnpack: (String) -> Unit, modifier: Modifier = Modifier) {
    val path = Feelings.dayPath(state, today)
    val editing = path.firstOrNull { it.id == open.id.value }
    val earlier = remember(state.feelings, today) { state.feelings.filter { it.day in (today - 6) until today } }
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(Palette.Card)) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp)) {
            CardTitle("How are you, right now?")
            Hint(if (earlier.isEmpty()) "Tap a spot. That's a whole check-in." else "Tap a spot. The small dots are your last seven days.")
        }
        FeelingGrid(
            path, onTap = { e, p -> open.tapped(e, p, today) }, selectedId = open.id.value, fill = true, earlier = earlier,
            modifier = Modifier.weight(if (editing != null) 0.8f else 1f),
        )
        if (editing != null) {
            ScrollPane(Modifier.weight(1f).fillMaxWidth(), padding = PaddingValues(horizontal = 22.dp, vertical = 16.dp), spacing = 12.dp) {
                CheckInSteps(state, editing, open, onPanic, onUnpack)
            }
        } else if (path.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                path.forEachIndexed { i, c ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Palette.Ground).tappable { open.open(c.id) }.padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PathNumber(i + 1)
                        Text(c.label(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = quadrantInk(c.quadrant))
                        Text(timeLabel(c.minute), fontSize = 12.sp, color = Palette.Muted)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordStep(check: FeelingCheck, change: ((FeelingCheck) -> FeelingCheck) -> Unit, onNext: () -> Unit, onDone: () -> Unit) {
    var more by rememberSaveable(check.id) { mutableStateOf(false) }
    var secondOpen by rememberSaveable(check.id) { mutableStateOf(check.second != null) }
    Hint("Saved at ${timeLabel(check.minute)}. Everything below is optional.", Palette.TealDeep)
    Text("Closer to…", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    val near = Feelings.near(check.energy, check.pleasant, 6)
    val words = if (more) (near + Feelings.inQuadrant(check.quadrant)).distinct() else near
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        words.forEach { f ->
            SelectChip(f.word, check.word == f.word, {
                // What was underneath belonged to the old word.
                change { it.copy(word = if (it.word == f.word) null else f.word, underneath = null) }
            })
        }
        if (!more) SelectChip("More words", false, { more = true })
    }
    Feelings.find(check.word)?.let { f ->
        Text(
            "${f.word}: ${f.blurb.replaceFirstChar { it.lowercase() }}" +
                if (f.cousins.isNotEmpty()) " Close cousins: ${f.cousins.joinToString(", ")}." else "",
            fontSize = 13.sp, color = Palette.Ink, lineHeight = 19.sp,
        )
    }
    Text("How strong? ${check.intensity?.let { "$it of 10" } ?: "(optional)"}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    var strength by rememberSaveable(check.id) { mutableStateOf((check.intensity ?: 5).toFloat()) }
    Slider(
        value = strength,
        onValueChange = { strength = it },
        onValueChangeFinished = { change { it.copy(intensity = strength.roundToInt().coerceIn(1, 10)) } },
        valueRange = 1f..10f,
        steps = 8,
        colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal),
    )
    if (!secondOpen) {
        TextButton(onClick = { secondOpen = true }) { Text("+ Add a second feeling (mixed is normal)", color = Palette.TealDeep) }
    } else {
        Text("Also feeling…", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Feelings.words.filter { it.word != check.word }.forEach { f ->
                SelectChip(f.word, check.second == f.word, { change { it.copy(second = if (it.second == f.word) null else f.word) } })
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("Next", onNext, Modifier.weight(1f))
        SecondaryButton("Done", onDone, Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContextStep(
    state: JournalState,
    check: FeelingCheck,
    change: ((FeelingCheck) -> FeelingCheck) -> Unit,
    onPanic: () -> Unit,
    onSave: () -> Unit,
) {
    var panicDismissed by rememberSaveable(check.id) { mutableStateOf(false) }
    Text("What's been going on?", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
    Hint("Day and habits. These feed the patterns on the Week tab.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Feelings.contextTags.forEach { t -> TagChip(t, t in check.tags) { change { it.copy(tags = toggle(it.tags, t)) } } }
    }
    Hint("People")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        peopleTags(state).forEach { t -> TagChip(t, t in check.tags) { change { it.copy(tags = toggle(it.tags, t)) } } }
    }
    Text("Where do you feel it?", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Feelings.bodySensations.forEach { b -> TagChip(b, b in check.body) { change { it.copy(body = toggle(it.body, b)) } } }
    }
    if (!panicDismissed && Feelings.looksLikePanic(check.body, check.word)) {
        LhCard(dark = true) {
            CardTitle("Feels like panic?", Palette.NightText)
            Hint(
                "${check.body.filter { it in Feelings.panicSigns }.joinToString(", ").ifEmpty { "These signs" }} together often mean a panic wave. Want help riding it out?",
                Palette.NightMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Help me now", onPanic, Modifier.weight(1f))
                SecondaryButton("Not now", { panicDismissed = true }, Modifier.weight(1f), onDark = true)
            }
        }
    }
    PrimaryButton("Save check-in", onSave)
}

@Composable
private fun TagChip(label: String, on: Boolean, onClick: () -> Unit) = SelectChip(label, on, onClick, pill = true)

private fun toggle(list: List<String>, x: String) = if (x in list) list - x else list + x

/** "What is it telling me?": the need, urge and what helps, plus the softer feeling underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeelingCardView(check: FeelingCheck, change: ((FeelingCheck) -> FeelingCheck) -> Unit, onUnpack: () -> Unit, onDone: () -> Unit) {
    val f = Feelings.find(check.word) ?: return
    Text("WHAT IS IT TELLING ME?", color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Text(f.word, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = quadrantInk(f.quadrant))
    listOfNotNull(check.intensity?.let { "$it of 10" }, check.body.takeIf { it.isNotEmpty() }?.joinToString(", ", transform = Wording::midSentence))
        .takeIf { it.isNotEmpty() }?.let { Hint(it.joinToString(" · ")) }
    Text(f.blurb, fontSize = 14.sp, color = Palette.Ink, lineHeight = 20.sp)
    InfoRow("The need behind it", f.need)
    InfoRow("The urge it brings", f.urge)
    InfoRow("What tends to help", f.helps)
    if (f.underneath.isNotEmpty()) {
        Text("What's underneath?", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        Hint("${f.word} often sits on top of a softer feeling. Does one of these fit?")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (f.underneath + Feelings.NOTHING_UNDERNEATH).forEach { u ->
                SelectChip(u, check.underneath == u, { change { it.copy(underneath = if (it.underneath == u) null else u) } })
            }
        }
        check.underneath?.takeIf { it != Feelings.NOTHING_UNDERNEATH }?.let { u ->
            Hint(
                "Sharing the softer feeling (\"I felt ${u.lowercase()}\") usually invites closeness, where ${f.word.lowercase()} on its own can invite defence.",
                Palette.TealDeep,
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (f.pleasant < 0) SecondaryButton("Unpack it", onUnpack, Modifier.weight(1f))
        PrimaryButton("Done", onDone, Modifier.weight(1f))
    }
}

@Composable
fun InfoRow(title: String, body: String) {
    Column(Modifier.fillMaxWidth().background(Palette.Ground, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Muted)
        Text(body, fontSize = 14.sp, color = Palette.Ink)
    }
}
