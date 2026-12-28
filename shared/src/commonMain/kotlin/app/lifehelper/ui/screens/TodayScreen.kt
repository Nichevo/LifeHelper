package app.lifehelper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import app.lifehelper.ui.clueLine
import app.lifehelper.ui.nudgedToday
import app.lifehelper.ui.QuickQuestionBody
import app.lifehelper.ui.todaysClues
import app.lifehelper.core.Connections
import app.lifehelper.core.Wording
import app.lifehelper.core.QuickStack
import app.lifehelper.core.Scenes
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import app.lifehelper.core.Entry
import app.lifehelper.core.Feelings
import app.lifehelper.core.ItemType
import app.lifehelper.core.PartnerQuestions
import app.lifehelper.core.Journal
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.Matcher
import app.lifehelper.core.Format
import app.lifehelper.core.Variety
import app.lifehelper.ui.Navigation
import kotlin.random.Random
import app.lifehelper.core.PersonRole
import app.lifehelper.core.ProfileLogic
import app.lifehelper.core.Reflections
import app.lifehelper.core.Safety
import app.lifehelper.core.Scored
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Choices
import app.lifehelper.ui.FeelingCheckInCard
import app.lifehelper.ui.FeelingPanel
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.LocalQuestionPanel
import app.lifehelper.ui.QuestionText
import app.lifehelper.ui.fieldColors
import app.lifehelper.ui.rememberOpenCheckIn
import app.lifehelper.ui.surfaceAccent
import app.lifehelper.ui.ScaledQuestionBody
import app.lifehelper.core.Lenses
import app.lifehelper.core.Memory
import app.lifehelper.ui.Hint
import app.lifehelper.ui.TagsView
import app.lifehelper.ui.TodayLearnCard
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SafetyDialog
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.rememberMovable
import app.lifehelper.ui.theme.Palette
import app.lifehelper.ui.ScrollPane
import app.lifehelper.ui.isVeryWide
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

private val roles = listOf(
    PersonRole.PARTNER to "Partner",
    PersonRole.FAMILY to "Family",
    PersonRole.FRIEND to "Friend",
    PersonRole.WORK to "Work",
    PersonRole.SELF to "Me",
)

/** A follow-up answer being written: which entry it's for, the chip picked and the note. */
private data class FollowUpDraft(val entryId: String? = null, val picked: String? = null, val text: String = "") {
    companion object {
        val Saver = listSaver<FollowUpDraft, String?>(
            save = { listOf(it.entryId, it.picked, it.text) },
            restore = { FollowUpDraft(it[0], it[1], it[2] ?: "") },
        )
    }
}

/** Who is on your mind: a saved person, or just a role. */
private data class Who(val role: PersonRole, val name: String?)

