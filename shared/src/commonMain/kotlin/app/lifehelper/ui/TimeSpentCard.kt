package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.TimeDay
import app.lifehelper.core.TimeSpent
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * The same colour for a group wherever it shows. Kept clear of teal (mood) and the warm, tense and
 * mixed colours (tone), so a group is never mistaken for either. LifeData's usual groups have their
 * own; others are picked by name.
 */
fun groupColor(group: String): Color = when (group.lowercase()) {
    "home" -> Color(0xFF9BB0C9)
    "work" -> Color(0xFF4F6D9A)
    "social" -> Color(0xFFD08AB0)
    "exercise", "outdoors" -> Color(0xFF8AA05A)
    TimeSpent.PRIVATE.lowercase(), TimeSpent.OTHER.lowercase() -> Palette.Line
    else -> listOf(Color(0xFFB59B6D), Color(0xFF7F8C99), Color(0xFF6F9FB0), Color(0xFFA88BC9))[Math.floorMod(group.lowercase().hashCode(), 4)]
}

/**
 * Me > Time from LifeData: what has come in, and the last week day by day. [reader] is the PC's
 * part, which chooses LifeData's folder; the phone has none and only shows what sync brought.
 */
@Composable
fun TimeSpentCard(reader: (@Composable () -> Unit)?) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    ScreenTitle("Time from LifeData", "HOW YOU SPENT YOUR DAYS")
    LhCard {
        CardTitle("What this is")
        Hint(
            "LifeData, your location app, can write a small file for each finished day with how many minutes you spent " +
                "in each of its groups, such as Home, Work and Social. LifeHelper keeps only those minutes, and sets them " +
                "beside how you felt on Patterns and in the weekly review. No places or times of day are kept, and nothing leaves your devices.",
        )
        if (reader == null) {
            Hint(
                "The PC app reads the files from Dropbox and syncs the minutes here. In LifeData, turn on Your data › Feed your own apps " +
                    "with minutes, then open this page in LifeHelper on your PC.",
                Palette.TealDeep,
            )
        }
    }
    reader?.invoke()
    val days = state.timeDays.sortedByDescending { it.day }
    if (days.isEmpty()) return
    LhCard {
        CardTitle("${days.size} day${if (days.size == 1) "" else "s"} so far")
        Hint("Newest: ${LocalDate.ofEpochDay(days.first().day).format(dayFormat)} · oldest: ${LocalDate.ofEpochDay(days.last().day).format(dayFormat)}")
        TimeSpent.week(state, today)?.let { Text(it.line(), fontSize = 14.sp, color = Palette.Ink) }
        days.filter { it.day > today - 8 }.forEach { DayBar(it) }
    }
}

/** One day as a bar split by group, with the biggest few named. */
@Composable
fun DayBar(d: TimeDay) {
    val total = d.minutes.values.sum().coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(LocalDate.ofEpochDay(d.day).format(DateTimeFormatter.ofPattern("EEE d")), fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.width(48.dp))
        Row(Modifier.weight(1f).height(14.dp).background(Palette.Ground, RoundedCornerShape(7.dp))) {
            d.minutes.entries.sortedByDescending { it.value }.forEach { (g, m) ->
                Box(Modifier.weight(m.toFloat() / total).fillMaxHeight().background(groupColor(g)))
            }
        }
    }
    Hint(d.minutes.entries.sortedByDescending { it.value }.take(4).joinToString(" · ") { (g, m) -> "$g ${TimeSpent.hours(m)}" }, modifier = Modifier.padding(start = 56.dp))
}
