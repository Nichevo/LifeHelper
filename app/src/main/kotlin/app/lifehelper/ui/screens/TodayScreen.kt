package app.lifehelper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Entry
import app.lifehelper.core.Journal
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.Matcher
import app.lifehelper.ui.Navigation
import kotlin.random.Random
import app.lifehelper.core.PersonRole
import app.lifehelper.core.ProfileLogic
import app.lifehelper.core.Reflections
import app.lifehelper.core.Safety
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.TagsView
import app.lifehelper.ui.TodayLearnCard
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SafetyDialog
import app.lifehelper.ui.ScaleRow
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.theme.Palette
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

/** Who is on your mind: a saved person, or just a role. */
private data class Who(val role: PersonRole, val name: String?)

@Composable
fun TodayScreen(wide: Boolean, padding: PaddingValues, onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val todays = Journal.entriesForDay(state, today).sortedBy { it.createdAt }
    val latest = todays.lastOrNull()

    var answeringAnother by rememberSaveable { mutableStateOf(false) }
    var mood by rememberSaveable { mutableIntStateOf(Journal.moodToday(state, today) ?: 3) }
    var stress by rememberSaveable { mutableIntStateOf(latest?.stress ?: 3) }
    var whoRole by rememberSaveable { mutableStateOf<PersonRole?>(null) }
    var whoName by rememberSaveable { mutableStateOf<String?>(null) }
    var skips by rememberSaveable { mutableIntStateOf(0) }
    var answer by rememberSaveable { mutableStateOf("") }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }

    val composing = latest == null || answeringAnother
    val preferred by Navigation.preferredPrompt.collectAsState()
    val ranked = remember(state.shown, state.entries.size, stress, whoRole, state.profile.focus, preferred) {
        // Seeded by the day so the app and the Today widget suggest the same prompt.
        Matcher(Random(today)).rank(Repo.library, Journal.matchContext(state, Repo.library, today, stress, whoRole))
            .filter { s -> todays.none { it.promptId == s.item.id } }
            .sortedByDescending { it.item.id == preferred }
    }
    val current = ranked.getOrNull(skips % ranked.size.coerceAtLeast(1))
    val quickQuestion = ProfileLogic.nextQuickQuestion(state, Repo.library, today)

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
            reflection = Reflections.forEntry(item, choice, answer),
        )
        Repo.update { Journal.addEntry(it, entry) }
        safety = Safety.check(listOfNotNull(entry.text, entry.choice).joinToString(" "))
        Assistant.afterSave(entry.id, safety)
        answer = ""
        choice = null
        skips = 0
        answeringAnother = false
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
    val quick: @Composable () -> Unit = {
        if (quickQuestion != null) QuickQuestionCard(quickQuestion, today)
    }
    val stressNow: @Composable () -> Unit = {
        SecondaryButton("Stressed right now? 2-minute reset", { onOpenPractice("slow-breathing") }, Modifier.fillMaxWidth())
    }
    val left: @Composable () -> Unit
    val right: @Composable () -> Unit
    if (composing) {
        left = {
            CheckInCard(
                mood, { mood = it }, stress, { stress = it },
                who = whoRole?.let { Who(it, whoName) },
                people = state.profile.people.map { Who(it.role, it.name) },
                onWho = { w -> whoRole = w?.role; whoName = w?.name; skips = 0 },
            )
            if (current != null) PromptCard(current.item, current.reasons) { skips++; choice = null }
        }
        right = {
            if (current != null) {
                AnswerCard(current.item, answer, { answer = it }, choice, { choice = it }, onSave = ::save)
                if (latest != null) SecondaryButton("Cancel", { answeringAnother = false }, Modifier.fillMaxWidth())
            }
        }
    } else {
        left = { ReflectionCard(latest!!, onOpenPractice) }
        right = {
            LhCard {
                CardTitle("Done for today")
                Hint("You've answered ${todays.size} prompt${if (todays.size == 1) "" else "s"} today. One is plenty; more is fine too.")
                SecondaryButton("Answer another prompt", { answeringAnother = true }, Modifier.fillMaxWidth())
            }
            TodayLearnCard()
        }
    }

    if (wide) {
        Row(Modifier.fillMaxSize().padding(padding).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                header(); quick(); left()
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                right(); stressNow()
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { header(); quick(); left(); right(); stressNow() }
    }

    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInCard(
    mood: Int, onMood: (Int) -> Unit,
    stress: Int, onStress: (Int) -> Unit,
    who: Who?, people: List<Who>, onWho: (Who?) -> Unit,
) {
    LhCard {
        CardTitle("How are you arriving?")
        ScaleRow("Mood (1 low, 5 great)", mood, onMood)
        ScaleRow("Stress (1 calm, 5 very stressed)", stress, onStress)
        Text("Who's on your mind?", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            people.forEach { p -> SelectChip(p.name ?: "", who == p, { onWho(if (who == p) null else p) }) }
            roles.forEach { (role, label) ->
                val w = Who(role, null)
                SelectChip(label, who == w, { onWho(if (who == w) null else w) })
            }
        }
    }
}

@Composable
private fun PromptCard(item: LibraryItem, reasons: List<String>, onAnother: () -> Unit) {
    LhCard(dark = true) {
        Text("TODAY'S PROMPT", color = Palette.Mint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(item.text, color = Palette.NightText, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
        if (reasons.isNotEmpty()) Hint("Why this one: ${reasons.first()}.", Palette.NightMuted)
        item.source?.let { Hint("From: $it", Palette.NightMuted) }
        SecondaryButton("Another prompt", onAnother, onDark = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnswerCard(
    item: LibraryItem,
    answer: String, onAnswer: (String) -> Unit,
    choice: String?, onChoice: (String?) -> Unit,
    onSave: () -> Unit,
) {
    LhCard {
        CardTitle("Your answer")
        if (item.choices.isNotEmpty()) {
            Hint("Tap one, write below, or both.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c -> SelectChip(c, choice == c, { onChoice(if (choice == c) null else c) }, pill = false) }
            }
        }
        item.example?.let { Hint("Example: $it") }
        OutlinedTextField(
            value = answer,
            onValueChange = onAnswer,
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
            placeholder = { Text("A sentence is enough.") },
        )
        PrimaryButton("Save", onSave, enabled = choice != null || answer.isNotBlank())
        Hint("Saved only on this phone, encrypted.")
    }
}

@Composable
private fun ReflectionCard(entry: Entry, onOpenPractice: (String) -> Unit) {
    val item = Repo.byId[entry.promptId]
    LhCard {
        Hint(item?.text ?: "")
        CardTitle("Reflection")
        Text(entry.reflection ?: "", fontSize = 14.sp, color = Palette.Ink, lineHeight = 21.sp)
        val working by Assistant.working.collectAsState()
        if (working) Hint("Thinking it over on your phone…", Palette.TealDeep)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickQuestionCard(item: LibraryItem, today: Long) {
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    val picked = remember(item.id) { mutableStateListOf<String>() }
    LhCard {
        Text("GETTING TO KNOW YOU · 30 SEC", color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (!open) {
            CardTitle("One quick question about you")
            Hint(ProfileLogic.areaLabel(item.area!!))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Answer", { open = true }, Modifier.weight(1f))
                SecondaryButton("Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.weight(1f))
            }
        } else {
            Text(item.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            Hint("Pick any that fit.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c ->
                    SelectChip(c, c in picked, { if (c in picked) picked.remove(c) else picked.add(c) }, pill = false)
                }
            }
            PrimaryButton("Save to my profile", {
                Repo.update { ProfileLogic.answerQuickQuestion(it, item, picked.toList(), today) }
            }, enabled = picked.isNotEmpty())
            SecondaryButton("Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.fillMaxWidth())
        }
    }
}
