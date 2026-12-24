package app.lifehelper.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ItemType
import app.lifehelper.core.Journal
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.Patterns
import app.lifehelper.core.PracticeLog
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LearnListItem
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.ScaleRow
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.TOOL_WORRY_MAP
import app.lifehelper.ui.WorryMapScreen
import app.lifehelper.ui.theme.Palette

@Composable
fun PracticesScreen(padding: PaddingValues, openId: String?, onOpen: (String?) -> Unit, onPanic: () -> Unit) {
    val practices = Repo.library.filter { it.type == ItemType.PRACTICE }
    val open = openId?.let { Repo.byId[it] }
    // The list keeps its place; each practice or tool starts at its top.
    val listScroll = rememberScrollState()
    val openScroll = key(openId) { rememberScrollState() }
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(if (openId == null) listScroll else openScroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (openId != null) BackHandler { onOpen(null) }
        when {
            openId == TOOL_THOUGHT -> ThoughtRecordScreen(onBack = { onOpen(null) })
            openId == TOOL_CARDS -> ConversationCardsScreen(onBack = { onOpen(null) })
            openId == TOOL_PARTNER -> PartnerQuestionsScreen(onBack = { onOpen(null) })
            openId == TOOL_WORRY_MAP -> WorryMapScreen(onBack = { onOpen(null) })
            openId != null && openId.startsWith(TOOL_UNPACK) ->
                UnpackScreen(openId.removePrefix(TOOL_UNPACK).removePrefix(":").ifEmpty { null }, onBack = { onOpen(null) })
            open != null -> PracticeDetail(open, onBack = { onOpen(null) })
            else -> PracticeList(practices, onOpen, onPanic)
        }
    }
}

const val TOOL_THOUGHT = "tool:thought"
const val TOOL_UNPACK = "tool:unpack"
const val TOOL_CARDS = "tool:cards"
const val TOOL_PARTNER = "tool:partner"

@Composable
private fun ToolCard(title: String, text: String, onClick: () -> Unit) {
    LhCard(Modifier.clickable(onClick = onClick)) {
        CardTitle(title)
        Hint(text)
    }
}

@Composable
private fun PracticeList(practices: List<LibraryItem>, onOpen: (String?) -> Unit, onPanic: () -> Unit) {
    val state by Repo.state.collectAsState()
    ScreenTitle("Practices", "Short skills to try, and short ideas to learn.")
    CardTitle("Tools")
    ToolCard("Thought record", "Catch a thought, spot the thinking trap, and find a fairer one. About 5 minutes.") { onOpen(TOOL_THOUGHT) }
    ToolCard("Unpack a feeling", "What happened, the story, the body and the urge. Does it fit the facts?") { onOpen(TOOL_UNPACK) }
    ToolCard("Conversation cards", "Card decks for talking together. Best unfolded and propped up between you.") { onOpen(TOOL_CARDS) }
    ToolCard("Questions for ${partnerName(state) ?: "your partner"}", "Send a few this-or-that questions by message, then add the answers to compare.") { onOpen(TOOL_PARTNER) }
    ToolCard("Worry map", "Rate how much risks worry you, apart from how likely and how bad. See where worry and risk come apart.") { onOpen(TOOL_WORRY_MAP) }
    ToolCard("Panic help", "A calm guide through a panic wave. Also on the home-screen widget.", onPanic)
    PastUnpacks()
    CardTitle("Skills")
    practices.forEach { p ->
        val logs = state.practiceLogs.filter { it.practiceId == p.id }
        val rated = logs.mapNotNull { it.helped }
        LhCard(Modifier.clickable { onOpen(p.id) }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardTitle(p.title ?: p.text, modifier = Modifier.weight(1f))
                p.minutes?.let { Hint("$it min") }
            }
            Hint(p.text)
            if (logs.isNotEmpty()) {
                val avg = if (rated.isEmpty()) "" else " · helped ${"%.1f".format(rated.average())}/5"
                Hint("Done ${logs.size} time${if (logs.size == 1) "" else "s"}$avg", Palette.TealDeep)
            }
        }
    }
    CardTitle("Learn")
    Repo.library.filter { it.type == ItemType.LEARN }.sortedBy { it.title }.forEach { LearnListItem(it) }
}

@Composable
private fun PracticeDetail(p: LibraryItem, onBack: () -> Unit) {
    var finished by rememberSaveable(p.id) { mutableStateOf(false) }
    var helped by rememberSaveable(p.id) { mutableStateOf<Int?>(null) }
    var saved by rememberSaveable(p.id) { mutableStateOf(false) }

    SecondaryButton("Back to all practices", onBack)
    ScreenTitle(p.title ?: "Practice", listOfNotNull(p.minutes?.let { "About $it minute${if (it == 1) "" else "s"}" }, "based on ${Patterns.approachLabel(p.approach)}").joinToString(", ").replaceFirstChar { it.uppercase() })
    LhCard {
        Hint(p.text)
    }
    LhCard {
        CardTitle("Steps")
        p.steps.forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${i + 1}", color = Palette.Teal, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(step, color = Palette.Ink, fontSize = 15.sp)
            }
        }
    }
    when {
        saved -> LhCard(dark = true) {
            CardTitle("Logged. Nice work.", Palette.NightText)
            Hint("Your ratings shape what the weekly review suggests and what shows under What helps you.", Palette.NightMuted)
        }
        !finished -> PrimaryButton("I did it", { finished = true }, Modifier.fillMaxWidth())
        else -> LhCard {
            ScaleRow("How much did it help? (1 not at all, 5 a lot)", helped) { helped = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Save", {
                    val now = System.currentTimeMillis()
                    Repo.update { Journal.logPractice(it, PracticeLog(p.id, Repo.today(), now, helped)) }
                    saved = true
                }, Modifier.weight(1f))
                SecondaryButton("Skip rating", {
                    val now = System.currentTimeMillis()
                    Repo.update { Journal.logPractice(it, PracticeLog(p.id, Repo.today(), now, null)) }
                    saved = true
                }, Modifier.weight(1f))
            }
        }
    }
}
