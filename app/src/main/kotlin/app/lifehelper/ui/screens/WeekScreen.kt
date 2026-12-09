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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Entry
import app.lifehelper.core.Variety
import app.lifehelper.core.Journal
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.TagsView
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun WeekScreen(padding: PaddingValues, onOpenPractice: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val week = state.entries.filter { it.day in (today - 6)..today }
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("This week", "Last 7 days")
        LhCard(dark = true) {
            CardTitle("${Journal.daysAnsweredThisWeek(state, today)} of 7 days answered", Palette.NightText)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in (today - 6)..today) {
                    val dayEntries = week.filter { it.day == d }
                    val stress = dayEntries.map { it.stress }.average().takeIf { dayEntries.isNotEmpty() }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        StressBar(stress)
                        Text(
                            LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            color = Palette.NightMuted, fontSize = 12.sp,
                        )
                    }
                }
            }
            Hint("Bar height is stress (taller is more). Empty days have no bar.", Palette.NightMuted)
            if (week.isNotEmpty()) {
                val m = week.map { it.mood }.average()
                val s = week.map { it.stress }.average()
                Hint("Average mood ${"%.1f".format(m)} · average stress ${"%.1f".format(s)}", Palette.NightText)
            }
            val practices = state.practiceLogs.count { it.day in (today - 6)..today }
            if (practices > 0) Hint("Practices done: $practices", Palette.NightText)
        }

        WeeklyReviewCard(onOpenPractice)

        CardTitle("Your entries")
        val history = Journal.history(state)
        if (history.isEmpty()) Hint("Nothing saved yet. Your answers from Today show up here.")
        history.forEach { EntryCard(it) }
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

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

@Composable
private fun EntryCard(e: Entry) {
    var confirmDelete by rememberSaveable(e.id) { mutableStateOf(false) }
    val prompt = Repo.byId[e.promptId]
    LhCard {
        Hint(
            listOfNotNull(
                LocalDate.ofEpochDay(e.day).format(dayFormat),
                "mood ${e.mood}", "stress ${e.stress}",
                e.personName ?: e.personRole?.name?.lowercase(),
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
