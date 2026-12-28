package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Desk
import app.lifehelper.core.Feelings
import app.lifehelper.core.JournalState
import app.lifehelper.core.Trends
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dayMonth = DateTimeFormatter.ofPattern("d MMM")
private val fullDay = DateTimeFormatter.ofPattern("EEE d MMM")

/** What one day on the line was: "Thu 18 Dec: mood 2.1, Anxious, slept badly". */
private fun describe(d: Desk.MoodDay): String {
    val said = listOfNotNull(
        "mood ${"%.1f".format(d.mood)}",
        d.words.firstOrNull() ?: d.area?.label,
    ) + d.tags.take(2).map(Feelings::tagText)
    return LocalDate.ofEpochDay(d.day).format(fullDay) + ": " + said.joinToString(", ")
}

/**
 * Your mood over the last eight weeks as one line, smoothed over a few days, with a dot on the
 * day that stood out in each week. Moving the mouse along it reads out each day, and a click opens
 * that day on the timeline.
 */
@Composable
fun ColumnScope.MoodLine(state: JournalState, today: Long, modifier: Modifier) {
    val line = remember(state, today) { Desk.moodLine(state, today) }
    val drift = remember(state, today) { Trends.drift(Trends.weeks(state, today)).lastOrNull { it.startsWith("Mood") } }
    var over by remember { mutableStateOf<Desk.MoodDay?>(null) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CardTitle("Your last eight weeks")
        // The day under the mouse, or what the line adds up to when there isn't one.
        Text(
            over?.let(::describe) ?: drift ?: "", color = if (over != null) Palette.Ink else Palette.Muted, fontSize = 13.sp, maxLines = 1,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
        )
        Text(
            "Open the timeline", color = Palette.TealDeep, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.tappable { Navigation.request.value = Navigation.GoTab(Tab.TIMELINE) }.padding(vertical = 2.dp),
        )
    }
    if (line.size < 3) {
        Hint("Check in on a few different days and your mood draws itself here.")
        return
    }
    val first = today - Desk.LINE_DAYS + 1
    val marks = remember(line, today) { Desk.standouts(line, today) }
    Row(modifier.fillMaxWidth()) {
        Column(Modifier.padding(end = 8.dp)) {
            Text("Good", color = Palette.Muted, fontSize = 11.sp, lineHeight = 13.sp)
            Box(Modifier.weight(1f))
            Text("Hard", color = Palette.Muted, fontSize = 11.sp, lineHeight = 13.sp, modifier = Modifier.padding(bottom = 18.dp))
        }
        Column(Modifier.weight(1f)) {
            Canvas(
                Modifier.weight(1f).fillMaxWidth().pointerHoverIcon(PointerIcon.Hand)
                    .semantics { contentDescription = "Your mood over the last eight weeks. " + (drift ?: "") }
                    .pointerInput(line, first) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent()
                                over = if (e.type == PointerEventType.Exit) null else {
                                    val day = first + (e.changes.first().position.x / size.width * Desk.LINE_DAYS)
                                    // The nearest day with a mood, unless there's nothing near.
                                    line.minBy { abs(it.day + 0.5f - day) }.takeIf { abs(it.day + 0.5f - day) <= 4 }
                                }
                                if (e.type == PointerEventType.Release) over?.let {
                                    Navigation.timelineDay.value = it.day
                                    Navigation.request.value = Navigation.GoTab(Tab.TIMELINE)
                                }
                            }
                        }
                    },
            ) { drawMood(line, marks, over, first, Desk.LINE_DAYS) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                (0 until Desk.LINE_DAYS / 7).forEach { w ->
                    Text(
                        LocalDate.ofEpochDay(first + 7L * w).format(dayMonth), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp,
                        maxLines = 1, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * The mood line across [days] days from [first], with a dot on each of [marks] and a bigger one on
 * [over], which also gets a line down from top to bottom when [cursor] is set.
 */
internal fun DrawScope.drawMood(line: List<Desk.MoodDay>, marks: List<Desk.MoodDay>, over: Desk.MoodDay?, first: Long, days: Int, cursor: Boolean = true) {
    val room = 7.dp.toPx()
    fun x(day: Long) = (day - first + 0.5f) / days * size.width
    fun y(mood: Double) = room + (1 - ((mood - 1) / 4).toFloat()) * (size.height - 2 * room)
    fun dot(d: Desk.MoodDay, radius: Float) {
        drawCircle(Palette.Card, radius + 2.dp.toPx(), Offset(x(d.day), y(d.line)))
        drawCircle(Palette.Teal, radius, Offset(x(d.day), y(d.line)))
    }
    drawLine(Palette.Line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    Desk.runs(line).forEach { run ->
        if (run.size == 1) {
            dot(run[0], 3.dp.toPx())
            return@forEach
        }
        val path = Path().apply {
            moveTo(x(run[0].day), y(run[0].line))
            // Each piece heads the way its neighbours do, so the line bends without steps.
            for (i in 1 until run.size) {
                val (a, b) = run[i - 1] to run[i]
                val before = run.getOrElse(i - 2) { a }
                val after = run.getOrElse(i + 1) { b }
                cubicTo(
                    x(a.day) + (x(b.day) - x(before.day)) / 6, y(a.line) + (y(b.line) - y(before.line)) / 6,
                    x(b.day) - (x(after.day) - x(a.day)) / 6, y(b.line) - (y(after.line) - y(a.line)) / 6,
                    x(b.day), y(b.line),
                )
            }
        }
        val under = Path().apply {
            addPath(path)
            lineTo(x(run.last().day), size.height)
            lineTo(x(run[0].day), size.height)
            close()
        }
        drawPath(under, Palette.Teal.copy(alpha = 0.1f))
        drawPath(path, Palette.Teal, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    marks.forEach { dot(it, 4.5.dp.toPx()) }
    over?.let {
        if (cursor) drawLine(Palette.NightMuted, Offset(x(it.day), 0f), Offset(x(it.day), size.height), 1.dp.toPx())
        dot(it, 5.5.dp.toPx())
    }
}
