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

private val roleLabels = listOf(
    PersonRole.PARTNER to "Partner",
    PersonRole.FAMILY to "Family",
    PersonRole.FRIEND to "Friend",
    PersonRole.WORK to "Work",
)

@Composable
fun MeScreen(padding: PaddingValues, onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val tab by Navigation.meTab.collectAsState()
    val toggle: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectChip("Reading", tab == 0, { Navigation.meTab.value = 0 }, Modifier.weight(1f), sidePadding = 4.dp)
            SelectChip("Profiles", tab == 1, { Navigation.meTab.value = 1 }, Modifier.weight(1f), sidePadding = 4.dp)
            SelectChip("Details", tab == 2, { Navigation.meTab.value = 2 }, Modifier.weight(1f), sidePadding = 4.dp)
        }
    }
    // Movable, so text being typed survives folding and unfolding.
    val body = rememberMovable {
        when (tab) {
            0 -> ReadingCards(state)
            1 -> {
                LeanCards(state)
                ChangesCards(state)
            }
            else -> MeCards()
        }
    }
    val web = rememberMovable { ConnectionWebCard(onOpenPractice, tall = isWide()) }
    if (isWide()) {
        Row(Modifier.fillMaxSize().padding(padding).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ScreenTitle("Me", "Everything here stays on this phone. You can change any of it.")
                web()
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                toggle()
                body()
            }
        }
        return
    }
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("Me", "Everything here stays on this phone. You can change any of it.")
        toggle()
        body()
        if (tab == 0) web()
    }
}

@Composable
private fun MeCards() {
    run {
        FocusCard()
        ProgressCard()
        FactsCard()
        PeopleCard()
        LifestyleCard()
        AreasCard()
        RemindersCard()
        WidgetsCard()
        AiCard()
        SyncCard()
        DataCard()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusCard() {
    val state by Repo.state.collectAsState()
    val focus = state.profile.focus
    LhCard {
        CardTitle("What I'm working on")
        Hint("Prompts lean towards these. Pick as many as you like.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FocusArea.entries.forEach { f ->
                val on = f in focus
                SelectChip(f.label, on, {
                    Repo.update { ProfileLogic.setFocus(it, if (on) focus - f else focus + f) }
                })
            }
        }
    }
}

@Composable
private fun ProgressCard() {
    val state by Repo.state.collectAsState()
    val progress = ProfileLogic.areaProgress(state, Repo.library)
    LhCard {
        CardTitle("My profile so far")
        Hint("Fills in as you answer the daily quick question.")
        progress.entries.filter { !it.key.lifestyle }.sortedBy { it.key.ordinal }.forEach { (area, counts) ->
            val (done, total) = counts
            val off = area in state.profile.areasOff
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ProfileLogic.areaLabel(area), color = if (off) Palette.Muted else Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Hint(if (off) "off" else "$done of $total")
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(Palette.Line, RoundedCornerShape(4.dp))) {
                    val fraction = if (total == 0) 0f else done.toFloat() / total
                    if (fraction > 0f) {
                        Box(Modifier.fillMaxWidth(fraction).height(8.dp).background(Palette.Teal, RoundedCornerShape(4.dp)))
                    }
                }
            }
        }
        CardTitle("Deeper prompts")
        Hint("Each area opens deeper prompts as you answer more there.")
        Track.entries.forEach { t ->
            val level = Variety.maxDepth(state, Repo.byId)[t] ?: 1
            val next = Variety.toNextLevel(state, Repo.byId, t)
            Hint("${trackLabel(t)}: level $level of 3" + (next?.let { " · $it more to the next" } ?: ""))
        }
    }
}

private const val FACTS_SHOWN = 8

