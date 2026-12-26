package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Entry
import app.lifehelper.core.Feelings
import app.lifehelper.core.Journal
import app.lifehelper.core.PersonRole
import app.lifehelper.core.Variety
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.FeelingsWeekTab
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PatternsTab
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.ScrollPane
import app.lifehelper.ui.isWide
import androidx.compose.foundation.layout.fillMaxHeight
import app.lifehelper.ui.TagsView
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun WeekScreen(padding: PaddingValues, onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    var tab by rememberSaveable { mutableStateOf(0) }
    val wide = isWide()
    // Unfolded or on a PC, the entries sit beside the review instead of under it.
    val tabs = if (wide) listOf("Review", "Patterns", "Feelings") else listOf("Review", "Entries", "Patterns", "Feelings")
    val picked = tabs[tab.coerceIn(0, tabs.size - 1)]
    val header: @Composable () -> Unit = {
        ScreenTitle("This week", "Last 7 days")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { i, label -> SelectChip(label, picked == label, { tab = i }, Modifier.weight(1f), sidePadding = 4.dp) }
        }
    }
    if (wide && picked == "Review") {
        Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            ScrollPane(Modifier.weight(1f).fillMaxHeight(), padding = PaddingValues(vertical = 24.dp)) {
                header()
                ReviewTab(state, today, onOpenPractice)
            }
            ScrollPane(Modifier.weight(1f).fillMaxHeight(), padding = PaddingValues(vertical = 24.dp)) { EntriesTab(state) }
        }
        return
    }
    ScrollPane(Modifier.fillMaxSize().padding(padding), padding = PaddingValues(20.dp), center = true) {
        header()
        when (picked) {
            "Entries" -> EntriesTab(state)
            "Patterns" -> PatternsTab(state)
            "Feelings" -> FeelingsWeekTab(state)
            else -> ReviewTab(state, today, onOpenPractice)
        }
    }
}

@Composable
private fun ReviewTab(state: app.lifehelper.core.JournalState, today: Long, onOpenPractice: (String) -> Unit) {
    run {
        LhCard(dark = true) {
            CardTitle("${Journal.daysCheckedInThisWeek(state, today)} of 7 days checked in", Palette.NightText)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in (today - 6)..today) {
                    val stress = Feelings.dayStress(state, d)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        StressBar(stress)
                        Text(
                            LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            color = Palette.NightMuted, fontSize = 12.sp,
                        )
                    }
                }
            }
            Hint("Bar height is stress (taller is more), from check-ins and answers. Empty days have no bar.", Palette.NightMuted)
            val moods = ((today - 6)..today).mapNotNull { Feelings.dayMood(state, it) }
            val stresses = ((today - 6)..today).mapNotNull { Feelings.dayStress(state, it) }
            if (moods.isNotEmpty() && stresses.isNotEmpty()) {
                Hint("Average mood ${"%.1f".format(moods.average())} · average stress ${"%.1f".format(stresses.average())}", Palette.NightText)
            }
            val practices = state.practiceLogs.count { it.day in (today - 6)..today }
            if (practices > 0) Hint("Practices done: $practices", Palette.NightText)
        }

        WeeklyReviewCard(onOpenPractice)
    }
}

@Composable
private fun EntriesTab(state: app.lifehelper.core.JournalState) {
    CardTitle("Your entries")
    val history = Journal.history(state)
    if (history.isEmpty()) Hint("Nothing saved yet. Your answers from Today show up here.")
    // Drawing hundreds of entries at once gets slow, so older ones open in steps.
    var shown by rememberSaveable { mutableIntStateOf(ENTRIES_STEP) }
    history.take(shown).forEach { e -> key(e.id) { EntryCard(e) } }
    if (history.size > shown) {
        SecondaryButton("Show older entries (${history.size - shown} more)", { shown += ENTRIES_STEP }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun StressBar(stress: Double?) {
    Box(Modifier.height(56.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        if (stress != null) {
            val color = if (stress >= 4) Palette.Tense else if (stress >= 3) Palette.Mixed else Palette.Mint
            Box(
                Modifier.fillMaxWidth(0.6f).height((stress / 5.0 * 56).dp)
                    .background(color, RoundedCornerShape(6.dp)),
            )
        }
    }
}

private const val ENTRIES_STEP = 20

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

@Composable
private fun EntryCard(e: Entry) {
    var confirmDelete by rememberSaveable(e.id) { mutableStateOf(false) }
    val prompt = Repo.byId[e.promptId]
    LhCard {
        Hint(
            listOfNotNull(
                LocalDate.ofEpochDay(e.day).format(dayFormat),
                "mood ${e.mood}".takeIf { e.moodKnown }, "stress ${e.stress}".takeIf { e.stressKnown },
                e.personName ?: e.personRole?.let { if (it == PersonRole.SELF) "me" else it.name.lowercase() },
            ).joinToString(" · "),
        )
        prompt?.let {
            val shown = if (e.followUpOf != null) "Follow-up: ${it.followUp ?: it.text}" else Variety.text(it, e.variant)
            Text(shown, color = Palette.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        e.choice?.let { Text(it, color = Palette.TealDeep, fontSize = 14.sp) }
        if (e.text.isNotBlank()) Text(e.text, color = Palette.Ink, fontSize = 14.sp)
        e.reflection?.let { Hint(it) }
        TagsView(e)
        when (e.landed) {
            true -> Hint("You said this landed.", Palette.TealDeep)
            false -> Hint("You said this wasn't for you.")
            null -> {}
        }
        if (confirmDelete) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Delete for good", { Repo.update { Journal.deleteEntry(it, e.id) } }, Modifier.weight(1f))
                SecondaryButton("Keep", { confirmDelete = false }, Modifier.weight(1f))
            }
        } else {
            SecondaryButton("Delete", { confirmDelete = true })
        }
    }
}
