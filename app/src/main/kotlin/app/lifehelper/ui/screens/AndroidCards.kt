package app.lifehelper.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ai.Assistant
import app.lifehelper.ai.OnDeviceModel
import app.lifehelper.core.Scenes
import app.lifehelper.core.Backup
import app.lifehelper.core.FactSource
import app.lifehelper.core.FactStatus
import app.lifehelper.core.FocusArea
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.ProfileArea
import app.lifehelper.core.ProfileFact
import app.lifehelper.core.ProfileLogic
import androidx.compose.foundation.clickable
import app.lifehelper.core.ItemType
import app.lifehelper.core.Variety
import app.lifehelper.core.Track
import app.lifehelper.data.Repo
import app.lifehelper.data.SyncManager
import app.lifehelper.notify.Reminders
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.ConnectionWebCard
import app.lifehelper.ui.ReadingCards
import app.lifehelper.ui.LeanCards
import app.lifehelper.ui.ChangesCards
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.isWide
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.rememberMovable
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The Me tab's cards that only work on the phone: Gemini Nano, and files through the system picker.

@Composable
internal fun AiCard() {
    val state by Repo.state.collectAsState()
    val modelState by OnDeviceModel.state.collectAsState()
    val detail by OnDeviceModel.detail.collectAsState()
    val on = state.settings.useOnDeviceModel
    LaunchedEffect(Unit) { OnDeviceModel.refresh() }
    LhCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            CardTitle("On-device AI")
            Switch(
                checked = on,
                onCheckedChange = { checked -> Repo.update { it.copy(settings = it.settings.copy(useOnDeviceModel = checked)) } },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        Hint(
            "Uses Gemini Nano, which runs inside your phone. Your entries are not sent anywhere. " +
                "It writes more personal reflections, notices feelings and topics, and double-checks for safety. " +
                "When it's off or unavailable, the app uses its built-in rules.",
        )
        Hint("Status: ${modelState.label}" + (detail?.let { " ($it)" } ?: ""), if (modelState == OnDeviceModel.State.READY) Palette.TealDeep else Palette.Muted)
        if (on && modelState == OnDeviceModel.State.DOWNLOADABLE) {
            PrimaryButton("Download the model (uses Wi-Fi)", { OnDeviceModel.download(Assistant.scope) })
        }
        if (modelState == OnDeviceModel.State.ERROR || modelState == OnDeviceModel.State.UNAVAILABLE) {
            SecondaryButton("Check again", { Assistant.scope.launch { OnDeviceModel.refresh() } }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun DataCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmErase by rememberSaveable { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val readable = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(Repo.exportJson().toByteArray()) } ?: error("no stream")
        }.isSuccess
        toast(if (ok) "Exported" else "Export failed")
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val chars = pass.toCharArray()
        busy = true
        // Not tied to this screen: the app may lock while the file picker is open, and a backup
        // must still finish.
        Assistant.scope.launch(Dispatchers.Main) {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = Backup.encrypt(Repo.exportJson(), chars)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("no stream")
                }.isSuccess
            }
            chars.fill(' ')
            busy = false
            toast(if (ok) "Backup saved" else "Backup failed")
            message = if (ok) "Backup saved. Keep your passphrase safe: without it the backup can't be opened." else "Backup failed."
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val chars = pass.toCharArray()
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("no stream")
                    Backup.decrypt(bytes, chars)
                }
            }
            chars.fill(' ')
            busy = false
            message = result.fold(
                onSuccess = { json ->
                    runCatching { Repo.restore(json) }.onSuccess { Reminders.scheduleAll(context) }.fold({ "Restored." }, { "That file isn't a LifeHelper backup." })
                },
                onFailure = { if (it is Backup.WrongPassphrase) "Wrong passphrase, or the file is damaged." else "Couldn't read that file." },
            )
        }
    }

    LhCard {
        CardTitle("My data")
        Hint(
            "An encrypted backup protects everything with a passphrase you choose. Save it anywhere, " +
                "for example your Dropbox folder through the file picker. Use it to move to a new phone.",
        )
        OutlinedTextField(
            pass, { pass = it }, Modifier.fillMaxWidth(),
            label = { Text("Backup passphrase (at least ${Backup.MIN_PASSPHRASE} characters)") },
            singleLine = true,
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        if (pass.isNotEmpty()) {
            // A typo here would lock the backup for good, so let it be checked.
            TextButton(onClick = { showPass = !showPass }) { Text(if (showPass) "Hide passphrase" else "Show passphrase", color = Palette.TealDeep) }
        }
        val passOk = pass.length >= Backup.MIN_PASSPHRASE && !busy
        // If the saved data could not be opened there is nothing real to back up.
        val canSave = passOk && Repo.loadError == null
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Save backup", { backup.launch("lifehelper-${LocalDate.now()}.lhb") }, Modifier.weight(1f), enabled = canSave)
            SecondaryButton("Restore", { if (passOk) restore.launch(arrayOf("*/*")) else toast("Enter the backup's passphrase first") }, Modifier.weight(1f))
        }
        if (busy) Hint("Working…", Palette.TealDeep)
        message?.let { Hint(it, Palette.TealDeep) }
        Hint("Restoring replaces everything on this phone with the backup.")
        SecondaryButton("Export a readable copy (not encrypted)", { readable.launch("lifehelper-${LocalDate.now()}.json") }, Modifier.fillMaxWidth())
        Repo.loadError?.let { Hint(it, Palette.Tense) }
        if (confirmErase) {
            Hint(
                "This deletes every entry, practice log and profile detail on this phone. It can't be undone. " +
                    "Sync with your PC is turned off first, so your PC keeps its copy.",
                Palette.Tense,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Erase for good", { SyncManager.turnOff(); Repo.eraseEverything(); Reminders.scheduleAll(context); confirmErase = false }, Modifier.weight(1f))
                SecondaryButton("Keep my data", { confirmErase = false }, Modifier.weight(1f))
            }
        } else {
            SecondaryButton("Erase everything", { confirmErase = true }, Modifier.fillMaxWidth())
        }
    }
}

