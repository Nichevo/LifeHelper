package app.lifehelper.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ReminderKind
import app.lifehelper.core.ReminderPlan
import app.lifehelper.core.ReminderSettings
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.theme.Palette
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val labels = mapOf(
    ReminderKind.MORNING to "Morning mood",
    ReminderKind.MIDDAY to "Midday stress check",
    ReminderKind.EVENING to "Evening question",
    ReminderKind.WEEKLY to "Sunday weekly review",
)

private fun clock(minute: Int): String = LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern("h:mm a"))

/** Earlier or later by a quarter of an hour, round the clock. */
private fun step(minute: Int, by: Int) = Math.floorMod(minute + by, 24 * 60)

@Composable
private fun Toggle(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            sub?.let { Text(it, fontSize = 13.sp, color = Palette.Muted) }
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal))
    }
}

@Composable
private fun TimeRow(label: String, minute: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 14.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
        TextButton(onClick = { onChange(step(minute, -15)) }) { Text("−", color = Palette.TealDeep, fontSize = 18.sp) }
        Text(clock(minute), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        TextButton(onClick = { onChange(step(minute, 15)) }) { Text("+", color = Palette.TealDeep, fontSize = 18.sp) }
    }
}

/** Reminders from the tray. Times change by a quarter of an hour with − and +. */
@Composable
fun PcRemindersCard(platform: DesktopPlatform) {
    val state by Repo.state.collectAsState()
    val on by PcReminders.on.collectAsState()
    val s = state.settings.reminders
    var startup by remember { mutableStateOf(WindowsStartup.isOn()) }
    fun save(change: (ReminderSettings) -> ReminderSettings) = Repo.update { ReminderPlan.update(it, change) }

    LhCard {
        CardTitle("Check-in reminders on this PC")
        Hint(
            "Gentle nudges from the tray while LifeHelper is running. They only ever show the app's own wording, never anything you wrote. " +
                "Your phone keeps its own reminders, so you may only want them in one place.",
        )
        Toggle("Remind me on this PC", if (on) "Closing the window keeps LifeHelper running in the tray. Quit from the tray icon." else null, on) {
            PcReminders.setOn(it)
        }
        if (!on) return@LhCard
        s.reminders.forEach { r ->
            val quiet = ReminderPlan.inQuietHours(r.minute, s)
            val sub = listOfNotNull(
                "Sundays".takeIf { r.kind == ReminderKind.WEEKLY },
                clock(r.minute).takeIf { !r.enabled },
                "in quiet hours, so it won't come".takeIf { quiet && r.enabled },
            ).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { null }
            Toggle(labels[r.kind] ?: r.kind.title, sub, r.enabled) { v -> save { st -> st.copy(reminders = st.reminders.map { if (it.kind == r.kind) it.copy(enabled = v) else it }) } }
            if (r.enabled) TimeRow("Time", r.minute) { m -> save { st -> st.copy(reminders = st.reminders.map { if (it.kind == r.kind) it.copy(minute = m) else it }) } }
        }
        Toggle("Skip if I've already checked in", "No morning nudge after a mood tap, no evening one after an answer, on either device.", s.skipIfCheckedIn) { v ->
            save { it.copy(skipIfCheckedIn = v) }
        }
        TimeRow("Quiet from", s.quietStart) { m -> save { it.copy(quietStart = m) } }
        TimeRow("Quiet until", s.quietEnd) { m -> save { it.copy(quietEnd = m) } }
        if (WindowsStartup.supported) {
            Toggle("Start when I sign in to Windows", "Opens in the tray, without a window, so reminders come after a restart.", startup) { v ->
                WindowsStartup.set(v)
                startup = WindowsStartup.isOn()
            }
        }
        SecondaryButton("Send a test reminder", { platform.remind(ReminderKind.MORNING) }, Modifier.fillMaxWidth())
    }
}

