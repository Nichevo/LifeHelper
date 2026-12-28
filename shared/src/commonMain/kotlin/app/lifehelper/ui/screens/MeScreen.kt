package app.lifehelper.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ai.Assistant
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
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.ConnectionWebCard
import app.lifehelper.ui.ReadingCards
import app.lifehelper.ui.ProfilesOverview
import app.lifehelper.ui.LensPage
import app.lifehelper.ui.TogetherCards
import app.lifehelper.ui.MePage
import app.lifehelper.ui.Tab
import app.lifehelper.ui.PatternsTab
import app.lifehelper.ui.FeelingsWeekTab
import app.lifehelper.core.Journal
import app.lifehelper.ui.PlatformBackHandler
import app.lifehelper.ui.ScrollPane
import app.lifehelper.ui.ReadableWidth
import app.lifehelper.ui.CardFlow
import app.lifehelper.ui.PageFlowWidth
import app.lifehelper.ui.isVeryWide
import app.lifehelper.ui.thisDevice
import app.lifehelper.ui.tappable
import app.lifehelper.ui.RowGroup
import app.lifehelper.ui.PageRow
import app.lifehelper.ui.GroupHeading
import app.lifehelper.ui.BackLink
import app.lifehelper.core.JournalState
import app.lifehelper.core.Lens
import app.lifehelper.core.Reading
import app.lifehelper.core.Wording
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import app.lifehelper.ui.ChangesCards
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.isWide
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LocalPlatform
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

/**
 * The Insights tab (what the app has noticed: the week, patterns, reading, profiles, the web) and
 * the Me tab (what you tell it, and the settings). Both are a short list of pages; unfolded or on
 * a PC the list stays on the left with the open page beside it.
 */
@Composable
fun MeScreen(padding: PaddingValues, onOpenPractice: (String) -> Unit, section: Tab = Tab.ME) {
    val state by Repo.state.collectAsState()
    val insights = section == Tab.INSIGHTS
    val page by (if (insights) Navigation.insightsPage else Navigation.mePage).collectAsState()
    val lens by Navigation.meLens.collectAsState()
    val home = if (insights) MePage.INSIGHTS else MePage.HOME
    val wide = isWide()
    // Unfolded or on a PC the list stays on the left, so there is always a page open beside it.
    val shown = when {
        !wide -> page
        page == home -> if (insights) MePage.WEEK else MePage.FOCUS
        page == MePage.SETTINGS -> MePage.REMINDERS
        else -> page
    }
    val lensHere = if (insights) lens else null
    // Movable, so text being typed survives folding and unfolding.
    val body = rememberMovable { MePageBody(shown, lensHere, onOpenPractice) }
    val scroll = key(shown, lensHere) { rememberScrollState() }
    val list: @Composable (MePage?, Boolean) -> Unit = { selected, isWide ->
        if (insights) InsightsList(state, selected, isWide) else MeList(state, selected, isWide)
    }
    if (wide) {
        PlatformBackHandler(enabled = lensHere != null || shown == MePage.TOGETHER) { goBack(shown, lensHere) }
        Row(Modifier.fillMaxSize().padding(padding)) {
            ScrollPane(
                Modifier.width(if (isVeryWide()) 320.dp else 280.dp).fillMaxHeight().background(Palette.Card.copy(alpha = 0.45f)),
                padding = PaddingValues(20.dp),
                spacing = 8.dp,
            ) {
                if (insights) ScreenTitle("Insights", "What the app has noticed") else ScreenTitle("Me", "Stays on ${thisDevice()}")
                list(if (shown == MePage.TOGETHER) MePage.PROFILES else shown, true)
            }
            // On a big PC window the page's cards sit side by side instead of leaving half the
            // window empty. The connection web is one big picture, so it just takes the room.
            val flows = isVeryWide() && shown != MePage.WEB
            ScrollPane(
                Modifier.weight(1f).fillMaxHeight(),
                state = scroll,
                padding = PaddingValues(24.dp),
                maxWidth = when {
                    shown == MePage.WEB -> if (isVeryWide()) 1600.dp else 1000.dp
                    flows -> PageFlowWidth
                    else -> ReadableWidth
                },
            ) { if (flows) CardFlow { body() } else body() }
        }
        return
    }
    PlatformBackHandler(enabled = page != home || lensHere != null) { goBack(page, lensHere) }
    ScrollPane(Modifier.fillMaxSize().padding(padding), state = scroll, padding = PaddingValues(20.dp), center = true) {
        if (page == home) {
            if (insights) {
                ScreenTitle("Insights", "What the app has noticed from your entries")
                ReadingSummary(state)
            } else {
                ScreenTitle("Me", "Everything here stays on ${thisDevice()}. You can change any of it.")
            }
            list(null, false)
        } else {
            val up = if (lensHere != null) MePage.PROFILES else page.parent
            BackLink(up.title) { goBack(page, lensHere) }
            body()
        }
    }
}

