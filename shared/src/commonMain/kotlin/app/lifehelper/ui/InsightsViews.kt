package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.DayPart
import app.lifehelper.core.FactorPatterns
import app.lifehelper.core.Feelings
import app.lifehelper.core.Health
import app.lifehelper.core.JournalState
import app.lifehelper.core.Quadrant
import app.lifehelper.core.Reading
import app.lifehelper.core.TimeSpent
import app.lifehelper.core.Trends
import app.lifehelper.core.Wording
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
        Hint(if (edited) "In your words" else line.basis)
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
    OverTimeCard(state)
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
            val t = remember(state, f) { Trends.tag(state, f, today) }
            TagWeeks(t.perWeek)
            t.often?.let { Hint(it) }
            t.thenNow(f)?.let { Hint(it, Palette.TealDeep) }
        }
    }
    TimeAndFeelings(state, today)
    BodyAndFeelings(state, today)
    BodyAndFeltGaps(state, today)
}

/** Patterns: days when the ring and the person's own check-ins told different stories. */
@Composable
private fun BodyAndFeltGaps(state: JournalState, today: Long) {
    val gaps = remember(state, today) { Health.gaps(state, today) }
    if (gaps.isEmpty()) return
    LhCard {
        CardTitle("When your body and your feelings disagree")
        Health.gapLines(gaps).forEach { Text(it, fontSize = 14.sp, color = Palette.Ink) }
        gaps.take(5).forEach { g ->
            Hint(
                java.time.LocalDate.ofEpochDay(g.day).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")) + " · " +
                    "ring ${TimeSpent.hours(g.stressMin)} of high stress · you said stress ${"%.1f".format(g.felt)} of 5",
                if (g.bodyMore) Palette.Tense else Palette.Muted,
            )
        }
        Hint("Neither one is the truth on its own. A gap is just something worth a second look.")
    }
}

/** Patterns: how days with more time in a place (from LifeData) line up with how they felt. */
@Composable
private fun TimeAndFeelings(state: JournalState, today: Long) {
    if (state.timeDays.none { it.day > today - FactorPatterns.WINDOW_DAYS }) return
    val factors = remember(state, today) { TimeSpent.find(state, today) }
    CardTitle("Your time and how you felt")
    val days = state.timeDays.count { it.day > today - FactorPatterns.WINDOW_DAYS }
    Hint("From $days days of time in LifeData over six weeks, set against your check-ins. Patterns, not proof.")
    if (factors.isEmpty()) {
        LhCard {
            Hint("Nothing stands out yet. Once there are 6 or more days with both time from LifeData and a check-in, the groups that go with better or harder days show here.")
        }
        return
    }
    factors.forEach { f ->
        LhCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CardTitle(f.title)
                if (f.early) Hint("early, keep tracking")
            }
            Text(f.headline(), fontSize = 14.sp, color = if (f.helps) Palette.TealDeep else Palette.Tense, fontWeight = FontWeight.Bold)
            CompareBar(if (f.over == 0) "with" else "more", f.compare.with, if (f.helps) Palette.Teal else Palette.Tense)
            CompareBar(if (f.over == 0) "without" else "less", f.compare.without, Palette.Line)
            Hint(f.detail())
            Hint(f.amounts())
        }
    }
}

