package app.lifehelper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ai.Assistant
import app.lifehelper.core.Journal
import app.lifehelper.core.Safety
import app.lifehelper.core.WeeklyNote
import app.lifehelper.core.WeeklyReview
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SafetyDialog
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate

@Composable
fun WeeklyReviewCard(onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val review = remember(state, today) { WeeklyReview.build(state, Repo.byId, today) }
    val noteKey = WeeklyReview.noteWeekEnd(today)
    val existing = state.weeklyNotes.firstOrNull { it.weekEnd == noteKey }

    var aiSummary by remember(review.summary) { mutableStateOf<String?>(null) }
    LaunchedEffect(review.summary) {
        if (review.entries + review.checkIns + review.quickAnswers + review.notes > 0 && Assistant.modelOn()) {
            aiSummary = WeeklyReview.checkSummary(
                Assistant.generate(WeeklyReview.summaryPrompt(review), maxTokens = 140, temperature = 0.3f),
                review,
            )
        }
    }

    var writing by rememberSaveable { mutableStateOf(false) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }
    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
    var wentWell by rememberSaveable(existing?.createdAt) { mutableStateOf(existing?.wentWell ?: "") }
    var wasHard by rememberSaveable(existing?.createdAt) { mutableStateOf(existing?.wasHard ?: "") }
    var intention by rememberSaveable(existing?.createdAt) { mutableStateOf(existing?.intention) }

    LhCard {
        CardTitle("Weekly review")
        Text(aiSummary ?: review.summary, color = Palette.Ink, fontSize = 14.sp, lineHeight = 21.sp)
        review.time?.let { Hint(it) }
        review.bodyWeek?.let { Hint(it) }
        if (review.topEmotions.isNotEmpty()) Hint("Feelings that came up most: ${review.topEmotions.joinToString(", ")}")
        if (review.landed + review.missed > 0) Hint("Prompts that landed: ${review.landed} · not for you: ${review.missed}")
        if (review.newFacts.isNotEmpty()) {
            Hint("New in your profile this week:", Palette.TealDeep)
            review.newFacts.take(4).forEach { Hint("• $it") }
        }

        if (!writing) {
            existing?.let { note ->
                note.intention?.let { Hint("Your intention: $it", Palette.TealDeep) }
            }
            PrimaryButton(if (existing == null) "Write this week's review" else "Edit this week's review", { writing = true })
        } else {
            OutlinedTextField(wentWell, { wentWell = it }, Modifier.fillMaxWidth(), label = { Text("What went well, even a little?") }, minLines = 2)
            OutlinedTextField(wasHard, { wasHard = it }, Modifier.fillMaxWidth(), label = { Text("What was hardest?") }, minLines = 2)
            CardTitle("Pick one thing for next week")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                review.suggestions.forEach { s ->
                    SelectChip(s.text, intention == s.text, { intention = if (intention == s.text) null else s.text }, Modifier.fillMaxWidth(), pill = false)
                    s.practiceId?.let { pid ->
                        if (intention == s.text) SecondaryButton("See the steps", { onOpenPractice(pid) }, Modifier.fillMaxWidth())
                    }
                }
            }
            PrimaryButton("Save my review", {
                val note = WeeklyNote(
                    weekEnd = noteKey,
                    createdAt = System.currentTimeMillis(),
                    wentWell = wentWell.trim(),
                    wasHard = wasHard.trim(),
                    intention = intention,
                    summary = aiSummary ?: review.summary,
                )
                Repo.update { Journal.saveWeeklyNote(it, note) }
                safety = Safety.check(listOf(note.wentWell, note.wasHard).joinToString(" "))
                writing = false
            })
            SecondaryButton("Cancel", { writing = false }, Modifier.fillMaxWidth())
        }
    }

    val past = state.weeklyNotes.filter { it.weekEnd != noteKey }.sortedByDescending { it.weekEnd }
    if (past.isNotEmpty()) {
        CardTitle("Past reviews")
        past.take(8).forEach { note ->
            LhCard {
                Hint("Week ending " + LocalDate.ofEpochDay(note.weekEnd).toString())
                if (note.summary.isNotBlank()) Text(note.summary, color = Palette.Ink, fontSize = 14.sp)
                if (note.wentWell.isNotBlank()) Hint("Went well: ${note.wentWell}")
                if (note.wasHard.isNotBlank()) Hint("Hardest: ${note.wasHard}")
                note.intention?.let { Hint("Intention: $it", Palette.TealDeep) }
            }
        }
    }
}
