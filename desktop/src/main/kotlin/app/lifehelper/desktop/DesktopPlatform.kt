package app.lifehelper.desktop

import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import app.lifehelper.ui.JournalShelf
import app.lifehelper.ui.NotePeek
import app.lifehelper.ui.HealthDaysCard
import app.lifehelper.ui.TimeSpentCard
import app.lifehelper.core.ObsidianLinks
import app.lifehelper.core.JournalLink
import app.lifehelper.core.JournalNotes
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.lifehelper.ui.MePage
import app.lifehelper.ui.Navigation
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.lifehelper.core.Backup
import app.lifehelper.core.ReminderKind
import app.lifehelper.data.Repo
import app.lifehelper.data.SyncManager
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.Platform
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.theme.Palette
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The PC's side of [Platform]. A PC can't call or text, so crisis numbers are shown instead. */
class DesktopPlatform(val ollama: Ollama) : Platform {
    override val deviceName = "PC"

    /** The app's window, as the parent for file dialogs. */
    @Volatile var frame: Frame? = null

    private val _note = MutableStateFlow<String?>(null)
    /** A short message shown at the bottom of the window, like a toast on the phone. */
    val note: StateFlow<String?> = _note.asStateFlow()
    fun clearNote() { _note.value = null }

    override fun countryCode(): String = Locale.getDefault().country.uppercase()

    override val canCall = false
    override fun call(number: String) = copy(number, "Number copied: $number")
    override fun text(number: String) = copy(number, "Number copied: $number")

    /** No share sheet on a PC: copying lets it go into any chat app. */
    override fun share(text: String, title: String) = copy(text, "Copied. Paste it into your chat.")

    override fun copy(text: String, confirmation: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        toast(confirmation)
    }

    override fun toast(text: String) { _note.value = text }

    /** Sends a notification from the tray. Set by the window; until then a reminder shows as a toast. */
    @Volatile var notifier: ((title: String, text: String) -> Unit)? = null

    fun remind(kind: ReminderKind) = notifier?.invoke(kind.title, kind.text) ?: toast(kind.title)

    @Composable override fun RemindersCard() = PcRemindersCard(this)

    /** Home-screen widgets are a phone thing; the PC has its tray icon instead. */
    @Composable override fun WidgetsCard() = Unit
    override val hasWidgets = false
    override val hasNotes = true

    @Composable override fun AiCard() = OllamaCard(ollama)

    @Composable override fun DataCard() {
        PcLockCard()
        PcDataCard(this)
    }

    @Composable override fun NotesCard() = JournalNotesCard(this)

    @Composable override fun TimeCard() = TimeSpentCard(reader = { TimeFeedReader() })
    @Composable override fun HealthCard() = HealthDaysCard(exchange = { HealthExchangeCard() })

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Windows can take a moment to start Obsidian, so it's asked off the window's thread. */
    private fun openInObsidian(link: String) {
        toast("Opening Obsidian…")
        background.launch { if (!Obsidian.open(link)) toast("Couldn't open Obsidian. Is it installed on this PC?") }
    }

    @Composable override fun noteWriter(): ((String) -> Unit)? {
        val folder = Notes.view.collectAsState().value.folder
        val vault by produceState<File?>(null, folder) { value = withContext(Dispatchers.IO) { folder?.let(Obsidian::vaultOf) } }
        val into = vault ?: return null
        return { question -> folder?.let { openInObsidian(Obsidian.newNoteLink(into, it, question, Repo.today())) } }
    }

    @Composable override fun lastNote(): NotePeek? {
        val view by Notes.view.collectAsState()
        LaunchedEffect(view.folder) { Notes.follow() }
        val folder = view.folder ?: return null
        val note = view.latest ?: return null
        return remember(folder, note) { peek(folder, note) }
    }

    @Composable override fun notesOn(day: Long): List<NotePeek> {
        val view by Notes.view.collectAsState()
        val state by Repo.state.collectAsState()
        LaunchedEffect(view.folder) { Notes.readIfStale() }
        val folder = view.folder ?: return emptyList()
        return remember(folder, day, view.readAt, view.saves, state.noteReadings) { Notes.on(day).map { peek(folder, it) } }
    }