/** Patterns: how days when the body was under more stress (from HealthDashboard) line up with how they felt. */
@Composable
private fun BodyAndFeelings(state: JournalState, today: Long) {
    val days = state.healthDays.count { it.day > today - FactorPatterns.WINDOW_DAYS }
    if (days == 0) return
    val factors = remember(state, today) { Health.find(state, today) }
    CardTitle("Your body's stress and how you felt")
    Hint("From $days days of your ring's readings in HealthDashboard over six weeks, set against your check-ins. Patterns, not proof.")
    if (factors.isEmpty()) {
        LhCard {
            Hint("Nothing stands out yet. Once there are 6 or more days with both readings and a check-in, the signs that go with better or harder days show here.")
        }
        return
    }
    factors.forEach { f ->
        LhCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CardTitle(f.sign.title)
                if (f.early) Hint("early, keep tracking")
            }
            Text(f.headline(), fontSize = 14.sp, color = if (f.helps) Palette.TealDeep else Palette.Tense, fontWeight = FontWeight.Bold)
            CompareBar("harder", f.compare.with, if (f.helps) Palette.Teal else Palette.Tense)
            CompareBar("the rest", f.compare.without, Palette.Line)
            Hint(f.detail())
            Hint(f.amounts())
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
        Trends.partShifts(state, today).forEach { Hint(it, Palette.TealDeep) }
    }
    WeekVsLastCard(state, today)
    WeeksMixCard(state, today)
    val week = state.feelings.filter { it.day in (today - 6)..today }
    val words = week.mapNotNull { it.word }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    LhCard {
        CardTitle("Feeling words this week")
        if (words.isEmpty()) Hint("Pick a word after tapping the grid and it shows up here.")
        else Text(words.joinToString("  ·  ") { "${it.key} ${it.value}" }, fontSize = 14.sp, color = Palette.Ink)
        val body = week.flatMap { it.body }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4)
        if (body.isNotEmpty()) Hint("In your body: " + body.joinToString(", ") { "${Wording.midSentence(it.key)} (${it.value})" })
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

/** Patterns: mood and stress week by week over the last eight weeks, with a line on where they've gone. */
@Composable
private fun OverTimeCard(state: JournalState) {
    val today = Repo.today()
    val weeks = remember(state, today) { Trends.weeks(state, today) }
    if (weeks.count { it.mood != null || it.stress != null } < 2) return
    LhCard {
        CardTitle("Over the last ${weeks.size} weeks")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LegendDot("Mood", Palette.Teal)
            LegendDot("Stress", Palette.Tense)
        }
        WeekLines(weeks)
        WeekLabels(weeks)
        Trends.drift(weeks).forEach { Hint(it, Palette.TealDeep) }
        Hint("Each point is a week's average, 1 to 5. Weeks with nothing logged are gaps.")
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(10.dp).height(10.dp).background(color, RoundedCornerShape(5.dp)))
        Text(label, fontSize = 12.sp, color = Palette.Muted)
    }
}

@Composable
private fun WeekLines(weeks: List<Trends.Week>) {
    val described = weeks.joinToString("; ") { w ->
        Trends.weekLabel(w.start) + ": " + listOfNotNull(
            w.mood?.let { "mood %.1f".format(it) }, w.stress?.let { "stress %.1f".format(it) },
        ).ifEmpty { listOf("nothing logged") }.joinToString(", ")
    }
    Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = described }) {
        val pad = 8f
        val step = if (weeks.size > 1) (size.width - pad * 2) / (weeks.size - 1) else 0f
        val y = { v: Double -> (pad + (5 - v) / 4.0 * (size.height - pad * 2)).toFloat() }
        listOf(1.0, 3.0, 5.0).forEach { drawLine(Palette.Line, Offset(0f, y(it)), Offset(size.width, y(it)), 2f) }
        fun series(values: List<Double?>, color: Color) {
            values.forEachIndexed { i, v ->
                if (v == null) return@forEachIndexed
                val p = Offset(pad + i * step, y(v))
                values.getOrNull(i + 1)?.let { next -> drawLine(color, p, Offset(pad + (i + 1) * step, y(next)), 5f) }
                drawCircle(Color.White, 9f, p)
                drawCircle(color, 6.5f, p)
            }
        }
        series(weeks.map { it.stress }, Palette.Tense)
        series(weeks.map { it.mood }, Palette.Teal)
    }
}

@Composable
private fun WeekLabels(weeks: List<Trends.Week>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(Trends.weekLabel(weeks.first().start), fontSize = 11.sp, color = Palette.Muted)
        Text("this week", fontSize = 11.sp, color = Palette.Muted)
    }
}

