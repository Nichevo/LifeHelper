package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.DayPart
import app.lifehelper.core.FactorPatterns
import app.lifehelper.core.Feelings
import app.lifehelper.core.JournalState
import app.lifehelper.core.Reading
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** Me > Reading: plain lines built from your own entries, each one editable and traceable. */
@Composable
fun ReadingCards(state: JournalState) {
    val today = Repo.today()
    val lines = Reading.build(state, Repo.byId, today)
    if (lines.isEmpty()) {
        LhCard {
            CardTitle("Your reading")
            Hint("This fills in as you check in on the feeling grid, add tags and try practices. A few days of check-ins is enough to start.")
        }
        return
    }
    Hint("Every line comes from your own entries. Tap to see them, edit or remove.")
    lines.forEach { ReadingLine(it) }
    val hidden = state.profile.readingEdits.filterValues { it.isEmpty() }.keys
    if (hidden.isNotEmpty()) {
        TextButton(onClick = { Repo.update { s -> hidden.fold(s) { acc, k -> Reading.edit(acc, k, null) } } }) {
            Text("Show ${hidden.size} hidden line${if (hidden.size == 1) "" else "s"}", color = Palette.TealDeep)
        }
    }
}

@Composable
private fun ReadingLine(line: Reading.Line) {
    var open by rememberSaveable(line.key) { mutableStateOf(false) }
    var editing by rememberSaveable(line.key) { mutableStateOf(false) }
    var text by rememberSaveable(line.key) { mutableStateOf(line.text) }
    val edited = Repo.state.value.profile.readingEdits.containsKey(line.key)
    LhCard(Modifier.clickable { open = !open }) {
        Text(line.title.uppercase(), color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(line.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, lineHeight = 22.sp)
        Hint(if (edited) "In your words" else "From ${line.sources.size} ${if (line.sources.size == 1) "entry" else "entries"}")
        if (open) {
            line.sources.take(12).forEach { Hint("• $it") }
            if (editing) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Save", { Repo.update { Reading.edit(it, line.key, text) }; editing = false }, Modifier.weight(1f))
                    SecondaryButton("Cancel", { editing = false }, Modifier.weight(1f))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Edit", { text = line.text; editing = true }, Modifier.weight(1f))
                    SecondaryButton("Remove", { Repo.update { Reading.edit(it, line.key, "") } }, Modifier.weight(1f))
                    if (edited) SecondaryButton("Reset", { Repo.update { Reading.edit(it, line.key, null) } }, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Week > Patterns: what goes with better or worse days. */
@Composable
fun PatternsTab(state: JournalState) {
    val today = Repo.today()
    val factors = FactorPatterns.find(state, today)
    val days = state.feelings.filter { it.day > today - FactorPatterns.WINDOW_DAYS }
    LivingPatterns(state)
    CardTitle("What affects you")
    Hint("From ${days.size} check-ins over six weeks. Patterns, not proof.")
    if (factors.isEmpty()) {
        LhCard {
            Hint(
                "Nothing stands out yet. Add a tag or two when you check in (like Slept badly or Outdoors). " +
                    "Once a tag has come up on 3 days, and 3 days without it, a comparison shows here.",
            )
        }
        return
    }
    factors.forEach { f ->
        LhCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CardTitle(f.tag)
                if (f.early) Hint("early, keep tracking")
            }
            Text(f.headline(), fontSize = 14.sp, color = if (f.helps) Palette.TealDeep else Palette.Tense, fontWeight = FontWeight.Bold)
            CompareBar("with", f.with, if (f.helps) Palette.Teal else Palette.Tense)
            CompareBar("without", f.without, Palette.Line)
            Hint(f.detail())
        }
    }
}

@Composable
private fun CompareBar(label: String, value: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.width(56.dp))
        Box(Modifier.weight(1f).height(14.dp).background(Palette.Ground, RoundedCornerShape(7.dp))) {
            Box(Modifier.fillMaxWidth((value / 5.0).toFloat().coerceIn(0.05f, 1f)).height(14.dp).background(color, RoundedCornerShape(7.dp)))
        }
        Text("%.1f".format(value), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, modifier = Modifier.width(32.dp))
    }
}

/** Week > Feelings: the week by time of day, plus the words used. */
@Composable
fun FeelingsWeekTab(state: JournalState) {
    val today = Repo.today()
    val rows = Feelings.weekByPart(state, today)
    LhCard {
        CardTitle("This week by time of day")
        Row(Modifier.fillMaxWidth()) {
            Text("", modifier = Modifier.width(40.dp))
            DayPart.entries.forEach { Text(it.label, fontSize = 11.sp, color = Palette.Muted, modifier = Modifier.weight(1f)) }
        }
        rows.reversed().forEach { (day, spots) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.width(36.dp),
                )
                spots.forEach { spot ->
                    Box(
                        Modifier.weight(1f).height(26.dp)
                            .background(spot?.let { quadrantCellColor(it.energy, it.pleasant) } ?: Palette.Ground, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        spot?.let { Text(it.quadrant.label, fontSize = 9.sp, color = quadrantInk(it.quadrant), maxLines = 1) }
                    }
                }
            }
        }
        Feelings.partSummary(state, today)?.let { Hint(it, Palette.TealDeep) }
    }
    val week = state.feelings.filter { it.day in (today - 6)..today }
    val words = week.mapNotNull { it.word }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    LhCard {
        CardTitle("Feeling words this week")
        if (words.isEmpty()) Hint("Pick a word after tapping the grid and it shows up here.")
        else Text(words.joinToString("  ·  ") { "${it.key} ${it.value}" }, fontSize = 14.sp, color = Palette.Ink)
        val body = week.flatMap { it.body }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4)
        if (body.isNotEmpty()) Hint("In your body: " + body.joinToString(", ") { "${it.key.lowercase()} (${it.value})" })
        val panics = state.panics.count { it.day in (today - 6)..today }
        if (panics > 0) Hint("Panic help used $panics time${if (panics == 1) "" else "s"} this week. That took courage.", Palette.TealDeep)
    }
}

/** A cell colour that deepens the further the spot is from the middle of the grid. */
private fun quadrantCellColor(energy: Int, pleasant: Int): Color {
    val q = app.lifehelper.core.Quadrant.of(energy, pleasant)
    val strength = ((abs(energy) + abs(pleasant)) / 200f).coerceIn(0.35f, 1f)
    return quadrantInk(q).copy(alpha = 0.15f + 0.35f * strength).over(quadrantColor(q))
}

private fun Color.over(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}
