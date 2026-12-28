package app.lifehelper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Health
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * Me > Body stress from HealthDashboard: what this is, what has come in, and the last week day by
 * day. [exchange] is the PC's part, which chooses the shared folder and has the mood switch; the
 * phone has none and only shows what sync brought.
 */
@Composable
fun HealthDaysCard(exchange: (@Composable () -> Unit)?) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    ScreenTitle("Body stress from HealthDashboard", "YOUR RING AND HOW YOU FELT")
    LhCard {
        CardTitle("What this is")
        Hint(
            "HealthDashboard can leave a small file with your ring's stress signs for each day: minutes of high stress " +
                "and of recovery, overnight HRV, resting heart rate and readiness. LifeHelper keeps only those numbers and " +
                "sets them beside how you felt on Patterns.",
        )
        Hint(
            "If you turn it on, LifeHelper leaves a file back with each day's average mood, 1 to 5, and how many check-ins " +
                "it came from, so HealthDashboard can look for links too. No words, notes, people or times of day go in it.",
        )
        if (exchange == null) {
            Hint("The PC app swaps the files through Dropbox and syncs the days here. Open this page in LifeHelper on your PC to set it up.", Palette.TealDeep)
        }
    }
    exchange?.invoke()
    val days = state.healthDays.sortedByDescending { it.day }
    if (days.isEmpty()) return
    LhCard {
        CardTitle("${days.size} day${if (days.size == 1) "" else "s"} so far")
        Hint("Newest: ${LocalDate.ofEpochDay(days.first().day).format(dayFormat)} · oldest: ${LocalDate.ofEpochDay(days.last().day).format(dayFormat)}")
        days.filter { it.day > today - 8 }.forEach { d ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(LocalDate.ofEpochDay(d.day).format(DateTimeFormatter.ofPattern("EEE d")), fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.width(56.dp))
                Text(Health.words(d) ?: "", fontSize = 13.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
            }
        }
    }
}