private fun goBack(page: MePage, lens: Lens?) {
    if (lens != null) Navigation.openMe(MePage.PROFILES) else Navigation.openMe(page.parent)
}

/** What one Me page holds. Each is short on its own; together they used to be one long scroll. */
@Composable
internal fun MePageBody(page: MePage, lens: Lens?, onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val platform = LocalPlatform.current
    when (page) {
        MePage.READING -> {
            ScreenTitle("Reading", "WHAT YOUR ENTRIES SAY")
            ReadingCards(state)
        }
        MePage.HOME, MePage.INSIGHTS, MePage.WEEK -> {
            ScreenTitle("This week", "LAST 7 DAYS")
            WeekReview(state, Repo.today(), onOpenPractice)
        }
        MePage.ENTRIES -> EntriesList(state)
        MePage.PATTERNS -> {
            ScreenTitle("Patterns", "WHAT GOES WITH BETTER AND WORSE DAYS")
            PatternsTab(state)
        }
        MePage.FEELINGS -> {
            ScreenTitle("Feelings this week")
            FeelingsWeekTab(state)
        }
        MePage.PROFILES -> if (lens == null) ProfilesOverview(state) else LensPage(lens, state)
        MePage.TOGETHER -> {
            ScreenTitle("You, taken together", "ALL YOUR PROFILES")
            TogetherCards(state)
        }
        MePage.WEB -> ConnectionWebCard(onOpenPractice, tall = isWide())
        MePage.CHANGES -> ChangesCards(state)
        MePage.FOCUS -> {
            ScreenTitle("Focus and progress")
            FocusCard()
            ProgressCard()
        }
        MePage.KNOW -> {
            ScreenTitle("What I know about me")
            FactsCard()
            LifestyleCard()
        }
        MePage.PEOPLE -> PeopleCard()
        MePage.NOTES -> platform.NotesCard()
        MePage.TIME -> platform.TimeCard()
        MePage.HEALTH -> platform.HealthCard()
        MePage.SETTINGS -> SettingsList(state, selected = null)
        MePage.REMINDERS -> platform.RemindersCard()
        MePage.WIDGETS -> platform.WidgetsCard()
        MePage.AI -> platform.AiCard()
        MePage.SYNC -> SyncCard()
        MePage.DATA -> platform.DataCard()
        MePage.TOPICS -> AreasCard()
        MePage.UPDATES -> platform.UpdatesCard()
    }
}

/** The top of Me on the folded phone: the first line of your reading, which opens the rest. */
@Composable
private fun ReadingSummary(state: JournalState) {
    val today = Repo.today()
    val first = remember(state, today) { Reading.build(state, Repo.byId, today).firstOrNull() }
    LhCard(Modifier.tappable { Navigation.openMe(MePage.READING) }, dark = true) {
        Hint(first?.title ?: "Your reading", Palette.NightMuted)
        CardTitle(first?.text ?: "Fills in after a few days of check-ins.", Palette.NightText)
        Hint("Open your reading ›", Palette.Mint)
    }
}

/** The list of Insights pages, each with a line saying what's inside. */
@Composable
private fun InsightsList(state: JournalState, selected: MePage?, wide: Boolean) {
    // Asked for rather than opened, so a big window can show the map for the connection web.
    val open = { p: MePage -> Navigation.request.value = Navigation.Me(p) }
    val today = Repo.today()
    GroupHeading("This week")
    RowGroup {
        PageRow("This week", "${Journal.daysCheckedInThisWeek(state, today)} of 7 days checked in · weekly review", selected == MePage.WEEK, first = true) { open(MePage.WEEK) }
        PageRow("Your entries", "${state.entries.size} saved", selected == MePage.ENTRIES) { open(MePage.ENTRIES) }
        PageRow("Patterns", "What goes with better and worse days", selected == MePage.PATTERNS) { open(MePage.PATTERNS) }
        PageRow("Feelings this week", "Your check-ins by time of day", selected == MePage.FEELINGS) { open(MePage.FEELINGS) }
    }
    GroupHeading("Understanding")
    RowGroup {
        if (wide) PageRow("Reading", "What your entries say", selected == MePage.READING, first = true) { open(MePage.READING) }
        PageRow("Profiles", profilesHint(state), selected == MePage.PROFILES, first = !wide) { open(MePage.PROFILES) }
        PageRow("Connection web", "People, needs and topics, and how they link", selected == MePage.WEB) { open(MePage.WEB) }
        PageRow("How you've changed", "The long view since your first day", selected == MePage.CHANGES) { open(MePage.CHANGES) }
    }
}