@Composable
fun TodayScreen(wide: Boolean, padding: PaddingValues, onOpenPractice: (String) -> Unit, onPanic: () -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    // Rechecked each minute so end-of-day prompts appear once the afternoon starts.
    val hour by produceState(Repo.hour()) {
        while (true) {
            delay(60_000)
            value = Repo.hour()
        }
    }
    val todays = Journal.entriesForDay(state, today).filter { it.followUpOf == null }.sortedBy { it.createdAt }
    val latest = todays.lastOrNull()

    // Mood and stress saved with an answer come from the latest check-in on the feeling grid.
    val lastCheck = Feelings.latestToday(state, today)
    val mood = lastCheck?.mood ?: Journal.moodToday(state, today) ?: 3
    val stress = lastCheck?.stress ?: latest?.stress ?: 3
    // Without a check-in those are only stand-ins, and shouldn't show up in averages.
    val moodKnown = Journal.moodToday(state, today) != null
    val stressKnown = lastCheck != null || latest?.stressKnown == true
    var whoRole by rememberSaveable { mutableStateOf<PersonRole?>(null) }
    var whoName by rememberSaveable { mutableStateOf<String?>(null) }
    var skips by rememberSaveable { mutableIntStateOf(0) }
    var answer by rememberSaveable { mutableStateOf("") }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }

    val preferred by Navigation.preferredPrompt.collectAsState()
    val ranked = remember(state.shown, state.entries.size, stress, whoRole, state.profile.focus, preferred, hour) {
        // Seeded by the day so the app and the Today widget suggest the same prompt.
        val fitting = Matcher(Random(today)).rank(Repo.library, Journal.matchContext(state, Repo.library, today, stress, whoRole, hour))
        // A prompt tapped on the widget opens even if the time of day has moved on since it was drawn.
        val tapped = preferred?.takeIf { id -> fitting.none { it.item.id == id } }?.let { Repo.byId[it] }
            ?.let { Scored(it, 0.0, emptyList()) }
        (listOfNotNull(tapped) + fitting)
            .filter { s -> todays.none { it.promptId == s.item.id } }
            .sortedByDescending { it.item.id == preferred }
    }
    // Once you start answering, the prompt stays put even if a new check-in changes the ranking.
    var pinned by rememberSaveable { mutableStateOf<String?>(null) }
    val current = pinned?.let { id ->
        ranked.firstOrNull { it.item.id == id }
            // Keep a half-written answer's prompt even if the hour changes underneath it.
            ?: Repo.byId[id]?.takeIf { item -> todays.none { it.promptId == id } }?.let { Scored(it, 0.0, emptyList()) }
    } ?: ranked.getOrNull(skips % ranked.size.coerceAtLeast(1))
    val variant = current?.let { Variety.wordingIndex(state, it.item) } ?: 0
    val quick = remember(state, today) { QuickStack.build(state, Repo.library, Repo.byId, today) }
    // After the day's set, more can follow one after another until you stop.
    var chaining by rememberSaveable { mutableStateOf(false) }
    val people = state.profile.people.map { Who(it.role, it.name) }

    fun save() {
        val item = current?.item ?: return
        val entry = Entry(
            id = UUID.randomUUID().toString(),
            day = today,
            createdAt = System.currentTimeMillis(),
            promptId = item.id,
            mood = mood,
            stress = stress,
            personRole = whoRole,
            personName = whoName,
            choice = choice,
            text = answer.trim(),
            reflection = Reflections.forEntry(item, choice, answer, Memory.recall(state, Repo.byId, item, today)),
            variant = variant,
            moodKnown = moodKnown,
            stressKnown = stressKnown,
        )
        Repo.update { Journal.addEntry(it, entry) }
        safety = Safety.check(listOfNotNull(entry.text, entry.choice).joinToString(" "))
        Assistant.afterSave(entry.id, safety)
        answer = ""
        choice = null
        pinned = null
        skips = 0
        Navigation.preferredPrompt.value = null
    }

    val header: @Composable () -> Unit = {
        ScreenTitle("Today", LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
        Repo.loadError?.let { Hint(it, Palette.Tense) }
        Journal.currentIntention(state, today)?.let { intention ->
            LhCard(dark = true) {
                Hint("This week's intention", Palette.NightMuted)
                CardTitle(intention, Palette.NightText)
            }
        }
    }
    val openCheckIn = rememberOpenCheckIn()
    val unpack = { id: String -> onOpenPractice("tool:unpack:$id") }
    // Movable, so a half-moved slider or half-written note survives folding and unfolding.
    val feelings = rememberMovable { FeelingCheckInCard(state, today, openCheckIn, onPanic = onPanic, onUnpack = unpack) }
    val stressNow: @Composable () -> Unit = {
        SecondaryButton("Stressed right now? 2-minute reset", { onOpenPractice("slow-breathing") }, Modifier.fillMaxWidth())
        PinnedToolsRow()
    }
    // The written question is a box you open. A question tapped on the widget opens it straight away.
    var writeOpen by rememberSaveable { mutableStateOf(false) }
    // Held up here, above the folded/unfolded split, so a half-written follow-up survives folding.
    var followUpDraft by rememberSaveable(stateSaver = FollowUpDraft.Saver) { mutableStateOf(FollowUpDraft()) }
    val widgetAsked = preferred != null && todays.none { it.promptId == preferred }
    val writing = current != null && (writeOpen || widgetAsked)
    var showReflection by rememberSaveable { mutableStateOf(false) }
    // The profile-building questions, one at a time.
    val slotBody: @Composable (QuickStack.Slot) -> Unit = { slot ->
        when (slot) {
            is QuickStack.Slot.FollowUp -> FollowUpBody(slot.original, slot.item, today, mood, stress, moodKnown, stressKnown, followUpDraft, { followUpDraft = it }, { safety = it })
            is QuickStack.Slot.AboutYou -> QuickQuestionBody(slot.item, today)
            is QuickStack.Slot.JustForFun -> LifestyleBody(slot.item, today)
            is QuickStack.Slot.Worry -> app.lifehelper.ui.WorryQuestionBody(slot.question, today) { safety = it }
        }
    }
    val questions = rememberMovable { TodaysQuestionsCard(state, quick, today, chaining, onChain = { chaining = it }, slotBody) }
    val write = rememberMovable {
        WriteAboutItBox(
            item = current?.item,
            variant = variant,
            reasons = current?.reasons ?: emptyList(),
            open = writing,
            hasDraft = answer.isNotBlank() || choice != null,
            onOpen = { o ->
                writeOpen = o
                if (!o) {
                    // Closing keeps a draft, with its question, for later.
                    if (answer.isBlank() && choice == null) pinned = null
                    Navigation.preferredPrompt.value = null
                }
            },
            answered = todays.size,
            onReadReflection = { showReflection = !showReflection },
            who = whoRole?.let { Who(it, whoName) },
            people = people,
            onWho = { w -> whoRole = w?.role; whoName = w?.name; skips = 0 },
            answer = answer, onAnswer = { a -> answer = a; pinned = current?.item?.id },
            choice = choice, onChoice = { c -> choice = c; pinned = current?.item?.id },
            onSave = { save(); writeOpen = false; showReflection = true },
            onAnother = { skips++; choice = null; pinned = null },
        )
        if (showReflection && latest != null && !writing) ReflectionCard(latest, onOpenPractice)
    }

    if (wide && isVeryWide()) {
        // A big PC window: the desk, with the whole of Today in view at once.
        val inNotes = LocalPlatform.current.noteWriter()
        DeskScreen(
            state, today, hour, padding, onOpenPractice,
            hero = { modifier ->
                if (writing || (showReflection && latest != null)) {
                    // Writing here, for when there's no Obsidian vault to write in.
                    WritingPanel(modifier, onBack = {
                        writeOpen = false
                        showReflection = false
                        Navigation.preferredPrompt.value = null
                    }) { write() }
                } else {
                    QuestionHero(
                        state, quick, today, hour, chaining, onChain = { chaining = it }, slotBody = slotBody,
                        prompt = current?.item?.let { Variety.text(it, variant) },
                        promptWhy = current?.reasons?.firstOrNull(),
                        onAnotherPrompt = { skips++; pinned = null },
                        inNotes = inNotes,
                        // It has been asked, so another one comes up next time.
                        onPromptWritten = { current?.item?.let { item -> Repo.update { Journal.markShown(it, item.id, today) } } },
                        onWriteHere = { writeOpen = true },
                        modifier = modifier,
                    )
                }
            },
            feelings = { modifier -> FeelingPanel(state, today, openCheckIn, onPanic, unpack, modifier) },
        )
    } else if (wide) {
        // Unfolded: today's questions and the writing box on the left; the check-in on the right.
        Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            ScrollPane(Modifier.weight(1f).fillMaxHeight(), padding = PaddingValues(vertical = 24.dp), spacing = 16.dp) {
                header(); questions(); write()
            }
            ScrollPane(Modifier.weight(1f).fillMaxHeight(), padding = PaddingValues(vertical = 24.dp), spacing = 16.dp) {
                feelings()
                if (writing) BesideYourAnswer(state, current!!.item) else TodayLearnCard()
                stressNow()
            }
        }
    } else {
        ScrollPane(Modifier.fillMaxSize().padding(padding), padding = PaddingValues(20.dp), spacing = 16.dp, center = true) {
            header(); feelings(); questions(); write()
            if (latest != null) TodayLearnCard()
            stressNow()
        }
    }

    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
}

