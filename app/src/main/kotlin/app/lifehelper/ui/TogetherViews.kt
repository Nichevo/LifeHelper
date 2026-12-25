package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Connections
import app.lifehelper.core.Connections.Together
import app.lifehelper.core.JournalState
import app.lifehelper.core.Wording
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette

private const val TOPICS_SHOWN = 4

/** Top of Me > Profiles: what the profiles say together, where they disagree, and the topics they share. */
@Composable
fun TogetherCards(state: JournalState) {
    val today = Repo.today()
    val views = remember(state, today) { Connections.views(state, Repo.byId, today) }
    val portraits = remember(state, today) { Connections.portraits(state, Repo.byId, today) }
    val gaps = remember(views) { views.mapNotNull { it.gap }.sortedByDescending { it.size } }
    if (views.isEmpty()) {
        LhCard {
            CardTitle("You, taken together")
            Hint("Once two of your profiles have looked at the same thing, this shows where they agree, where they differ and what they say together. Quick questions fill it in.")
        }
        return
    }
    if (portraits.isNotEmpty()) PortraitCard(portraits, gaps.firstOrNull())
    gaps.firstOrNull()?.let { key(it.topic.id) { GapCard(it, gaps.size - 1, today) } }
    TopicsCard(views)
    TravelCard(state)
}

@Composable
private fun Kicker(text: String, color: Color) {
    Text(text.uppercase(), color = color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
}

@Composable
private fun PortraitCard(portraits: List<Connections.Portrait>, gap: Connections.Gap?) {
    LhCard(dark = true) {
        Text("You, taken together", color = Palette.NightText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        portraits.forEach { p ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(p.title, color = Palette.Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(p.text, color = Palette.NightText, fontSize = 15.sp, lineHeight = 21.sp)
                Hint("From " + Wording.join(p.sources), Palette.NightMuted)
            }
        }
        if (gap != null) {
            Hint("Your next questions will look at ${Wording.midSentence(gap.topic.title)}, where your profiles disagree.", Palette.NightMuted)
        }
    }
}

/** The widest disagreement, and a way to settle it. */
@Composable
private fun GapCard(gap: Connections.Gap, others: Int, today: Long) {
    LhCard {
        Kicker("Pulling apart", Palette.Tense)
        CardTitle(gap.topic.title)
        Text(gap.text(), color = Palette.Ink, fontSize = 15.sp, lineHeight = 21.sp)
        Hint("Which is more like you?")
        listOf(gap.a, gap.b).forEach { r ->
            SecondaryButton(gap.topic.end(r.value), { Repo.update { Connections.settle(it, gap, r, today) } }, Modifier.fillMaxWidth())
        }
        SecondaryButton("Both: it depends who I'm with", { Repo.update { Connections.settle(it, gap, null, today) } }, Modifier.fillMaxWidth())
        if (others > 0) Hint("$others more ${if (others == 1) "disagreement" else "disagreements"} after this one.")
    }
}

@Composable
private fun TopicsCard(views: List<Connections.View>) {
    var all by rememberSaveable { mutableStateOf(false) }
    LhCard {
        CardTitle("One topic, many profiles")
        Hint("Each dot is one profile's own answer. Tap a topic to see which is which.")
        (if (all) views else views.take(TOPICS_SHOWN)).forEach { TopicRow(it) }
        if (views.size > TOPICS_SHOWN) {
            TextButton(onClick = { all = !all }) { Text(if (all) "Show fewer" else "Show all ${views.size} topics", color = Palette.TealDeep) }
        }
    }
}

private fun colors(t: Together): Pair<Color, Color> = when (t) {
    Together.AGREE -> Palette.TealSoft to Palette.TealDeep
    Together.APART -> Palette.WoundUp to Palette.WoundUpInk
    Together.SETTLED -> Palette.Low to Palette.LowInk
    Together.OPEN -> Palette.Ground to Palette.Ink
}

@Composable
private fun TopicRow(v: Connections.View) {
    var open by rememberSaveable(v.topic.id) { mutableStateOf(false) }
    val apart = setOfNotNull(v.gap?.a?.key, v.gap?.b?.key)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.fillMaxWidth().clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(v.topic.title, color = Palette.Ink, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                val (bg, ink) = colors(v.together)
                Text(
                    v.status, color = ink, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Dots(v.readings, apart, "${v.topic.title}, from ${v.topic.left} to ${v.topic.right}. ${v.line}")
            Ends(v.topic)
        }
        if (!open) return@Column
        Text(v.line, color = Palette.Ink, fontSize = 13.5.sp, lineHeight = 19.sp)
        v.readings.forEach { r ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.label, color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Hint(if (r.related) "related" else r.sure.label)
                }
                Dots(listOf(r), apart, "${r.label}: ${r.value} of 100 towards ${v.topic.right}")
            }
        }
        if (v.settled != null) {
            TextButton(onClick = { Repo.update { Connections.unsettle(it, v.topic.id) } }) { Text("Undo my choice", color = Palette.TealDeep, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun Ends(topic: Connections.Topic) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(topic.left, fontSize = 11.5.sp, color = Palette.Muted)
        Text(topic.right, fontSize = 11.5.sp, color = Palette.Muted)
    }
}

/** Readings on one line. Ones that only touch the topic are smaller; the two that disagree are orange. */
@Composable
private fun Dots(readings: List<Connections.Reading>, apart: Set<String>, description: String) {
    Canvas(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = description }) {
        val cy = size.height / 2
        val r = 7.dp.toPx()
        val line = 6.dp.toPx()
        drawRoundRect(Palette.Line, Offset(0f, cy - line / 2), Size(size.width, line), CornerRadius(line / 2, line / 2))
        drawLine(Palette.Muted.copy(alpha = 0.4f), Offset(size.width / 2, cy - r), Offset(size.width / 2, cy + r), 1.dp.toPx())
        // Main readings go on last, so they sit on top.
        readings.sortedByDescending { it.related }.forEach { d ->
            val radius = if (d.related) r * 0.65f else r
            val at = Offset(r + d.value / 100f * (size.width - 2 * r), cy)
            drawCircle(Color.White, radius + 1.5.dp.toPx(), at)
            drawCircle(if (d.key in apart) Palette.Tense else if (d.related) Palette.Mint else Palette.Teal, radius, at)
        }
    }
}

@Composable
private fun TravelCard(state: JournalState) {
    LhCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardTitle("Let answers inform related profiles", modifier = Modifier.weight(1f))
            Switch(
                checked = state.settings.answersTravel,
                onCheckedChange = { on -> Repo.update { it.copy(settings = it.settings.copy(answersTravel = on)) } },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        Hint("An answer also leaves a clue about a third as strong in profiles that look at the same topic. Those clues are labelled, and never make a reading firm by themselves.")
    }
}