/** Sets, changes or removes the PIN, and how long the app can be away before asking again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PcLockCard() {
    var isSet by remember { mutableStateOf(PcLock.isSet) }
    var minutes by remember { mutableStateOf(PcLock.minutes) }
    var editing by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    @Composable
    fun PinField(value: String, label: String, onChange: (String) -> Unit) = OutlinedTextField(
        value, { v -> onChange(v.take(32)) }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )

    LhCard {
        CardTitle("Lock on this PC")
        Hint(
            "Your data here is already sealed to your Windows account. A PIN also keeps it private when the PC is left signed in: " +
                "LifeHelper asks for it when it opens and after it's been in the background a while.",
        )
        if (isSet) {
            Text("Locked with a PIN", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            Hint("Ask again after this long in the background:")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 5, 15, 60).forEach { m -> SelectChip(if (m == 60) "1 hour" else "$m min", minutes == m, { PcLock.setMinutes(m); minutes = m }) }
            }
        }
        if (!editing) {
            SecondaryButton(if (isSet) "Change or remove the PIN" else "Set a PIN", { editing = true; message = null }, Modifier.fillMaxWidth())
        } else {
            if (isSet) PinField(current, "Current PIN") { current = it }
            PinField(pin, if (isSet) "New PIN (at least ${PcLock.MIN_LENGTH} characters)" else "PIN (at least ${PcLock.MIN_LENGTH} characters)") { pin = it }
            PinField(again, "The same again") { again = it }
            fun done(text: String) {
                message = text
                editing = false
                pin = ""; again = ""; current = ""
                isSet = PcLock.isSet
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Save PIN", {
                    when {
                        isSet && !PcLock.matches(current) -> message = "That isn't the current PIN."
                        pin != again -> message = "The two PINs don't match."
                        else -> { PcLock.set(pin); done("PIN saved.") }
                    }
                }, Modifier.weight(1f), enabled = pin.length >= PcLock.MIN_LENGTH && again.isNotEmpty())
                if (isSet) {
                    SecondaryButton("Remove", {
                        if (PcLock.matches(current)) { PcLock.clear(); done("The PIN is off.") } else message = "Enter the current PIN to remove it."
                    }, Modifier.weight(1f))
                }
            }
            TextButton(onClick = { editing = false; pin = ""; again = ""; current = ""; message = null }) { Text("Cancel", color = Palette.TealDeep) }
        }
        message?.let { Hint(it, Palette.TealDeep) }
    }
}

/** Covers the app until the PIN is entered. What was on screen underneath stays as it was. */
@Composable
fun PcLockScreen() {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var trying by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun tryPin() {
        if (pin.isEmpty() || trying) return
        val attempt = pin
        trying = true
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PcLock.unlock(attempt) }
            trying = false
            pin = ""
            if (!ok) message = "That isn't the PIN. Try again."
        }
    }
    Column(
        Modifier.fillMaxSize().background(Palette.Ground)
            // Clicks stop here, so nothing underneath can be pressed.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("LifeHelper", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
        Text(message ?: "Locked to keep your entries private.", color = if (message != null) Palette.Tense else Palette.Muted)
        OutlinedTextField(
            pin, { pin = it.take(32) }, Modifier.width(280.dp).focusRequester(focus)
                .onPreviewKeyEvent { e -> if (e.key == Key.Enter && e.type == KeyEventType.KeyUp) { tryPin(); true } else false },
            label = { Text("PIN") }, singleLine = true, enabled = !trying,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        PrimaryButton(if (trying) "Checking…" else "Unlock", ::tryPin, Modifier.width(280.dp), enabled = pin.isNotEmpty() && !trying)
    }
}

/** Updates > the newest build, installed without a restart. */
@Composable
fun PcUpdatesCard(platform: DesktopPlatform) {
    val view by Updates.view.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var auto by remember { mutableStateOf(Updates.automatic) }
    val build = Updates.build
    LhCard {
        CardTitle("Updates")
        if (!build.canUpdate) {
            Hint("This copy was built by hand, so it doesn't update itself. Unpack the newest zip from the GitHub release instead.")
            return@LhCard
        }
        Text("This PC has build ${build.number}.", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        Updates.home?.let { Hint("It runs from ${it.path}. Updates replace it in the same folder.") }
        val r = view.available
        when {
            view.installing -> Hint("Unpacking build ${r?.number}. LifeHelper then closes and opens again by itself.", Palette.TealDeep)
            view.downloading != null -> Hint("Downloading build ${r?.number}: ${view.downloading}%", Palette.TealDeep)
            r != null -> {
                Hint("Build ${r.number} is ready (${r.size / 1_000_000} MB).", Palette.TealDeep)
                PrimaryButton("Update now", { scope.launch { Updates.install(r, platform.quit) } }, Modifier.fillMaxWidth())
                Hint(
                    "LifeHelper saves your changes, syncs once more and closes. The new build takes the old one's place " +
                        "in the same folder and LifeHelper opens again, usually within a few seconds. No installer and no restart.",
                )
                if (r.page.startsWith("https://")) {
                    TextButton(onClick = { uri.openUri(r.page) }) { Text("What's in it", color = Palette.TealDeep) }
                }
            }
            view.checking -> Hint("Checking…")
            view.lastChecked > 0 -> Hint("You have the newest build.")
        }
        if (r == null && !view.checking && view.downloading == null) {
            SecondaryButton("Check for updates", { scope.launch { Updates.check(); Updates.noteChecked() } }, Modifier.fillMaxWidth())
        }
        view.message?.let { Hint(it, Palette.Tense) }
        Toggle("Check once a day", "Asks GitHub for the newest build number and tells you when there's one. Nothing about you or your entries is sent.", auto) {
            Updates.automatic = it
            auto = it
        }
    }
}
