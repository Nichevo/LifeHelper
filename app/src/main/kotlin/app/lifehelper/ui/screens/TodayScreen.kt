package app.lifehelper.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Library
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.MatchContext
import app.lifehelper.core.Matcher
import app.lifehelper.core.PersonRole
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val people = listOf(
    PersonRole.PARTNER to "Partner",
    PersonRole.FAMILY to "Family",
    PersonRole.FRIEND to "Friend",
    PersonRole.WORK to "Work",
    PersonRole.SELF to "Me",
)

@Composable
fun TodayScreen(wide: Boolean, padding: PaddingValues) {
    val context = LocalContext.current
    val library = remember {
        Library.parse(context.assets.open("library/library.json").bufferedReader().use { it.readText() })
    }
    var mood by rememberSaveable { mutableIntStateOf(3) }
    var stress by rememberSaveable { mutableIntStateOf(3) }
    var who by rememberSaveable { mutableStateOf<PersonRole?>(null) }
    var skips by rememberSaveable { mutableIntStateOf(0) }
    var answer by rememberSaveable { mutableStateOf("") }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }

    val today = LocalDate.now()
    val ranked = remember(stress, who, library) {
        Matcher().rank(library, MatchContext(today = today.toEpochDay(), stress = stress, personRole = who))
    }
    val current = ranked.getOrNull(skips % ranked.size.coerceAtLeast(1))

    val checkIn: @Composable () -> Unit = {
        CheckInCard(mood, { mood = it }, stress, { stress = it }, who, { who = it; skips = 0 })
    }
    val prompt: @Composable () -> Unit = {
        if (current != null) {
            PromptCard(current.item, current.reasons) { skips++; choice = null }
        }
    }
    val answerCard: @Composable () -> Unit = {
        if (current != null) {
            AnswerCard(current.item, answer, { answer = it }, choice, { choice = it })
        }
    }

    val header: @Composable () -> Unit = {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), color = Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("Today", color = Palette.Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }

    if (wide) {
        Row(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                header(); checkIn(); prompt()
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                answerCard()
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            header(); checkIn(); prompt(); answerCard()
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, dark: Boolean = false, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth()
            .background(if (dark) Palette.Night else Palette.Card, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun ScaleRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..5).forEach { n ->
            val on = n == value
            OutlinedButton(
                onClick = { onChange(n) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, if (on) Palette.Teal else Palette.Line),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (on) Palette.Teal else Palette.Card,
                    contentColor = if (on) Palette.Card else Palette.Ink,
                ),
                contentPadding = PaddingValues(0.dp),
            ) { Text("$n", fontWeight = FontWeight.ExtraBold) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInCard(
    mood: Int, onMood: (Int) -> Unit,
    stress: Int, onStress: (Int) -> Unit,
    who: PersonRole?, onWho: (PersonRole?) -> Unit,
) {
    Card {
        Text("How are you arriving?", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        ScaleRow("Mood (1 low, 5 great)", mood, onMood)
        ScaleRow("Stress (1 calm, 5 very stressed)", stress, onStress)
        Text("Who's on your mind?", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            people.forEach { (role, label) ->
                val on = who == role
                OutlinedButton(
                    onClick = { onWho(if (on) null else role) },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.5.dp, if (on) Palette.Teal else Palette.Line),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (on) Palette.TealSoft else Palette.Card,
                        contentColor = if (on) Palette.TealDeep else Palette.Ink,
                    ),
                ) { Text(label, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun PromptCard(item: LibraryItem, reasons: List<String>, onAnotherLens: () -> Unit) {
    Card(dark = true) {
        Text("TODAY'S PROMPT", color = Palette.Mint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(item.text, color = Palette.NightText, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
        if (reasons.isNotEmpty()) {
            Text("Why this one: ${reasons.first()}.", color = Palette.NightMuted, fontSize = 12.5.sp)
        }
        item.source?.let { Text("From: $it", color = Palette.NightMuted, fontSize = 11.5.sp) }
        OutlinedButton(
            onClick = onAnotherLens,
            border = BorderStroke(1.5.dp, Palette.NightMuted),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.NightText),
        ) { Text("Another prompt") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnswerCard(
    item: LibraryItem,
    answer: String, onAnswer: (String) -> Unit,
    choice: String?, onChoice: (String?) -> Unit,
) {
    var savedNote by remember(item.id) { mutableStateOf<String?>(null) }
    Card {
        Text("Your answer", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        if (item.choices.isNotEmpty()) {
            Text("Tap one, or write below.", fontSize = 12.5.sp, color = Palette.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c ->
                    val on = choice == c
                    OutlinedButton(
                        onClick = { onChoice(if (on) null else c) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, if (on) Palette.Teal else Palette.Line),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (on) Palette.TealSoft else Palette.Card,
                            contentColor = if (on) Palette.TealDeep else Palette.Ink,
                        ),
                    ) { Text(c) }
                }
            }
        }
        item.example?.let { Text("Example: $it", fontSize = 12.5.sp, color = Palette.Muted) }
        OutlinedTextField(
            value = answer,
            onValueChange = onAnswer,
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
            placeholder = { Text("A sentence is enough.") },
        )
        Button(
            onClick = { savedNote = "Not stored yet. Saving entries arrives in the next milestone." },
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Save", fontWeight = FontWeight.ExtraBold) }
        savedNote?.let { Text(it, fontSize = 12.5.sp, color = Palette.Muted) }
    }
}
