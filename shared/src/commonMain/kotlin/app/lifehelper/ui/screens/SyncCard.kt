package app.lifehelper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.lifehelper.core.Backup
import app.lifehelper.data.SyncManager
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Turning on, connecting and running sync with LifeHelper on the other device. */
@Composable
fun SyncCard() {
    val setup by SyncManager.setup.collectAsState()
    val busy by SyncManager.busy.collectAsState()
    val note by SyncManager.note.collectAsState()
    val uri = LocalUriHandler.current
    val s = setup
    val here = LocalPlatform.current.deviceName
    val other = if (here == "PC") "phone" else "PC"

    LhCard {
        CardTitle("Sync with my $other")
        when {
            s == null -> {
                Hint(
                    "Keeps this $here and LifeHelper on your $other in step, through your own Dropbox. " +
                        "Off until you turn it on. Everything is locked with a passphrase before it leaves " +
                        "the $here, and LifeHelper can only reach its own folder in your Dropbox.",
                )
                var key by remember { mutableStateOf("") }
                var pass by remember { mutableStateOf("") }
                OutlinedTextField(
                    key, { key = it.trim() }, Modifier.fillMaxWidth(),
                    label = { Text("App key from your Dropbox app") }, singleLine = true,
                )
                PassField(pass, { pass = it }, "Sync passphrase, the same on your $other")
                val ready = key.length >= 8 && pass.length >= Backup.MIN_PASSPHRASE
                PrimaryButton("Open Dropbox to allow access", { uri.openUri(SyncManager.start(key, pass)) }, Modifier.fillMaxWidth(), enabled = ready)
                if (here == "PC") Hint("Use the same app key and passphrase as on your phone. The key is on the Settings tab of your app at dropbox.com/developers/apps.")
            }
            !s.connected -> {
                Hint("After you allow access, Dropbox shows a code. Copy it and paste it here.")
                var code by remember { mutableStateOf("") }
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text("Code from Dropbox") }, singleLine = true)
                PrimaryButton("Connect", { SyncManager.connect(code) }, Modifier.fillMaxWidth(), enabled = code.isNotBlank() && !busy)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Open Dropbox again", { uri.openUri(SyncManager.start(s.appKey, s.passphrase)) }, Modifier.weight(1f))
                    SecondaryButton("Cancel", { SyncManager.turnOff() }, Modifier.weight(1f))
                }
            }
            else -> {
                Hint(s.lastSyncAt?.let { "Last synced ${syncWhenText(it)}." } ?: "Not synced yet.")
                s.lastMessage?.let { Hint(it, Palette.TealDeep) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Sync now", { SyncManager.syncNow() }, Modifier.weight(1f), enabled = !busy)
                    SecondaryButton("Turn off", { SyncManager.turnOff() }, Modifier.weight(1f))
                }
                Hint("It also syncs when you open or leave the app, and shortly after a change. Turning off keeps your data here and in Dropbox.")
            }
        }
        if (busy) Hint("Syncing…", Palette.TealDeep)
        note?.let { Hint(it, Palette.Tense) }
    }
}

@Composable
private fun PassField(value: String, onChange: (String) -> Unit, label: String) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text("$label (at least ${Backup.MIN_PASSPHRASE} characters)") },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    if (value.isNotEmpty()) {
        // A typo here means the other device can't open this one's file, so let it be checked.
        TextButton(onClick = { show = !show }) { Text(if (show) "Hide passphrase" else "Show passphrase", color = Palette.TealDeep) }
    }
}

internal fun syncWhenText(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val time = t.format(DateTimeFormatter.ofPattern("HH:mm"))
    return if (t.toLocalDate() == LocalDate.now()) "today at $time" else t.format(DateTimeFormatter.ofPattern("d MMM")) + " at $time"
}
