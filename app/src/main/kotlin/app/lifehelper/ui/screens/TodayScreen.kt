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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import app.lifehelper.ui.FeelingCheckInCard
import app.lifehelper.ui.ScaledQuestionBody
import app.lifehelper.ui.AddedCluesCard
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

    var answeringAnother by rememberSaveable { mutableStateOf(false) }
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

    val composing = latest == null || answeringAnother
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
    val quickQuestion = ProfileLogic.nextQuickQuestion(state, Repo.library, today)
    val lifestyleQuestion = ProfileLogic.nextQuickQuestion(state, Repo.library, today, lifestyle = true)
    // After the day's question, more can follow one after another until you stop.
    var chaining by rememberSaveable { mutableStateOf(false) }
    val moreQuestion = if (quickQuestion != null) null else
        ProfileLogic.nextQuickQuestion(state, Repo.library, today, more = true)
            ?: if (lifestyleQuestion == null) ProfileLogic.nextQuickQuestion(state, Repo.library, today, lifestyle = true, more = true) else null
    val answeredToday = state.profile.answers.count { it.day == today }
    val followUp = Variety.dueFollowUp(state, Repo.byId, today)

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
    val feelings: @Composable () -> Unit = {
        FeelingCheckInCard(state, today, onPanic = onPanic, onUnpack = { id -> onOpenPractice("tool:unpack:$id") })
    }
    val quick: @Composable () -> Unit = {
        if (followUp != null) FollowUpCard(followUp.first, followUp.second, today, mood, stress, moodKnown, stressKnown, onSafety = { safety = it })
        if (quickQuestion != null) QuickQuestionCard(quickQuestion, today)
        else if (moreQuestion != null) {
            if (chaining) {
                QuickQuestionCard(moreQuestion, today, startOpen = true, label = "KEEP GOING · $answeredToday ANSWERED TODAY", onStop = { chaining = false })
            } else {
                LhCard {
                    Text("GETTING TO KNOW YOU", color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    CardTitle("Keep going?")
                    Hint("Answer a few more quick questions in a row. Stop whenever you like.")
                    PrimaryButton("Next question", { chaining = true })
                }
            }
        }
        AddedCluesCard(state, today) { Navigation.request.value = Navigation.Lean }
        if (lifestyleQuestion != null) LifestyleQuestionCard(lifestyleQuestion, today)
    }
    val stressNow: @Composable () -> Unit = {
        SecondaryButton("Stressed right now? 2-minute reset", { onOpenPractice("slow-breathing") }, Modifier.fillMaxWidth())
    }
    val left: @Composable () -> Unit
    val right: @Composable () -> Unit
    val who: @Composable () -> Unit = {
        WhoCard(
            who = whoRole?.let { Who(it, whoName) },
            people = state.profile.people.map { Who(it.role, it.name) },
            onWho = { w -> whoRole = w?.role; whoName = w?.name; skips = 0 },
        )
    }
    val prompt: @Composable () -> Unit = {
        if (current != null) PromptCard(current.item, variant, current.reasons) { skips++; choice = null; pinned = null }
    }
    val answerCard: @Composable () -> Unit = {
        if (current != null) {
            AnswerCard(
                current.item,
                answer, { answer = it; pinned = current.item.id },
                choice, { choice = it; pinned = current.item.id },
                onSave = ::save,
            )
            if (latest != null) SecondaryButton("Cancel", { answeringAnother = false }, Modifier.fillMaxWidth())
        }
    }
    if (composing) {
        left = { who(); prompt() }
        right = { answerCard() }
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
        // Unfolded: the prompt and your answer on the left; the check-in and what sits beside your answer on the right.
        Row(Modifier.fillMaxSize().padding(padding).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                header()
                if (composing) { who(); prompt(); answerCard() } else { left(); right() }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                feelings()
                if (composing && current != null) BesideYourAnswer(state, current.item)
                quick(); stressNow()
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { header(); feelings(); quick(); left(); right(); stressNow() }
    }

    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhoCard(who: Who?, people: List<Who>, onWho: (Who?) -> Unit) {
    LhCard {
        Text("Who's on your mind?", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            people.forEach { p -> SelectChip(p.name ?: "", who == p, { onWho(if (who == p) null else p) }) }
            // A role with exactly one saved person shows only that person's name.
            roles.filter { (role, _) -> people.count { it.role == role } != 1 }.forEach { (role, label) ->
                val w = Who(role, null)
                SelectChip(label, who == w, { onWho(if (who == w) null else w) })
            }
        }
    }
}

@Composable
private fun PromptCard(item: LibraryItem, variant: Int, reasons: List<String>, onAnother: () -> Unit) {
    LhCard(dark = true) {
        val kind = item.format?.label?.uppercase()?.let { " · $it" } ?: ""
        Text("TODAY'S PROMPT$kind", color = Palette.Mint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (item.depth > 1) Hint(if (item.depth == 3) "Deeper prompt (level 3)" else "Deeper prompt (level 2)", Palette.NightMuted)
        Text(Variety.text(item, variant), color = Palette.NightText, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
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
        PrimaryButton("Save", onSave, enabled = choice != null || answer.isNotBlank())
        Hint("Saved only on this phone, encrypted.")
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
private fun QuickQuestionCard(
    item: LibraryItem,
    today: Long,
    startOpen: Boolean = false,
    label: String = "GETTING TO KNOW YOU · 30 SEC",
    /** Set when chaining: shows a "Done for now" button. */
    onStop: (() -> Unit)? = null,
) {
    var open by rememberSaveable(item.id) { mutableStateOf(startOpen) }
    val picked = remember(item.id) { mutableStateListOf<String>() }
    LhCard {
        Text(label, color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (!open) {
            CardTitle("One quick question about you")
            val lenses = item.lenses.mapNotNull { Lenses.byId[it.dim]?.lens?.title }.distinct()
            Hint(if (lenses.isEmpty()) ProfileLogic.areaLabel(item.area!!) else "Fills in: " + lenses.joinToString(", "))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Answer", { open = true }, Modifier.weight(1f))
                SecondaryButton("Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.weight(1f))
            }
        } else if (item.format == Format.SPECTRUM || item.format == Format.GRID) {
            Text(item.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            ScaledQuestionBody(item, today)
            SecondaryButton(if (onStop != null) "Skip this one" else "Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.fillMaxWidth())
        } else if (item.format == Format.THIS_OR_THAT || item.format == Format.PICK_ONE) {
            Text(item.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            Hint("Tap the closest.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c ->
                    SelectChip(c, false, { Repo.update { ProfileLogic.answerQuickQuestion(it, item, listOf(c), today) } }, pill = false)
                }
            }
            SecondaryButton(if (onStop != null) "Skip this one" else "Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.fillMaxWidth())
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
            SecondaryButton(if (onStop != null) "Skip this one" else "Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.fillMaxWidth())
        }
        onStop?.let { stop -> TextButton(onClick = stop) { Text("Done for now", color = Palette.TealDeep) } }
    }
}

/** A short check-back on an answer from a few days ago. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FollowUpCard(
    original: Entry, item: LibraryItem, today: Long,
    mood: Int, stress: Int, moodKnown: Boolean, stressKnown: Boolean,
    onSafety: (Safety.Level) -> Unit,
) {
    var picked by rememberSaveable(original.id) { mutableStateOf<String?>(null) }
    var text by rememberSaveable(original.id) { mutableStateOf("") }
    val date = LocalDate.ofEpochDay(original.day).format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
    LhCard {
        Text("FOLLOWING UP", color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Hint("On $date you answered: ${Variety.text(item, original.variant)}")
        val said = listOfNotNull(original.choice, original.text.takeIf { it.isNotBlank() }?.let { if (it.length > 140) it.take(139) + "…" else it })
        if (said.isNotEmpty()) Hint("You said: " + said.joinToString(" · "), Palette.TealDeep)
        Text(item.followUp ?: "", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Better", "About the same", "Harder", "Didn't get to it").forEach { c ->
                SelectChip(c, picked == c, { picked = if (picked == c) null else c }, pill = false)
            }
        }
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("Anything to add? (optional)") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                onSafety(level)
                Assistant.afterSave(entry.id, level)
            }, Modifier.weight(1f), enabled = picked != null || text.isNotBlank())
            SecondaryButton("Not now", { Repo.update { Variety.skipFollowUp(it, original.id, today) } }, Modifier.weight(1f))
        }
    }
}

/** The casual daily question: this-or-that, pick one, or pick any. Tapping answers straight away where it can. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LifestyleQuestionCard(item: LibraryItem, today: Long) {
    val picked = remember(item.id) { mutableStateListOf<String>() }
    fun answer(choices: List<String>) = Repo.update { ProfileLogic.answerQuickQuestion(it, item, choices, today) }
    LhCard {
        Text("JUST FOR FUN · ${(item.format?.label ?: "Pick one").uppercase()}", color = Palette.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(item.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
        when (item.format) {
            Format.THIS_OR_THAT -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.choices.forEach { c -> PrimaryButton(c, { answer(listOf(c)) }, Modifier.weight(1f)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Depends", { answer(listOf("Depends")) }, Modifier.weight(1f))
                    SecondaryButton("Both", { answer(listOf("Both")) }, Modifier.weight(1f))
                }
            }
            Format.SPECTRUM, Format.GRID -> ScaledQuestionBody(item, today)
            Format.PICK_ANY -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.choices.forEach { c -> SelectChip(c, c in picked, { if (c in picked) picked.remove(c) else picked.add(c) }, pill = false) }
                }
                PrimaryButton("Save", { answer(picked.toList()) }, enabled = picked.isNotEmpty())
            }
            else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c -> SelectChip(c, false, { answer(listOf(c)) }, pill = false) }
            }
        }
        SecondaryButton("Skip today", { Repo.update { ProfileLogic.skipQuickQuestion(it, item, today) } }, Modifier.fillMaxWidth())
        if (PartnerQuestions.canShare(item)) {
            val state by Repo.state.collectAsState()
            val queued = state.partnerQuestions.any { it.questionId == item.id }
            val who = partnerName(state) ?: "your partner"
            TextButton(onClick = { if (!queued) Repo.update { PartnerQuestions.add(it, listOf(item), today) } }, enabled = !queued) {
                Text(if (queued) "On the list to send to $who (Practices)" else "Ask $who too", color = Palette.TealDeep)
            }
        }
        Hint("Builds up the lifestyle part of your profile. You can see and change it under Me.")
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