    @Composable override fun notesAbout(links: List<JournalLink>): List<NotePeek> {
        val view by Notes.view.collectAsState()
        val state by Repo.state.collectAsState()
        LaunchedEffect(view.folder) { Notes.readIfStale() }
        val folder = view.folder ?: return emptyList()
        return remember(folder, links, view.readAt, view.saves, state.profile.people) {
            val said = Notes.excerpts(links)
            links.mapNotNull { l -> said[l.id]?.let { (note, text) -> peek(folder, note, text) } }
        }
    }

    @Composable override fun journal(): JournalShelf? {
        val view by Notes.view.collectAsState()
        LaunchedEffect(view.folder) { Notes.follow() }
        val folder = view.folder ?: return null
        return remember(folder, view.readAt, view.saves, view.reading, view.problem) {
            JournalShelf(Notes.all(), view.reading, view.problem) { note -> openInObsidian(ObsidianLinks.open(File(folder, note.path).absolutePath)) }
        }
    }

    /** The start of a note, and a way to open the whole of it. */
    private fun peek(folder: File, note: JournalNotes.Note, text: String = JournalNotes.peek(note, max = 400)) = NotePeek(JournalNotes.dayOf(note), text, note.title) {
        openInObsidian(ObsidianLinks.open(File(folder, note.path).absolutePath))
    }

    /** Saves, syncs and closes the app. Set by the window. */
    @Volatile var quit: () -> Unit = {}

    override val hasUpdates = true

    @Composable override fun UpdatesCard() = PcUpdatesCard(this)

    @Composable override fun updatesSummary(): String {
        val v by Updates.view.collectAsState()
        return when {
            !Updates.build.canUpdate -> "Install new builds from GitHub"
            v.available != null -> "Build ${v.available!!.number} is out"
            else -> "Build ${Updates.build.number}"
        }
    }

    /** "New build 95", beside the tabs, only while there is something to install. Opens the Updates page. */
    @Composable override fun UpdateBadge(compact: Boolean) {
        val v by Updates.view.collectAsState()
        val r = v.available ?: return
        val open = { Navigation.request.value = Navigation.Me(MePage.UPDATES) }
        if (compact) {
            Column(
                Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(Palette.TealSoft)
                    .clickable(onClick = open).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("New", color = Palette.TealDeep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("build ${r.number}", color = Palette.TealDeep, fontSize = 11.sp)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(50)).background(Palette.TealSoft)
                    .clickable(onClick = open).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("New build ${r.number}", color = Palette.TealDeep, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                Text("›", color = Palette.TealDeep, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OllamaCard(ollama: Ollama) {
    val state by Repo.state.collectAsState()
    val status by ollama.state.collectAsState()
    val models by ollama.models.collectAsState()
    val model by ollama.model.collectAsState()
    val scope = rememberCoroutineScope()
    val on = state.settings.useOnDeviceModel
    LaunchedEffect(Unit) { ollama.refresh() }
    LhCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            CardTitle("AI on this PC")
            Switch(
                checked = on,
                onCheckedChange = { checked -> Repo.update { it.copy(settings = it.settings.copy(useOnDeviceModel = checked)) } },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        Hint(
            "Uses Ollama, running on this PC. Your entries go only to Ollama on this computer, never online. " +
                "It writes more personal reflections, notices feelings and topics, and double-checks for safety. " +
                "When it's off or Ollama isn't running, the app uses its built-in rules.",
        )
        Hint("Status: ${status.label}" + (model?.takeIf { status == Ollama.State.READY }?.let { ", using $it" } ?: ""), if (status == Ollama.State.READY) Palette.TealDeep else Palette.Muted)
        ollama.gpu?.let { GpuPauseRows(it) }
        if (models.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                models.forEach { m -> SelectChip(m, selected = m == model, onClick = { ollama.choose(m) }) }
            }
        }
        when (status) {
            Ollama.State.NOT_RUNNING -> Hint("Install it from ollama.com and start it, then check again.")
            Ollama.State.NO_MODEL -> Hint("Add one in a terminal, for example: ollama pull llama3.1")
            else -> Unit
        }
        if (status != Ollama.State.READY) {
            SecondaryButton("Check again", { scope.launch { ollama.refresh() } }, Modifier.fillMaxWidth())
        }
    }
}

/** Whether Forge and other programs can pause the AI here, and the pause now, if any. */
@Composable
private fun GpuPauseRows(gpu: GpuPause) {
    val pause by gpu.pause.collectAsState()
    val obey by gpu.obey.collectAsState()
    pause?.let { p ->
        val until = p.until?.let { " until " + java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0).withSecond(0) } ?: ""
        Hint("Paused by ${p.by}$until" + (p.reason?.let { ": $it" } ?: "") + ". The built-in rules are used meanwhile, and the AI carries on by itself after.", Palette.Tense)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Let other programs pause the AI", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            Hint("Forge, for example, while a game or a big job needs the graphics card. It stops the AI's work and frees its memory.")
        }
        Switch(checked = obey, onCheckedChange = { gpu.setObey(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal))
    }
}

/** A native save or open dialog. Null if the person cancels. */
private fun pickFile(parent: Frame?, title: String, save: Boolean, suggested: String? = null): File? {
    val d = FileDialog(parent, title, if (save) FileDialog.SAVE else FileDialog.LOAD)
    suggested?.let { d.file = it }
    d.isVisible = true
    val name = d.file ?: return null
    return File(d.directory, name)
}

@Composable
private fun PcDataCard(platform: DesktopPlatform) {
    val scope = rememberCoroutineScope()
    var confirmErase by rememberSaveable { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun backup() {
        val file = pickFile(platform.frame, "Save backup", save = true, suggested = "lifehelper-${LocalDate.now()}.lhb") ?: return
        val chars = pass.toCharArray()
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { file.writeBytes(Backup.encrypt(Repo.exportJson(), chars)) }.isSuccess }
            chars.fill(' ')
            busy = false
            message = if (ok) "Backup saved. Keep your passphrase safe: without it the backup can't be opened." else "Backup failed."
        }
    }

    fun restore() {
        val file = pickFile(platform.frame, "Restore a backup", save = false) ?: return
        val chars = pass.toCharArray()
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Backup.decrypt(file.readBytes(), chars) } }
            chars.fill(' ')
            busy = false
            message = result.fold(
                onSuccess = { json -> runCatching { Repo.restore(json) }.fold({ "Restored." }, { "That file isn't a LifeHelper backup." }) },
                onFailure = { if (it is Backup.WrongPassphrase) "Wrong passphrase, or the file is damaged." else "Couldn't read that file." },
            )
        }
    }