/**
 * The written question, folded into a box you open. Once answered today it offers the
 * reflection and another question instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WriteAboutItBox(
    item: LibraryItem?,
    variant: Int,
    reasons: List<String>,
    open: Boolean,
    hasDraft: Boolean,
    onOpen: (Boolean) -> Unit,
    answered: Int,
    onReadReflection: () -> Unit,
    who: Who?,
    people: List<Who>,
    onWho: (Who?) -> Unit,
    answer: String, onAnswer: (String) -> Unit,
    choice: String?, onChoice: (String?) -> Unit,
    onSave: () -> Unit,
    onAnother: () -> Unit,
) {
    if (item == null && answered == 0) return
    val label: @Composable (String) -> Unit = { Text(it, color = Palette.Mint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
    if (!open || item == null) {
        LhCard(Modifier.clickable { if (answered > 0) onReadReflection() else onOpen(true) }, dark = true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (answered > 0) {
                        label("WRITTEN TODAY · $answered")
                        Text("Your reflection is ready.", color = Palette.NightText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    } else {
                        label(if (hasDraft) "WRITE ABOUT IT · DRAFT KEPT" else "WRITE ABOUT IT · OPTIONAL")
                        Text(Variety.text(item!!, variant), color = Palette.NightText, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
                    }
                }
                Text(if (answered > 0) "Read" else if (hasDraft) "Continue" else "Open", color = Palette.Mint, fontWeight = FontWeight.Bold)
            }
            if (answered > 0 && item != null) {
                TextButton(onClick = { onOpen(true) }) { Text(if (hasDraft) "Continue your draft" else "Write about another question", color = Palette.Mint) }
            }
        }
        return
    }
    LhCard(dark = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                val kind = item.format?.label?.uppercase()?.let { " · $it" } ?: ""
                label("WRITE ABOUT IT$kind")
            }
            TextButton(onClick = { onOpen(false) }) { Text("Close", color = Palette.Mint, fontWeight = FontWeight.Bold) }
        }
        if (item.depth > 1) Hint(if (item.depth == 3) "Deeper question (level 3)" else "Deeper question (level 2)", Palette.NightMuted)
        Text(Variety.text(item, variant), color = Palette.NightText, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
        if (reasons.isNotEmpty()) Hint("Why this one: ${reasons.first()}.", Palette.NightMuted)
        item.source?.let { Hint("From: $it", Palette.NightMuted) }

        Hint("About", Palette.NightMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            people.forEach { p -> SelectChip(p.name ?: "", who == p, { onWho(if (who == p) null else p) }, onDark = true) }
            // A role with exactly one saved person shows only that person's name.
            roles.filter { (role, _) -> people.count { it.role == role } != 1 }.forEach { (role, l) ->
                val w = Who(role, null)
                SelectChip(l, who == w, { onWho(if (who == w) null else w) }, onDark = true)
            }
        }
        if (item.choices.isNotEmpty()) {
            Hint("Tap one, write below, or both.", Palette.NightMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c -> SelectChip(c, choice == c, { onChoice(if (choice == c) null else c) }, pill = false, onDark = true) }
            }
        }
        item.example?.let { Hint("Example: $it", Palette.NightMuted) }
        OutlinedTextField(
            value = answer,
            onValueChange = onAnswer,
            // Ctrl+Enter saves, for a keyboard.
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp).onPreviewKeyEvent { e ->
                val save = e.type == KeyEventType.KeyDown && e.key == Key.Enter && e.isCtrlPressed && (choice != null || answer.isNotBlank())
                if (save) onSave()
                save
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Palette.Card,
                unfocusedContainerColor = Palette.Card,
                focusedTextColor = Palette.Ink,
                unfocusedTextColor = Palette.Ink,
                focusedBorderColor = Palette.Mint,
                unfocusedBorderColor = Palette.Card,
            ),
            placeholder = {
                Text(
                    when (item.format) {
                        Format.FINISH -> "Finish it in your own words."
                        Format.LIST -> "1.\n2.\n3."
                        else -> "A sentence is enough."
                    },
                )
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Save", onSave, Modifier.weight(1f), enabled = choice != null || answer.isNotBlank())
            SecondaryButton("Different question", onAnother, Modifier.weight(1f), onDark = true)
        }
        Hint("Saved only on ${app.lifehelper.ui.thisDevice()}, encrypted.", Palette.NightMuted)
    }
}

@Composable
private fun ReflectionCard(entry: Entry, onOpenPractice: (String) -> Unit) {
    val item = Repo.byId[entry.promptId]
    LhCard {
        Hint(item?.let { Variety.text(it, entry.variant) } ?: "")
        CardTitle("Reflection")
        Text(entry.reflection ?: "", fontSize = 14.sp, color = Palette.Ink, lineHeight = 21.sp)
        val working by Assistant.working.collectAsState()
        if (working) Hint("Thinking it over on your ${app.lifehelper.ui.LocalPlatform.current.deviceName}…", Palette.TealDeep)
        TagsView(entry)
        Text("Did this prompt land?", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("This landed", entry.landed == true, {
                Repo.update { s -> Journal.updateEntry(s, entry.id) { it.copy(landed = if (it.landed == true) null else true) } }
            }, Modifier.weight(1f), pill = false)
            SelectChip("Not for me", entry.landed == false, {
                Repo.update { s -> Journal.updateEntry(s, entry.id) { it.copy(landed = if (it.landed == false) null else false) } }
            }, Modifier.weight(1f), pill = false)
        }
        item?.practice?.let { pid ->
            val practice = Repo.byId[pid]
            PrimaryButton("Try a practice: ${practice?.title ?: "open"}", { onOpenPractice(pid) })
        }
    }
}

private val QuickStack.Slot.kindLabel: String
    get() = when (this) {
        is QuickStack.Slot.FollowUp -> "Following up"
        is QuickStack.Slot.AboutYou -> "About you"
        is QuickStack.Slot.JustForFun -> "Just for fun · " + (item.format?.label ?: "Pick one")
        is QuickStack.Slot.Worry -> when (question) {
            is app.lifehelper.core.WorryMap.Question.Rate -> "Worry map · rate one"
            is app.lifehelper.core.WorryMap.Question.Why -> "Worry map · a gap to look at"
        }
    }

/** What kind of question it is, what it fills in, and why it came up now. */
@Composable
internal fun SlotIntro(state: app.lifehelper.core.JournalState, slot: QuickStack.Slot, today: Long) {
    val gap = remember(state, today) { Connections.nextGap(state, Repo.byId, today) }
    Hint(slot.kindLabel + (slot.item.lenses.mapNotNull { Lenses.byId[it.dim]?.lens?.title }.distinct().takeIf { it.isNotEmpty() }
        ?.let { " · fills in " + it.joinToString(", ") } ?: ""), surfaceAccent)
    if (slot is QuickStack.Slot.AboutYou) Connections.reasonFor(slot.item, gap)?.let { Hint(it) }
}

