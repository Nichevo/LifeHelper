package app.lifehelper.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ReminderKind
import app.lifehelper.core.ReminderPlan
import app.lifehelper.core.ReminderSettings
import app.lifehelper.data.Repo
import app.lifehelper.notify.Reminders
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.theme.Palette
import app.lifehelper.widget.Widgets
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val labels = mapOf(
    ReminderKind.MORNING to "Morning mood",
    ReminderKind.MIDDAY to "Midday stress check",
    ReminderKind.EVENING to "Evening question",
    ReminderKind.WEEKLY to "Sunday weekly review",
)

private fun clock(minute: Int): String =
    LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern("h:mm a"))

@Composable
private fun SettingSwitch(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit, onSubClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            if (sub != null) {
                Text(
                    sub, fontSize = 13.sp,
                    color = if (onSubClick != null) Palette.TealDeep else Palette.Muted,
                    modifier = if (onSubClick != null) Modifier.clickable { onSubClick() }.padding(vertical = 2.dp) else Modifier,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal))
    }
}

@Composable
fun RemindersCard() {
    val context = LocalContext.current
    val state by Repo.state.collectAsState()
    val s = state.settings.reminders
    var allowed by remember { mutableStateOf(Reminders.canNotify(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    fun save(change: (ReminderSettings) -> ReminderSettings) {
        Repo.update { ReminderPlan.update(it, change) }
        Reminders.scheduleAll(context)
    }

    fun pickTime(minute: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, minute / 60, minute % 60, false).show()
    }

    LhCard {
        CardTitle("Check-in reminders")
        Hint("Gentle nudges during the day. They only ever show the app's own wording, never anything you wrote.")
        if (!allowed) {
            PrimaryButton("Allow notifications", { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth())
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            s.reminders.forEach { r ->
                val day = if (r.kind == ReminderKind.WEEKLY) "Sundays, " else ""
                val quiet = ReminderPlan.inQuietHours(r.minute, s)
                SettingSwitch(
                    title = labels[r.kind] ?: r.kind.title,
                    sub = day + clock(r.minute) + (if (quiet) " (in quiet hours, so it won't come)" else "") + "  ·  change",
                    checked = r.enabled,
                    onChange = { on -> save { st -> st.copy(reminders = st.reminders.map { if (it.kind == r.kind) it.copy(enabled = on) else it }) } },
                    onSubClick = { pickTime(r.minute) { m -> save { st -> st.copy(reminders = st.reminders.map { if (it.kind == r.kind) it.copy(minute = m) else it }) } } },
                )
            }
            SettingSwitch(
                "Skip if I've already checked in", "No morning nudge after a mood tap, no evening one after an answer.",
                s.skipIfCheckedIn, { on -> save { it.copy(skipIfCheckedIn = on) } },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton("Quiet from ${clock(s.quietStart)}", { pickTime(s.quietStart) { m -> save { it.copy(quietStart = m) } } }, Modifier.weight(1f))
            SecondaryButton("until ${clock(s.quietEnd)}", { pickTime(s.quietEnd) { m -> save { it.copy(quietEnd = m) } } }, Modifier.weight(1f))
        }
        val lateRiser = state.profile.activeFacts().any {
            (it.questionId == "life-mornings" && it.value == "Sleep in") || (it.questionId == "life-bedtime" && it.value == "Night owl")
        }
        val morning = s.reminders.firstOrNull { it.kind == ReminderKind.MORNING }
        if (lateRiser && morning != null && morning.enabled && morning.minute < 9 * 60) {
            Hint("You said you're more of a late riser. Want the morning check-in a bit later?", Palette.TealDeep)
            SecondaryButton("Move it to 9:30 am", {
                save { st -> st.copy(reminders = st.reminders.map { if (it.kind == ReminderKind.MORNING) it.copy(minute = 9 * 60 + 30) else it }) }
            }, Modifier.fillMaxWidth())
        }
        if (allowed) {
            SecondaryButton("Send a test reminder", { Reminders.show(context, ReminderKind.MORNING) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun WidgetsCard() {
    val context = LocalContext.current
    val state by Repo.state.collectAsState()
    LhCard {
        CardTitle("Home-screen widgets")
        Hint("Add them from your home screen: long-press, then Widgets, then LifeHelper. There's Today (4×2), My week (4×2), 2-minute reset (2×1) and Panic help (2×1).")
        SettingSwitch(
            "Private mode", "Hides today's question, your numbers and your intention on the widgets.",
            state.settings.widgetPrivate,
            { on ->
                Repo.update { it.copy(settings = it.settings.copy(widgetPrivate = on)) }
                Widgets.refresh(context, force = true)
            },
        )
    }
}