@Composable
private fun FactsCard() {
    val state by Repo.state.collectAsState()
    val facts = state.profile.activeFacts().filter { it.area?.lifestyle != true }.sortedWith(compareBy<ProfileFact> { it.status != FactStatus.NEW }.thenByDescending { it.day })
    var adding by rememberSaveable { mutableStateOf(false) }
    var newText by rememberSaveable { mutableStateOf("") }
    LhCard {
        CardTitle("What I know about me")
        Hint("From your answers and your own notes. Confirm, edit or remove anything.")
        if (facts.isEmpty()) Hint("Nothing yet. Answer a quick question on Today to start.")
        // How often the app's quiet guess before each two-way question was right. The misses teach it the most.
        val tally = remember(state) { Scenes.tally(Scenes.guesses(state, Repo.byId)) }
        if (tally.total > 0) {
            Hint(
                "Before you answer a two-way question, I quietly guess what you'll pick. So far: ${tally.right} right, ${tally.close} half right, " +
                    "${tally.wrong} wrong. The wrong ones teach me the most.",
                Palette.TealDeep,
            )
        }
        // Every quick answer adds a line, so older ones open on request.
        var all by rememberSaveable { mutableStateOf(false) }
        (if (all) facts else facts.take(FACTS_SHOWN)).forEach { key(it.id) { FactRow(it) } }
        if (facts.size > FACTS_SHOWN) {
            TextButton(onClick = { all = !all }) { Text(if (all) "Show fewer" else "Show all ${facts.size}", color = Palette.TealDeep) }
        }
        if (adding) {
            OutlinedTextField(newText, { newText = it }, Modifier.fillMaxWidth(), label = { Text("Something true about me") })
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Add", {
                    val text = newText.trim()
                    Repo.update { s ->
                        val fact = ProfileFact(
                            id = "you:" + UUID.randomUUID(), text = text, source = FactSource.YOU,
                            day = Repo.today(), status = FactStatus.CONFIRMED,
                        )
                        s.copy(profile = s.profile.copy(facts = s.profile.facts + fact))
                    }
                    newText = ""
                    adding = false
                }, Modifier.weight(1f), enabled = newText.isNotBlank())
                SecondaryButton("Cancel", { adding = false; newText = "" }, Modifier.weight(1f))
            }
        } else {
            SecondaryButton("Add my own", { adding = true })
        }
        ImportAnswers()
    }
}

/** Paste answers and conclusions from another app. Only what's pasted is read, and it stays on the phone. */
@Composable
private fun ImportAnswers() {
    var open by rememberSaveable { mutableStateOf(false) }
    var pasted by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    if (!open) {
        TextButton(onClick = { open = true; result = null }) { Text("Bring in answers from another app", color = Palette.TealDeep) }
        result?.let { Hint(it, Palette.TealDeep) }
        return
    }
    Hint("Paste one per line: \"answer | date | area | question | your answer\" or \"learned | area | what it concluded\". Conclusions come in as things to check.")
    OutlinedTextField(pasted, { pasted = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp), label = { Text("Paste here") })
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Bring in", {
            var r: app.lifehelper.core.AnswerImport.Result? = null
            Repo.update { s -> app.lifehelper.core.AnswerImport.apply(s, pasted, Repo.today()).also { r = it.second }.first }
            result = r?.let {
                "Added ${it.answers} answer${if (it.answers == 1) "" else "s"} and ${it.learned} thing${if (it.learned == 1) "" else "s"} to check" +
                    (if (it.alreadyThere > 0) ", ${it.alreadyThere} already here" else "") +
                    (if (it.skipped > 0) ", ${it.skipped} line${if (it.skipped == 1) "" else "s"} not understood" else "") + "."
            }
            pasted = ""
            open = false
        }, Modifier.weight(1f), enabled = pasted.isNotBlank())
        SecondaryButton("Cancel", { open = false; pasted = "" }, Modifier.weight(1f))
    }
}