/** What the app had guessed for the answer just given, and whether it was right. */
@Composable
internal fun lastReveal(state: app.lifehelper.core.JournalState, today: Long): String? =
    remember(state, today) { Scenes.latestToday(state, Repo.byId, today)?.let { (i, g) -> Scenes.reveal(i, g) } }

internal fun doneTitle(quick: QuickStack.Today): String =
    if (quick.total > 0) "That's today's ${if (quick.total == 1) "one" else quick.total.toString()}." else "Want a few quick questions?"

/** What today's answers added to the profiles, in one or two lines. */
@Composable
internal fun whatTheyAdded(state: app.lifehelper.core.JournalState, today: Long): List<String> {
    val clues = todaysClues(state, today)
    val nudged = nudgedToday(state, today)
    return listOfNotNull(
        if (clues.isEmpty()) null else "They added ${clues.size} clue${if (clues.size == 1) "" else "s"}: " +
            clues.take(2).joinToString("; ") { clueLine(it) } +
            if (clues.size > 2) ", and ${clues.size - 2} more." else ".",
        if (nudged.isEmpty()) null else "Also nudged, lightly: " +
            if (nudged.size > 4) nudged.take(3).joinToString(", ") + " and ${nudged.size - 3} more." else Wording.join(nudged) + ".",
    )
}