/** The list of Me pages, each with a line saying what's inside. */
@Composable
private fun MeList(state: JournalState, selected: MePage?, wide: Boolean) {
    val platform = LocalPlatform.current
    val open = { p: MePage -> Navigation.openMe(p) }
    GroupHeading("About me")
    RowGroup {
        val focus = state.profile.focus
        PageRow(
            "Focus and progress",
            if (focus.isEmpty()) "Pick what you're working on" else "Working on: " + focus.joinToString(", ") { Wording.midSentence(it.label) },
            selected == MePage.FOCUS, first = true,
        ) { open(MePage.FOCUS) }
        val facts = state.profile.activeFacts()
        val fresh = facts.count { it.status == FactStatus.NEW }
        PageRow(
            "What I know about me",
            "${facts.size} thing${if (facts.size == 1) "" else "s"}" + (if (fresh > 0) " · $fresh new to check" else "") + " · lifestyle",
            selected == MePage.KNOW,
        ) { open(MePage.KNOW) }
        val people = state.profile.people.size
        PageRow("People in my life", if (people == 0) "Add the people you talk about" else "$people saved", selected == MePage.PEOPLE) { open(MePage.PEOPLE) }
        if (platform.hasNotes) PageRow("Journal notes", "Links from your own notes on ${thisDevice()}", selected == MePage.NOTES) { open(MePage.NOTES) }
        val timeDays = state.timeDays.size
        PageRow("Time from LifeData", if (timeDays == 0) "How you spent your days, from your location app" else "$timeDays days so far", selected == MePage.TIME) { open(MePage.TIME) }
        val healthDays = state.healthDays.size
        PageRow(
            "Body stress from HealthDashboard",
            if (healthDays == 0) "Your ring's stress signs by day, and your mood back" else "$healthDays days so far",
            selected == MePage.HEALTH,
        ) { open(MePage.HEALTH) }
    }
    if (wide) {
        GroupHeading("Settings")
        SettingsRows(state, selected)
    } else {
        Spacer(Modifier.height(6.dp))
        RowGroup {
            PageRow("Settings", "Reminders, sync, AI and your data · ${syncStatus()}", first = true) { open(MePage.SETTINGS) }
        }
    }
}

/** Me > Settings on the folded phone. */
@Composable
private fun SettingsList(state: JournalState, selected: MePage?) {
    ScreenTitle("Settings")
    SettingsRows(state, selected)
}

@Composable
private fun SettingsRows(state: JournalState, selected: MePage?) {
    val platform = LocalPlatform.current
    val pc = platform.deviceName == "PC"
    val open = { p: MePage -> Navigation.openMe(p) }
    RowGroup {
        PageRow("Check-in reminders", if (pc) "Notifications from the tray" else "When to nudge you to check in", selected == MePage.REMINDERS, first = true) { open(MePage.REMINDERS) }
        if (platform.hasWidgets) PageRow("Home-screen widgets", "What the widgets show, and privacy", selected == MePage.WIDGETS) { open(MePage.WIDGETS) }
        PageRow(if (pc) "AI on this PC" else "On-device AI", if (pc) "Ollama, or the built-in rules" else "Gemini Nano, or the built-in rules", selected == MePage.AI) { open(MePage.AI) }
        PageRow("Sync with my ${if (pc) "phone" else "PC"}", syncStatus(), selected == MePage.SYNC) { open(MePage.SYNC) }
        PageRow("My data", if (pc) "PIN lock, backup and restore" else "Backup, restore and delete", selected == MePage.DATA) { open(MePage.DATA) }
        if (platform.hasUpdates) PageRow("Updates", platform.updatesSummary(), selected == MePage.UPDATES) { open(MePage.UPDATES) }
    }
    GroupHeading("Questions")
    RowGroup {
        val off = state.profile.areasOff.size
        val total = ProfileArea.entries.size
        PageRow("Quick question topics", "${total - off} of $total on", selected == MePage.TOPICS, first = true) { open(MePage.TOPICS) }
    }
}

@Composable
private fun syncStatus(): String {
    val setup by SyncManager.setup.collectAsState()
    val s = setup
    return when {
        s == null -> "Sync off"
        !s.connected -> "Sync waiting for the Dropbox code"
        else -> s.lastSyncAt?.let { "Synced ${syncWhenText(it)}" } ?: "Not synced yet"
    }
}

@Composable
private fun profilesHint(state: JournalState): String {
    val shown = Lens.entries.count { it !in state.profile.lensesOff }
    return "$shown ways of looking at yourself"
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
        Hint("Names are optional and stay on your own devices. They show up in the Today check-in.")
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