/** Days a tag came up in each of the last six weeks, as a small row of bars. */
@Composable
private fun TagWeeks(perWeek: List<Int>) {
    val top = (perWeek.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Days each week, oldest first: " + perWeek.joinToString(", ") },
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom,
        ) {
            perWeek.forEach { n ->
                Box(Modifier.weight(1f).height((3 + 25f * n / top).dp).background(if (n > 0) Palette.Mint else Palette.Line, RoundedCornerShape(3.dp)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("6 weeks ago", fontSize = 10.5.sp, color = Palette.Muted)
            Text("days each week", fontSize = 10.5.sp, color = Palette.Muted)
            Text("this week", fontSize = 10.5.sp, color = Palette.Muted)
        }
    }
}

/** Feelings: this week next to last week. */
@Composable
private fun WeekVsLastCard(state: JournalState, today: Long) {
    val c = remember(state, today) { Trends.compareWeeks(state, today) } ?: return
    LhCard {
        CardTitle("This week next to last week")
        c.changes.forEach { ch ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(ch.label, fontSize = 14.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                val whole = ch.label == "Days checked in"
                val fmt = { v: Double -> if (whole) v.toInt().toString() else "%.1f".format(v) }
                Text("${fmt(ch.then)}  →  ${fmt(ch.now)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                val (word, color) = when {
                    whole && ch.diff == 0.0 || !whole && ch.steady -> "same" to Palette.Muted
                    ch.better -> (if (whole) "more" else "better") to Palette.TealDeep
                    else -> (if (whole) "fewer" else "harder") to Palette.Tense
                }
                Text(word, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.width(56.dp).padding(start = 8.dp))
            }
        }
        if (c.lastWeek.share.isNotEmpty() && c.thisWeek.share.isNotEmpty()) {
            MixBar("last", c.lastWeek.share)
            MixBar("this", c.thisWeek.share)
        }
        c.gridLine?.let { Hint(it, Palette.TealDeep) }
        if (c.newWords.isNotEmpty()) Hint("New words this week: " + c.newWords.joinToString(", ") { it.lowercase() })
        if (c.quietWords.isNotEmpty()) Hint("Quieter this week: " + c.quietWords.joinToString(", ") { it.lowercase() })
    }
}

/** Feelings: the mix of the grid week by week, so a shift over a month or two is easy to see. */
@Composable
private fun WeeksMixCard(state: JournalState, today: Long) {
    val weeks = remember(state, today) { Trends.weeks(state, today) }
    if (weeks.count { it.share.isNotEmpty() } < 2) return
    LhCard {
        CardTitle("Your weeks by feeling")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Quadrant.entries.forEach { LegendDot(it.label, quadrantInk(it).copy(alpha = 0.55f).over(quadrantColor(it))) }
        }
        weeks.forEach { w -> MixBar(if (w.end == today) "this" else Trends.weekLabel(w.start), w.share) }
        Hint("Each row is a week of check-ins, newest at the bottom, split by area of the grid.")
    }
}

@Composable
private fun MixBar(label: String, share: Map<Quadrant, Double>) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 11.5.sp, color = Palette.Muted, modifier = Modifier.width(48.dp))
        val desc = if (share.isEmpty()) "no check-ins" else share.entries.joinToString(", ") { "${it.key.label} ${(it.value * 100).toInt()}%" }
        Row(Modifier.weight(1f).height(14.dp).background(Palette.Ground, RoundedCornerShape(7.dp)).semantics { contentDescription = "$label: $desc" }) {
            Quadrant.entries.forEach { q ->
                val p = share[q] ?: 0.0
                if (p > 0) Box(Modifier.weight(p.toFloat()).height(14.dp).background(quadrantInk(q).copy(alpha = 0.55f).over(quadrantColor(q))))
            }
        }
    }
}