private fun QuickStack.Slot.nextLabel(): String = when (this) {
    is QuickStack.Slot.FollowUp -> "a follow-up on an earlier answer"
    is QuickStack.Slot.AboutYou -> "one about you"
    is QuickStack.Slot.JustForFun -> "one just for fun"
    is QuickStack.Slot.Worry -> "one for your worry map"
}

/**
 * The day's questions in one card, one at a time: one about you, one just for fun and a
 * follow-up. When they're done it says what they added, and more can follow one after another.
 */
@Composable
private fun TodaysQuestionsCard(
    state: app.lifehelper.core.JournalState,
    quick: QuickStack.Today,
    today: Long,
    chaining: Boolean,
    onChain: (Boolean) -> Unit,
    slotBody: @Composable (QuickStack.Slot) -> Unit,
) {
    val waiting = if (quick.current != null) quick.total - quick.position + 1 else 0
    if (quick.paused && !chaining) {
        // "Done for now" folds the card to one line for the rest of the day.
        if (waiting == 0 && quick.more == null) return
        LhCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CardTitle("Today's questions")
                    Hint(if (waiting > 0) "$waiting waiting. Pick them up any time today." else "More are there if you feel like it.")
                }
                TextButton(onClick = { Repo.update { QuickStack.resume(it, today) } }) { Text("Open", color = Palette.TealDeep, fontWeight = FontWeight.Bold) }
            }
        }
        return
    }
    val slot = quick.current ?: quick.more?.takeIf { chaining }
    if (slot == null && quick.total == 0 && quick.more == null) return
    LhCard(Modifier.border(2.dp, Palette.Teal, RoundedCornerShape(18.dp))) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val label = when {
                quick.current != null -> "TODAY'S QUESTIONS · ${quick.position} OF ${quick.total}"
                slot != null -> "TODAY'S QUESTIONS · ${quick.answeredToday} ANSWERED"
                else -> "TODAY'S QUESTIONS · DONE"
            }
            Text(label, color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            if (quick.current != null && quick.total > 1) ProgressDots(quick.position, quick.total)
        }
        // What the app had guessed for the answer just given, and whether it was right.
        lastReveal(state, today)?.let { Hint(it, Palette.TealDeep) }

        if (slot == null) {
            // The day's set is done: what it added, and the way to keep going.
            CardTitle(doneTitle(quick))
            whatTheyAdded(state, today).forEach { Hint(it) }
            if (quick.more != null) PrimaryButton("Keep going", { onChain(true) })
            if (todaysClues(state, today).isNotEmpty()) SecondaryButton("See how you lean", { Navigation.request.value = Navigation.Lean }, Modifier.fillMaxWidth())
            return@LhCard
        }

        SlotIntro(state, slot, today)
        slotBody(slot)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { Repo.update { QuickStack.skip(it, slot, today) } }) { Text("Skip", color = Palette.Muted) }
            TextButton(onClick = {
                onChain(false)
                // While the day's own set is showing, folding it away is what was asked, even if extras were open.
                if (quick.current != null || !chaining) Repo.update { QuickStack.pause(it, today) }
            }) { Text("Done for now", color = Palette.TealDeep, fontWeight = FontWeight.Bold) }
        }
        if (quick.upNext.isNotEmpty()) {
            Hint("Next up: " + quick.upNext.joinToString(", then ") { it.nextLabel() } + ". Then you can keep going.")
        } else if (quick.current != null) {
            Hint("After this one you can keep going if you like.")
        }
    }
}