    fun export() {
        val file = pickFile(platform.frame, "Export a readable copy", save = true, suggested = "lifehelper-${LocalDate.now()}.json") ?: return
        val ok = runCatching { file.writeText(Repo.exportJson()) }.isSuccess
        platform.toast(if (ok) "Exported" else "Export failed")
    }

    LhCard {
        CardTitle("My data")
        Hint(
            "Saved on this PC in your Windows account's own encryption. An encrypted backup protects " +
                "everything with a passphrase you choose, and opens on the phone too.",
        )
        OutlinedTextField(
            pass, { pass = it }, Modifier.fillMaxWidth(),
            label = { Text("Backup passphrase (at least ${Backup.MIN_PASSPHRASE} characters)") },
            singleLine = true,
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        if (pass.isNotEmpty()) {
            TextButton(onClick = { showPass = !showPass }) { Text(if (showPass) "Hide passphrase" else "Show passphrase", color = Palette.TealDeep) }
        }
        val passOk = pass.length >= Backup.MIN_PASSPHRASE && !busy
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Save backup", ::backup, Modifier.weight(1f), enabled = passOk && Repo.loadError == null)
            SecondaryButton("Restore", { if (passOk) restore() else platform.toast("Enter the backup's passphrase first") }, Modifier.weight(1f))
        }
        if (busy) Hint("Working…", Palette.TealDeep)
        message?.let { Hint(it, Palette.TealDeep) }
        Hint("Restoring replaces everything on this PC with the backup.")
        SecondaryButton("Export a readable copy (not encrypted)", ::export, Modifier.fillMaxWidth())
        Repo.loadError?.let { Hint(it, Palette.Tense) }
        if (confirmErase) {
            Hint(
                "This deletes every entry, practice log and profile detail on this PC. It can't be undone. " +
                    "Sync with your phone is turned off first, so your phone keeps its copy.",
                Palette.Tense,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Erase for good", { SyncManager.turnOff(); Repo.eraseEverything(); confirmErase = false }, Modifier.weight(1f))
                SecondaryButton("Keep my data", { confirmErase = false }, Modifier.weight(1f))
            }
        } else {
            SecondaryButton("Erase everything", { confirmErase = true }, Modifier.fillMaxWidth())
        }
    }
}
