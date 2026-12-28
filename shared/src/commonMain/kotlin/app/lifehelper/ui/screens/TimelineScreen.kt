package app.lifehelper.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Desk
import app.lifehelper.core.Feelings
import app.lifehelper.core.Quadrant
import app.lifehelper.core.Health
import app.lifehelper.core.TimeSpent
import app.lifehelper.ui.groupColor
import app.lifehelper.core.Timeline
import app.lifehelper.core.Tone
import app.lifehelper.core.Variety
import app.lifehelper.data.Repo
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.PaneScrollbar
import app.lifehelper.ui.drawMood
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The names down the left of the lanes. */
private val LaneLabels = 152.dp
private val WindowMargin = 26.dp
private val Rounded = RoundedCornerShape(22.dp)

private val longDay = DateTimeFormatter.ofPattern("EEEE d MMMM")
private val hoverDay = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * The timeline on a big PC window: mood, stress, what was going on, who came up, what was tried
 * and what was written, in lanes under the same dates. Clicking a day opens it on the right, and
 * clicking something that stands out marks the days behind it.
 */
@Composable
internal fun TimelineScreen(padding: PaddingValues) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    var span by rememberSaveable { mutableStateOf(Timeline.startWith(Repo.state.value, today)) }
    val lanes = remember(state, span, today) { Timeline.lanes(state, Repo.byId, span, today) }
    val asked by Navigation.timelineDay.collectAsState()
    // A day from outside the range, such as one picked before switching to Week, gives way to the latest.
    val day = asked?.takeIf { it in lanes.range } ?: lanes.busy.lastOrNull() ?: today
    val pick = { d: Long -> Navigation.timelineDay.value = d }
    val notices = remember(state, lanes, today) { Timeline.notices(state, Repo.byId, lanes, span, today) }
    var marked by remember(notices) { mutableStateOf<Timeline.Notice?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val aside = (maxWidth * 0.235f).coerceIn(300.dp, 420.dp)
        val high = maxHeight
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val scroll = rememberScrollState()
                Column(
                    // Fills the window, and scrolls once the window is too short for every lane.
                    Modifier.fillMaxWidth().verticalScroll(scroll).height(maxOf(high, 720.dp)).padding(horizontal = WindowMargin, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text(
                            remember(lanes, span) { Timeline.headline(lanes, span, today) }, color = Palette.Ink, lineHeight = 1.2.em,
                            autoSize = TextAutoSize.StepBased(17.sp, 25.sp, 1.sp), fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        SpanPicker(span) { span = it }
                    }
                    LanesCard(lanes, day, marked?.days.orEmpty(), pick, Modifier.weight(1f))
                    if (notices.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            notices.forEach { n -> NoticeCard(n, marked == n, Modifier.weight(1f).fillMaxHeight()) { marked = if (marked == n) null else n } }
                        }
                    }
                }
                PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
            DayPanel(lanes, day, today, pick, narrow = aside < 330.dp, Modifier.width(aside).fillMaxHeight())
        }
    }
}