@Composable
private fun ProgressDots(position: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        (1..total).forEach { i ->
            Box(
                Modifier.size(width = if (i == position) 18.dp else 6.dp, height = 6.dp)
                    .background(if (i <= position) Palette.Teal else Palette.Line, RoundedCornerShape(3.dp)),
            )
        }
    }
}

/** A short check-back on an answer from a few days ago. */
@Composable
private fun FollowUpBody(
    original: Entry, item: LibraryItem, today: Long,
    mood: Int, stress: Int, moodKnown: Boolean, stressKnown: Boolean,
    draft: FollowUpDraft,
    onDraft: (FollowUpDraft) -> Unit,
    onSafety: (Safety.Level) -> Unit,
) {
    // The draft is held by the Today screen so folding or unfolding keeps it.
    val mine = draft.takeIf { it.entryId == original.id } ?: FollowUpDraft(original.id)
    val picked = mine.picked
    val text = mine.text
    val date = LocalDate.ofEpochDay(original.day).format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
    Hint("On $date you answered: ${Variety.text(item, original.variant)}")
    val said = listOfNotNull(original.choice, original.text.takeIf { it.isNotBlank() }?.let { if (it.length > 140) it.take(139) + "…" else it })
    if (said.isNotEmpty()) Hint("You said: " + said.joinToString(" · "), surfaceAccent)
    QuestionText(item.followUp ?: "")
    Choices(listOf("Better", "About the same", "Harder", "Didn't get to it"), { picked == it }) { c ->
        onDraft(mine.copy(picked = if (picked == c) null else c))
    }
    OutlinedTextField(text, { onDraft(mine.copy(text = it)) }, Modifier.fillMaxWidth(), placeholder = { Text("Anything to add? (optional)") }, colors = fieldColors())
    PrimaryButton("Save", {
        val entry = Entry(
            id = UUID.randomUUID().toString(),
            day = today,
            createdAt = System.currentTimeMillis(),
            promptId = item.id,
            mood = mood,
            stress = stress,
            personRole = original.personRole,
            personName = original.personName,
            choice = picked,
            text = text.trim(),
            followUpOf = original.id,
            moodKnown = moodKnown,
            stressKnown = stressKnown,
        )
        Repo.update { Journal.addEntry(it, entry) }
        val level = Safety.check(listOfNotNull(entry.text, entry.choice).joinToString(" "))
        Assistant.afterSave(entry.id, level)
        if (level != Safety.Level.NONE) onSafety(level)
    }, enabled = picked != null || text.isNotBlank())
}