@Composable
private fun FactRow(f: ProfileFact) {
    var editing by rememberSaveable(f.id) { mutableStateOf(false) }
    var text by rememberSaveable(f.id) { mutableStateOf(f.text) }
    Column(
        Modifier.fillMaxWidth().background(if (f.status == FactStatus.NEW) Palette.TealSoft else Palette.Ground, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (editing) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Save", {
                    Repo.update { ProfileLogic.editFact(it, f.id, text.trim()) }
                    editing = false
                }, Modifier.weight(1f), enabled = text.isNotBlank())
                SecondaryButton("Cancel", { editing = false; text = f.text }, Modifier.weight(1f))
            }
        } else {
            Text(f.text, color = Palette.Ink, fontSize = 14.sp)
            val source = when (f.source) {
                FactSource.QUICK_QUESTION -> "from a quick question"
                FactSource.PATTERN -> if (f.id.startsWith("pattern:setting:")) "noticed from your quick answers in different settings" else "noticed from your entries"
                FactSource.YOU -> "added by you"
                FactSource.IMPORTED -> if (f.status == FactStatus.NEW) "what another app concluded" else "your answer in another app"
            }
            Hint(if (f.status == FactStatus.NEW) "New · $source. Does this fit?" else source)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f.status == FactStatus.NEW) {
                    SecondaryButton("Yes", { Repo.update { ProfileLogic.setFactStatus(it, f.id, FactStatus.CONFIRMED) } }, Modifier.weight(1f))
                }
                SecondaryButton("Edit", { editing = true }, Modifier.weight(1f))
                SecondaryButton("Remove", { Repo.update { ProfileLogic.setFactStatus(it, f.id, FactStatus.REMOVED) } }, Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeopleCard() {
    val state by Repo.state.collectAsState()
    var name by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf(PersonRole.FRIEND) }
    LhCard {
        CardTitle("People in my life")
        Hint("Names are optional and only used on this phone. They show up in the Today check-in.")
        state.profile.people.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Palette.Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Hint(ProfileLogic.categoryOf(p))
                }
                SecondaryButton("Remove", { Repo.update { ProfileLogic.removePerson(it, p.id) } })
            }
        }
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name or nickname") }, singleLine = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            roleLabels.forEach { (r, label) -> SelectChip(label, role == r, { role = r }) }
        }
        PrimaryButton("Add person", {
            val person = Person(UUID.randomUUID().toString(), name.trim(), role)
            Repo.update { ProfileLogic.addPerson(it, person) }
            name = ""
        }, enabled = name.isNotBlank())
    }
}

@Composable
private fun AreasCard() {
    val state by Repo.state.collectAsState()
    LhCard {
        CardTitle("Quick question topics")
        Hint("Turn off any topic you'd rather not be asked about.")
        ProfileArea.entries.forEach { area ->
            val on = area !in state.profile.areasOff
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(ProfileLogic.areaLabel(area), color = Palette.Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = on,
                    onCheckedChange = { checked -> Repo.update { ProfileLogic.setAreaOff(it, area, !checked) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
                )
            }
        }
    }
}

@Composable
private fun AiCard() {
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
private fun DataCard() {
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

private fun trackLabel(t: Track): String = when (t) {
    Track.RELATIONSHIPS -> "Relationships"
    Track.STRESS -> "Stress"
    Track.SELF -> "Me"
    Track.NEURODIVERSITY -> "How my brain works"
}

/** "Your lifestyle so far": what the casual questions have built up. Anything can be removed. */
@Composable
private fun LifestyleCard() {
    val state by Repo.state.collectAsState()
    val summary = ProfileLogic.lifestyleSummary(state)
    val total = Repo.library.count { it.type == ItemType.QUICK_QUESTION && it.area?.lifestyle == true }
    val answered = state.profile.answers.count { it.area.lifestyle }
    LhCard {
        CardTitle("My lifestyle so far")
        Hint("From the daily 'just for fun' question: $answered of $total answered. Tap a line to remove it.")
        if (summary.isEmpty()) Hint("Nothing yet. There's a this-or-that question on Today each day.")
        summary.forEach { (area, facts) ->
            Text(ProfileLogic.areaLabel(area), color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            facts.forEach { f ->
                Text(
                    f.text, color = Palette.Muted, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clickable { Repo.update { ProfileLogic.setFactStatus(it, f.id, FactStatus.REMOVED) } }.padding(vertical = 2.dp),
                )
            }
        }
    }
}