@Composable
private fun SpanPicker(span: Timeline.Span, onPick: (Timeline.Span) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Palette.Card).padding(4.dp)) {
        Timeline.Span.entries.forEach { s ->
            Text(
                s.label, color = if (s == span) Color.White else Palette.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.clip(CircleShape).background(if (s == span) Palette.Teal else Color.Transparent)
                    .semantics { selected = s == span }.tappable { onPick(s) }.padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

// ---- The lanes ----

@Composable
private fun LanesCard(lanes: Timeline.Lanes, day: Long, marked: Set<Long>, onPick: (Long) -> Unit, modifier: Modifier) {
    val range = lanes.range
    var over by remember(range) { mutableStateOf<Long?>(null) }
    val focus = remember { FocusRequester() }
    val step = { by: Int -> neighbour(lanes, day, by)?.let(onPick) }
    BoxWithConstraints(modifier.fillMaxWidth().clip(Rounded).background(Palette.Card).padding(start = 24.dp, end = 24.dp, bottom = 10.dp)) {
        val short = maxHeight < 560.dp
        val chipRows = if (maxHeight >= 640.dp) 2 else 1
        val people = lanes.who.take(if (short) 2 else if (maxHeight >= 760.dp) 4 else 3)
        val personHeight = if (short) 24.dp else 28.dp
        // The picked day and any marked days run down behind every lane.
        Canvas(Modifier.fillMaxSize().padding(start = LaneLabels)) {
            daysInARow(marked).forEach { band(range, it, Palette.LitUp) }
            band(range, day..day, Palette.TealSoft)
            over?.let { d ->
                val x = range.place(d) * size.width
                drawLine(Palette.NightMuted, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
        }
        Column(Modifier.fillMaxSize()) {
            Dates(range, over, Modifier.fillMaxWidth().height(40.dp))
            Lane("Mood", "Higher is better", Modifier.weight(1f)) {
                if (lanes.mood.size < 3) Hint("Check in on a few different days and your mood draws itself here.", modifier = Modifier.align(Alignment.Center))
                else {
                    val marks = remember(lanes) { if (range.days <= 9) lanes.mood else Desk.standouts(lanes.mood, range.last) }
                    Canvas(Modifier.fillMaxSize().padding(top = 14.dp)) {
                        drawMood(lanes.mood, marks, lanes.mood.firstOrNull { it.day == (over ?: day) }, range.first, range.days, cursor = false)
                    }
                }
            }
            Lane("Stress", "Dark is 4 or more", Modifier.height(if (short) 64.dp else 92.dp)) {
                Canvas(Modifier.fillMaxSize().padding(top = 12.dp)) { drawStress(range, lanes.stress) }
            }
            Lane("Going on", if (chipRows == 1) null else "Longest runs first", Modifier.height(16.dp + ChipRow * chipRows)) {
                Chips(range, chipRows, lanes.goingOn.take(24).map { r -> areaTint(r.area).let { (back, ink) -> Chip(r.label, r.from, r.to, back, ink) } })
            }
            // Only for someone whose location app sends their days, so Mood keeps its room otherwise.
            if (lanes.time.isNotEmpty()) Lane("Your time", if (short) null else "From LifeData", Modifier.height(if (short) 40.dp else 50.dp)) {
                Canvas(Modifier.fillMaxSize().padding(vertical = 6.dp)) { drawTime(range, lanes.time) }
            }
            // Only for someone whose ring readings come from HealthDashboard.
            if (lanes.body.isNotEmpty()) Lane("Body stress", if (short) null else "From your ring", Modifier.height(if (short) 40.dp else 56.dp)) {
                Canvas(Modifier.fillMaxSize().padding(top = 8.dp)) { drawBody(range, lanes.body, lanes.bodyHigh) }
            }
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.width(LaneLabels)) {
                    HorizontalDivider(color = Palette.Line)
                    if (people.isEmpty()) LaneName("Who", null, Modifier.height(16.dp + personHeight))
                    else Column(Modifier.padding(vertical = 8.dp)) {
                        people.forEach { p ->
                            Box(Modifier.height(personHeight), contentAlignment = Alignment.CenterStart) {
                                Text(p.label, color = Palette.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 10.dp))
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    HorizontalDivider(color = Palette.Line)
                    if (people.isEmpty()) Box(Modifier.height(16.dp + personHeight), contentAlignment = Alignment.CenterStart) { Hint("People show here once you tag them or they turn up in your notes.") }
                    else Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(personHeight * people.size)) {
                        people.forEachIndexed { row, p ->
                            val y = (row + 0.5f) * size.height / people.size
                            p.meetings.forEach { m -> toneMark(Offset(range.place(m.day) * size.width, y), (4.5f + 1.5f * minOf(m.times, 4)).dp.toPx(), m.tone) }
                        }
                    }
                }
            }
            Lane("What you tried", null, Modifier.height(16.dp + ChipRow)) {
                val tried = lanes.tried.sortedWith(compareByDescending<Timeline.Tried> { it.helped ?: 0 }.thenByDescending { it.day })
                if (tried.isEmpty()) Hint("Nothing from Tools in these days.", modifier = Modifier.align(Alignment.CenterStart))
                else Chips(range, 1, tried.map { Chip(it.title, it.day, it.day, TriedBack, TriedInk) })
            }
            Lane("Written", null, Modifier.height(if (short) 40.dp else 50.dp)) {
                Canvas(Modifier.fillMaxSize()) { drawWritten(range, lanes.written) }
            }
            HorizontalDivider(color = Palette.Line)
            Legend(lanes, Modifier.padding(top = 10.dp))
        }
        // On top of the lanes, so the whole height of a day can be clicked.
        Box(
            Modifier.fillMaxSize().padding(start = LaneLabels).focusRequester(focus)
                .onKeyEvent { e ->
                    val by = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                    if (by == 0 || e.type != KeyEventType.KeyDown) false else { step(by); true }
                }
                .focusable().pointerHoverIcon(PointerIcon.Hand)
                .semantics { contentDescription = "Your days from ${LocalDate.ofEpochDay(range.first).format(longDay)}. The left and right arrow keys move between them." }
                .pointerInput(range) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            val at = range.dayAt(e.changes.first().position.x / size.width)
                            over = if (e.type == PointerEventType.Exit) null else at
                            if (e.type == PointerEventType.Release) {
                                onPick(at)
                                focus.requestFocus()
                            }
                        }
                    }
                },
        )
    }
}

/** The next day either way with something in it. */
private fun neighbour(lanes: Timeline.Lanes, day: Long, by: Int): Long? =
    if (by < 0) lanes.busy.lastOrNull { it < day } else lanes.busy.firstOrNull { it > day }

@Composable
private fun Dates(range: Timeline.Range, over: Long?, modifier: Modifier) {
    BoxWithConstraints(modifier.padding(start = LaneLabels)) {
        val wide = maxWidth
        val label = 92.dp
        // The day under the mouse, over the top of whichever dates it covers.
        val at = over?.let { (wide * range.place(it) - label / 2).coerceIn(0.dp, wide - label) }
        Timeline.ticks(range).forEach { (d, text) ->
            val x = wide * ((d - range.first).toFloat() / range.days)
            if (x + 44.dp <= wide && (at == null || x + 44.dp < at || x > at + label)) {
                Text(text, color = Palette.Muted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.offset(x = x).align(Alignment.CenterStart))
            }
        }
        if (over != null && at != null) {
            Box(Modifier.offset(x = at).width(label).align(Alignment.CenterStart).clip(CircleShape).background(Palette.Night).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                Text(LocalDate.ofEpochDay(over).format(hoverDay), color = Palette.NightText, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun LaneName(name: String, hint: String?, modifier: Modifier = Modifier) {
    Column(modifier.width(LaneLabels).padding(end = 10.dp), verticalArrangement = Arrangement.Center) {
        Text(name, color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        if (hint != null) Text(hint, color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
    }
}

@Composable
private fun Lane(name: String, hint: String?, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(color = Palette.Line)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            LaneName(name, hint, Modifier.fillMaxHeight())
            Box(Modifier.weight(1f).fillMaxHeight(), content = content)
        }
    }
}

/** Days next to each other as one run, so they mark one unbroken band. */
private fun daysInARow(days: Set<Long>): List<LongRange> =
    days.sorted().fold(listOf()) { runs, d -> if (runs.lastOrNull()?.last == d - 1) runs.dropLast(1) + listOf(runs.last().first..d) else runs + listOf(d..d) }

private fun DrawScope.band(range: Timeline.Range, days: LongRange, color: Color) {
    if (days.last < range.first || days.first > range.last) return
    val each = size.width / range.days
    val wide = maxOf(each * (days.last - days.first + 1), 12.dp.toPx())
    val middle = (range.place(days.first) + range.place(days.last)) / 2 * size.width
    drawRect(color, Offset((middle - wide / 2).coerceIn(0f, size.width - wide), 0f), Size(wide, size.height))
}

/** A bar a day, or a bar a week once days would be too thin to see. */
private fun DrawScope.drawStress(range: Timeline.Range, stress: Map<Long, Double>) {
    val each = if (size.width / range.days >= 4.dp.toPx()) 1 else 7
    val slot = size.width / range.days * each
    val gap = minOf(3.dp.toPx(), slot * 0.25f)
    val wide = minOf(slot - gap, 44.dp.toPx())
    stress.entries.groupBy { (it.key - range.first) / each }.forEach { (i, days) ->
        val s = days.map { it.value }.average()
        val high = (s / 5).toFloat() * size.height
        val x = slot * i + (slot - wide) / 2
        val round = minOf(4.dp.toPx(), wide / 2)
        val bar = Path().apply {
            addRoundRect(
                RoundRect(
                    x, size.height - high, x + wide, size.height,
                    topLeftCornerRadius = CornerRadius(round), topRightCornerRadius = CornerRadius(round),
                ),
            )
        }
        drawPath(bar, if (s >= 4) Palette.Tense else StressLight)
    }
}

private fun DrawScope.drawWritten(range: Timeline.Range, written: List<Timeline.Written>) {
    val wide = 6.dp.toPx()
    written.forEach { w ->
        val x = range.place(w.day) * size.width
        fun bar(at: Float, high: Float, color: Color) =
            drawRoundRect(color, Offset(at - wide / 2, (size.height - high) / 2), Size(wide, high), CornerRadius(wide / 2))
        val both = w.notes > 0 && w.here > 0
        val apart = if (both) 4.dp.toPx() else 0f
        if (w.notes > 0) bar(x - apart, minOf(18.dp.toPx() + 6.dp.toPx() * w.notes, size.height * 0.8f), Palette.Night)
        if (w.here > 0) bar(x + apart, (10 + minOf(w.here, 400) / 25).dp.toPx(), HereBar)
    }
}

/** A stacked bar a day, the biggest groups from the bottom up, and a bar a week once days would be too thin to see. */
private fun DrawScope.drawTime(range: Timeline.Range, time: List<TimeSpent.Split>) {
    val each = if (size.width / range.days >= 4.dp.toPx()) 1 else 7
    val slot = size.width / range.days * each
    val gap = minOf(3.dp.toPx(), slot * 0.25f)
    val wide = minOf(slot - gap, 44.dp.toPx())
    time.groupBy { (it.day - range.first) / each }.forEach { (i, days) ->
        val sum = linkedMapOf<String, Int>()
        days.forEach { d -> d.parts.forEach { (g, m) -> sum[g] = (sum[g] ?: 0) + m } }
        val total = sum.values.sum().toFloat().takeIf { it > 0 } ?: return@forEach
        val x = slot * i + (slot - wide) / 2
        var bottom = size.height
        sum.forEach { (g, m) ->
            val high = m / total * size.height
            drawRect(groupColor(g), Offset(x, bottom - high), Size(wide, high))
            bottom -= high
        }
    }
}

/**
 * High-stress minutes a day from the ring, or a week's average once days would be too thin to see.
 * Kept to blue-greys so it is never read as how stressed the person said they felt.
 */
private fun DrawScope.drawBody(range: Timeline.Range, body: Map<Long, Int>, high: Int) {
    val each = if (size.width / range.days >= 4.dp.toPx()) 1 else 7
    val slot = size.width / range.days * each
    val gap = minOf(3.dp.toPx(), slot * 0.25f)
    val wide = minOf(slot - gap, 44.dp.toPx())
    // Twice a high day fills the lane, so a high day sits about halfway.
    val top = (high * 2).coerceAtLeast(1).toFloat()
    body.entries.groupBy { (it.key - range.first) / each }.forEach { (i, days) ->
        val m = days.map { it.value }.average()
        val tall = maxOf((m / top).toFloat().coerceAtMost(1f) * size.height, 2.dp.toPx())
        val x = slot * i + (slot - wide) / 2
        val round = minOf(3.dp.toPx(), wide / 2)
        drawRoundRect(if (m >= high) BodyHigh else BodyLight, Offset(x, size.height - tall), Size(wide, tall), CornerRadius(round))
    }
}

internal val BodyHigh = Color(0xFF4E5D78)
internal val BodyLight = Color(0xFFB7C1D1)
private val StressLight = Color(0xFFE3AE9C)
private val HereBar = Color(0xFF8FA6AE)
private val TriedBack = Color(0xFFE9E5F6)
private val TriedInk = Color(0xFF4B3B8F)
private val ChipRow = 32.dp
private val ChipShape = RoundedCornerShape(9.dp)

/** A shape as well as a colour for each tone, so neither has to do it alone. */
internal fun DrawScope.toneMark(at: Offset, r: Float, tone: Tone?) {
    val ring = 1.5.dp.toPx()
    when (tone) {
        Tone.WARM -> { drawCircle(Palette.Card, r + ring, at); drawCircle(Palette.SettledDot, r, at) }
        Tone.TENSE -> {
            fun diamond(s: Float) = Path().apply { moveTo(at.x, at.y - s); lineTo(at.x + s, at.y); lineTo(at.x, at.y + s); lineTo(at.x - s, at.y); close() }
            drawPath(diamond(r * 1.2f + ring * 1.4f), Palette.Card)
            drawPath(diamond(r * 1.2f), Palette.WoundUpDot)
        }
        Tone.MIXED -> {
            val s = r * 0.9f
            drawRoundRect(Palette.Card, Offset(at.x - s - ring, at.y - s - ring), Size((s + ring) * 2, (s + ring) * 2), CornerRadius(3.dp.toPx()))
            drawRoundRect(Palette.LitUpDot, Offset(at.x - s, at.y - s), Size(s * 2, s * 2), CornerRadius(2.dp.toPx()))
        }
        null -> { drawCircle(Palette.Card, r + ring, at); drawCircle(Palette.LowDot, r - ring / 2, at, style = Stroke(2.dp.toPx())) }
    }
}

/** What the shapes mean, for the ones on show. */
@Composable
private fun Legend(lanes: Timeline.Lanes, modifier: Modifier) {
    val tones = lanes.who.flatMap { p -> p.meetings.map { it.tone } }.toSet()
    val groups = if (lanes.time.isEmpty()) emptyList()
    else lanes.timeGroups + listOfNotNull(TimeSpent.OTHER.takeIf { lanes.time.any { d -> d.parts.any { it.first == TimeSpent.OTHER } } })
    @Composable fun timeItems() = groups.forEach { g ->
        LegendItem(g) { drawRoundRect(groupColor(g), Offset(center.x - 5.dp.toPx(), center.y - 5.dp.toPx()), Size(10.dp.toPx(), 10.dp.toPx()), CornerRadius(2.dp.toPx())) }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // In a narrower window the groups take a line of their own, so nothing is cut off.
        val ownLine = groups.isNotEmpty() && maxWidth < 1000.dp
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().height(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(Tone.WARM to "Warm", Tone.TENSE to "Tense", Tone.MIXED to "A bit of both", null to "Can't tell").filter { it.first in tones }.forEach { (t, label) ->
                    LegendItem(label) { toneMark(center, 5.dp.toPx(), t) }
                }
                Spacer(Modifier.weight(1f))
                if (!ownLine) timeItems()
                fun DrawScope.bar(color: Color) = drawRoundRect(color, Offset(center.x - 3.dp.toPx(), 0f), Size(6.dp.toPx(), size.height), CornerRadius(3.dp.toPx()))
                if (lanes.body.isNotEmpty()) LegendItem("High body stress") { bar(BodyHigh) }
                if (lanes.written.any { it.notes > 0 }) LegendItem("Obsidian note") { bar(Palette.Night) }
                if (lanes.written.any { it.here > 0 }) LegendItem("Written here") { bar(HereBar) }
            }
            if (ownLine) Row(Modifier.fillMaxWidth().height(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your time:", color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
                timeItems()
            }
        }
    }
}

@Composable
private fun LegendItem(label: String, mark: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.size(14.dp), mark)
        Text(label, color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false)
    }
}

private class Chip(val label: String, val from: Long, val to: Long, val back: Color, val ink: Color)

/**
 * Labels over the days they cover, on up to [rows] lines. Earlier ones in the list get their place
 * first, and one that would sit on top of another is left out: the day itself still lists it.
 */
@Composable
private fun Chips(range: Timeline.Range, rows: Int, chips: List<Chip>) {
    Layout(
        content = {
            chips.forEach { c ->
                // The white edge keeps it apart from a marked day behind it.
                Box(Modifier.border(1.5.dp, Palette.Card, ChipShape).padding(1.dp).clip(ChipShape).background(c.back).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text(c.label, color = c.ink, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { boxes, constraints ->
        val width = constraints.maxWidth
        val high = 27.dp.roundToPx()
        val row = ChipRow.roundToPx()
        val gap = 4.dp.roundToPx()
        val top = (constraints.maxHeight - row * rows) / 2 + (row - high) / 2
        val taken = List(rows) { mutableListOf<IntRange>() }
        val placed = boxes.mapIndexedNotNull { i, box ->
            val c = chips[i]
            val left = ((c.from - range.first).toFloat() / range.days * width).toInt()
            val right = ((c.to + 1 - range.first).toFloat() / range.days * width).toInt()
            val wide = maxOf(box.maxIntrinsicWidth(high), right - left).coerceAtMost(width)
            val x = left.coerceAtMost(width - wide)
            val here = x - gap..x + wide + gap
            val line = taken.indexOfFirst { r -> r.none { it.first < here.last && here.first < it.last } }
            if (line < 0) return@mapIndexedNotNull null
            taken[line] += here
            Triple(box.measure(Constraints.fixed(wide, high)), x, top + line * row)
        }
        layout(width, constraints.maxHeight) { placed.forEach { (p, x, y) -> p.place(x, y) } }
    }
}

private fun areaTint(area: Quadrant?): Pair<Color, Color> = when (area) {
    Quadrant.WOUND_UP -> Palette.WoundUp to Palette.WoundUpInk
    Quadrant.LIT_UP -> Palette.LitUp to Palette.LitUpInk
    Quadrant.LOW -> Palette.Low to Palette.LowInk
    Quadrant.SETTLED -> Palette.Settled to Palette.SettledInk
    null -> Palette.Ground to Palette.Ink
}

// ---- What stands out ----

@Composable
private fun NoticeCard(n: Timeline.Notice, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val canShow = n.days.isNotEmpty()
    Column(
        modifier.clip(shape).background(Palette.Card).then(if (on) Modifier.border(2.dp, Palette.LitUpDot, shape) else Modifier)
            .then(if (canShow) Modifier.semantics { selected = on }.tappable(onClick) else Modifier).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(n.title, color = Palette.Ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold)
        Text(n.text, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        if (canShow) Text(if (on) "Hide those days" else "Show those days", color = Palette.TealDeep, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    }
}

// ---- The day ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPanel(lanes: Timeline.Lanes, day: Long, today: Long, onPick: (Long) -> Unit, narrow: Boolean, modifier: Modifier) {
    val state by Repo.state.collectAsState()
    val platform = LocalPlatform.current
    val story = remember(state, day, today) { Timeline.story(state, Repo.byId, day, today) }
    val notes = platform.notesOn(day)
    val write = platform.noteWriter()
    Column(modifier.background(Palette.Card).padding(horizontal = 24.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (day == today) "Today" else "The day you picked", color = Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(LocalDate.ofEpochDay(day).format(longDay), color = Palette.Ink, lineHeight = 1.25.em, autoSize = TextAutoSize.StepBased(15.sp, 21.sp, 1.sp), fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            DayStep("‹", "The day before with something in it", neighbour(lanes, day, -1), onPick)
            DayStep("›", "The next day with something in it", neighbour(lanes, day, 1), onPick)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxSize().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                val (back, ink) = areaTint(story.area)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(back).padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(story.title, color = ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold)
                    (if (story.empty) "Nothing from this day is in the app." else story.detail?.replace(" of 5", "\u00a0of\u00a05"))?.let { Text(it, color = ink, fontSize = 13.5.sp, lineHeight = 18.sp) }
                    if (story.tags.isNotEmpty()) Text(story.tags.joinToString(", ") { Feelings.tagText(it) }.replaceFirstChar { it.uppercase() } + ".", color = ink, fontSize = 13.5.sp, lineHeight = 18.sp)
                }
                if (notes.isNotEmpty() || story.wrote.isNotEmpty() || story.notes.isNotEmpty()) Part("What you wrote") {
                    notes.forEach { n ->
                        Text("“${n.text}”", color = Palette.Ink, fontSize = 15.sp, lineHeight = 22.sp)
                        DeskLink(if (n.title.isEmpty()) "Open in Obsidian" else "Open “${n.title}” in Obsidian", n.open)
                    }
                    // The note itself may be on another device, or older than the days this one reads.
                    if (notes.isEmpty()) story.notes.forEach { Text("Your note “$it”.", color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 21.sp) }
                    story.wrote.forEach { e ->
                        Repo.byId[e.promptId]?.let { Text(if (e.followUpOf != null) it.followUp ?: it.text else Variety.text(it, e.variant), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp) }
                        Text(listOfNotNull(e.choice, e.text.ifBlank { null }).joinToString(". "), color = Palette.Ink, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                }
                TimeSpent.words(state, day)?.let { Part("Where the day went") { Said(it) } }
                Health.dayLine(state, day, lanes.bodyHigh)?.let { Part("Your body") { Said(it) } }
                if (story.who.isNotEmpty()) Part("Who came up") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        story.who.forEach { (id, name, tone) ->
                            Row(Modifier.clip(RoundedCornerShape(6.dp)).tappable { Navigation.openMap(id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Canvas(Modifier.size(14.dp)) { toneMark(center, 5.dp.toPx(), tone) }
                                Text(name, color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 20.sp)
                            }
                        }
                    }
                }
                if (story.tried.isNotEmpty()) Part("What you tried") {
                    Said(story.tried.joinToString(", ") { t -> t.title + (t.helped?.let { ", which helped $it out of 5" } ?: "") } + ".")
                }
                story.before?.let { Part("Leading up to it") { Said(it) } }
                story.after?.let { Part("What came next") { Said(it) } }
            }
            PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).offset(x = 16.dp).fillMaxHeight())
        }
        story.question?.let { q ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.Night).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(q, color = Palette.NightText, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                if (write != null) Text(
                    if (narrow) "Write in Obsidian" else "Write about it in Obsidian", color = Palette.Night, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    modifier = Modifier.clip(CircleShape).background(Palette.Mint).tappable { write(q) }.padding(horizontal = 18.dp, vertical = 11.dp),
                )
            }
        }
    }
}

@Composable
private fun DayStep(sign: String, what: String, to: Long?, onPick: (Long) -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).then(if (to != null) Modifier.semantics { contentDescription = what }.tappable { onPick(to) } else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(sign, color = if (to != null) Palette.TealDeep else Palette.Line, fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun Part(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Palette.Teal, fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold)
        content()
    }
}

@Composable
internal fun Said(text: String, modifier: Modifier = Modifier) = Text(text, color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 21.sp, modifier = modifier)