/** The casual question: this-or-that, pick one, or pick any. Tapping answers straight away where it can. */
@Composable
private fun LifestyleBody(item: LibraryItem, today: Long) {
    val picked = remember(item.id) { mutableStateListOf<String>() }
    fun answer(choices: List<String>) = Repo.update { Scenes.afterAnswer(ProfileLogic.answerQuickQuestion(it, item, choices, today), Repo.byId, today) }
    QuestionText(item.text)
    when (item.format) {
        Format.THIS_OR_THAT -> {
            if (LocalQuestionPanel.current != null) {
                Choices(item.choices) { answer(listOf(it)) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.choices.forEach { c -> PrimaryButton(c, { answer(listOf(c)) }, Modifier.weight(1f)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Depends", { answer(listOf("Depends")) }, Modifier.weight(1f))
                SecondaryButton("Both", { answer(listOf("Both")) }, Modifier.weight(1f))
            }
        }
        Format.SPECTRUM, Format.GRID -> ScaledQuestionBody(item, today)
        Format.PICK_ANY -> {
            Choices(item.choices, { it in picked }) { c -> if (c in picked) picked.remove(c) else picked.add(c) }
            PrimaryButton("Save", { answer(picked.toList()) }, enabled = picked.isNotEmpty())
        }
        else -> Choices(item.choices) { answer(listOf(it)) }
    }
    if (PartnerQuestions.canShare(item)) {
        val state by Repo.state.collectAsState()
        val queued = state.partnerQuestions.any { it.questionId == item.id }
        val who = partnerName(state) ?: "your partner"
        TextButton(onClick = { if (!queued) Repo.update { PartnerQuestions.add(it, listOf(item), today) } }, enabled = !queued) {
            Text(if (queued) "On the list to send to $who (Tools)" else "Ask $who too", color = surfaceAccent)
        }
    }
}

/** Unfolded only: earlier answers to similar prompts, and a learn card that fits. */
@Composable
private fun BesideYourAnswer(state: app.lifehelper.core.JournalState, item: LibraryItem) {
    val similar = Journal.history(state).filter { e ->
        val p = Repo.byId[e.promptId] ?: return@filter false
        e.followUpOf == null &&
            (p.id == item.id || (item.skill != null && p.skill == item.skill) || p.themes.any { it in item.themes })
    }.take(3)
    val learn = Repo.library.firstOrNull { it.type == ItemType.LEARN && ((item.skill != null && it.skill == item.skill) || it.themes.any { t -> t in item.themes }) }
    if (similar.isEmpty() && learn == null) return
    LhCard {
        CardTitle("Beside your answer")
        if (similar.isNotEmpty()) {
            Hint("Your past answers to similar prompts")
            similar.forEach { e ->
                Column {
                    Hint(
                        listOfNotNull(
                            LocalDate.ofEpochDay(e.day).format(DateTimeFormatter.ofPattern("d MMM")),
                            e.tags?.emotions?.firstOrNull()?.replaceFirstChar { it.uppercase() },
                        ).joinToString(" · "),
                        Palette.TealDeep,
                    )
                    val said = listOfNotNull(e.choice, e.text.takeIf { it.isNotBlank() }).joinToString(" · ")
                    Text(if (said.length > 180) said.take(179) + "…" else said, fontSize = 14.sp, color = Palette.Ink)
                }
            }
        }
        learn?.let {
            Hint("Learn card")
            Text(it.title ?: "", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
            Text(it.text, fontSize = 13.5.sp, color = Palette.Ink, lineHeight = 19.sp)
        }
    }
}
