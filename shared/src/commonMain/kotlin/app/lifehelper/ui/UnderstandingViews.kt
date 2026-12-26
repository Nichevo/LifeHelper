package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import app.lifehelper.core.Changes
import app.lifehelper.core.JournalState
import app.lifehelper.core.Patterns
import app.lifehelper.core.Quadrant
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Week > Patterns: every pattern the app has found, rechecked week by week. */
@Composable
fun LivingPatterns(state: JournalState) {
    val today = Repo.today()
    val living = remember(state) { Patterns.living(state, Repo.byId, today) }
    if (living.isEmpty()) return
    CardTitle("Your patterns")
    Hint("Rechecked every week. Each shows how often it held over the last ${Patterns.WEEKS} weeks, and fades when it stops happening.")
    living.filter { it.askStillTrue }.forEach { l ->
        LhCard(dark = true) {
            Text("STILL TRUE?", color = Palette.Mint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("\"${l.fact.text}\" hasn't shown up for 5 weeks.", color = Palette.NightText, fontSize = 15.sp, lineHeight = 21.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Keep it", { Repo.update { Patterns.keep(it, l.fact.id, today) } }, Modifier.weight(1f))
                SecondaryButton("Let it fade", { Repo.update { Patterns.letFade(it, l.fact.id) } }, Modifier.weight(1f), onDark = true)
            }
        }
    }
    living.filterNot { it.askStillTrue }.forEach { l ->
        LhCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val (bg, ink) = when (l.trend) {
                    Patterns.Trend.STRONGER -> Palette.TealSoft to Palette.TealDeep
                    Patterns.Trend.STEADY, Patterns.Trend.NEW, Patterns.Trend.ON_AND_OFF -> Palette.Ground to Palette.Ink
                    Patterns.Trend.FADING -> Palette.WoundUp to Palette.WoundUpInk
                }
                Text(l.trend.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
                Hint("held ${l.held} of ${l.weeks.size} weeks")
            }
            Text(l.fact.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink, lineHeight = 21.sp)
            Row(Modifier.fillMaxWidth().semantics { contentDescription = "Held in ${l.held} of the last ${l.weeks.size} weeks" }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                l.weeks.forEach { held -> Box(Modifier.weight(1f).height(10.dp).background(if (held) Palette.Teal else Palette.Line, RoundedCornerShape(3.dp))) }
            }
            if (l.trend == Patterns.Trend.FADING) {
                SecondaryButton("Let it fade now", { Repo.update { Patterns.letFade(it, l.fact.id) } }, Modifier.fillMaxWidth())
            }
        }
    }
}

private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy")

/** Me > How you've changed: the long view, since the first day. */
@Composable
fun ChangesCards(state: JournalState) {
    val today = Repo.today()
    val moved = remember(state) { Changes.answersMoved(state, Repo.byId) }
    val shares = remember(state) { Changes.quadrantShareByMonth(state, today = today) }
    val words = remember(state) { Changes.feelingWords(state, today) }
    val shifts = remember(state) { Changes.lensShifts(state, Repo.byId, today) }
    ScreenTitle("How you've changed", "THE LONG VIEW")
    if (moved.isEmpty() && shares.size < 2 && words == null && shifts.isEmpty()) {
        LhCard { Hint("This fills in over the months: profiles that move, answers you'd give differently now, and how your check-ins shift.") }
        return
    }
    if (shifts.isNotEmpty()) {
        LhCard {
            CardTitle("Profiles that moved")
            shifts.take(6).forEach { (d, line) -> Hint("• ${d.lens.title}${d.name?.let { ": $it" } ?: ""}. $line") }
        }
    }
    if (moved.isNotEmpty()) {
        LhCard {
            CardTitle("Answers that moved")
            moved.take(5).forEach { m ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(m.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(m.left, fontSize = 11.5.sp, color = Palette.Muted)
                        Text(m.right, fontSize = 11.5.sp, color = Palette.Muted)
                    }
                    Canvas(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = "${m.title}: from ${m.then} to ${m.now} of 100" }) {
                        val cy = size.height / 2
                        val x = { p: Int -> p / 100f * size.width }
                        drawRoundRect(Palette.Line, Offset(0f, cy - 6f), Size(size.width, 12f), CornerRadius(6f, 6f))
                        drawLine(Palette.Teal, Offset(x(m.then), cy), Offset(x(m.now), cy), 5f)
                        drawCircle(Palette.Muted, 10f, Offset(x(m.then), cy))
                        drawCircle(Color.White, 14f, Offset(x(m.now), cy))
                        drawCircle(Palette.Teal, 11f, Offset(x(m.now), cy))
                    }
                    Hint("${LocalDate.ofEpochDay(m.thenDay).format(monthYear)} (grey) to ${LocalDate.ofEpochDay(m.nowDay).format(monthYear)} (teal)")
                }
            }
        }
    }
    if (shares.size >= 2) {
        LhCard {
            CardTitle("Settled share of check-ins")
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                shares.forEach { (_, share) ->
                    val p = share[Quadrant.SETTLED] ?: 0.0
                    Box(Modifier.weight(1f).height((10 + 100 * p).dp).background(Palette.Teal, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shares.forEach { (d, share) ->
                    Text("${Changes.monthLabel(d)} ${((share[Quadrant.SETTLED] ?: 0.0) * 100).toInt()}%", fontSize = 11.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    words?.let { (early, recent) ->
        LhCard(dark = true) {
            CardTitle("Your words for feelings", Palette.NightText)
            val fresh = recent - early
            Text(
                "You used ${early.size} feeling word${if (early.size == 1) "" else "s"} in your first month and ${recent.size} in the last month." +
                    if (fresh.isNotEmpty()) " New lately: ${fresh.take(4).joinToString(", ") { it.lowercase() }}." else "",
                color = Palette.NightText, fontSize = 14.sp, lineHeight = 20.sp,
            )
        }
    }
}
