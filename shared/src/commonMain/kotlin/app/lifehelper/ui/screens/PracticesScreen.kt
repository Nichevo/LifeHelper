package app.lifehelper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import app.lifehelper.ui.ScrollPane
import app.lifehelper.ui.isWide
import app.lifehelper.ui.isVeryWide
import app.lifehelper.ui.tappable
import androidx.compose.foundation.background
import app.lifehelper.ui.SelectChip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.lifehelper.ui.theme.Palette

@Composable
fun PracticesScreen(padding: PaddingValues, openId: String?, onOpen: (String?) -> Unit, onPanic: () -> Unit) {
    val practices = Repo.library.filter { it.type == ItemType.PRACTICE }
    // The list keeps its place; each practice or tool starts at its top.
    val listScroll = rememberScrollState()
    val openScroll = key(openId) { rememberScrollState() }
    if (openId != null) app.lifehelper.ui.PlatformBackHandler { onOpen(null) }
    if (isWide()) {
        // Unfolded or on a PC: the list stays on the left and what you open shows beside it.
        Row(Modifier.fillMaxSize().padding(padding)) {
            ScrollPane(
                Modifier.width(if (isVeryWide()) 380.dp else 320.dp).fillMaxHeight().background(Palette.Card.copy(alpha = 0.45f)),
                state = listScroll, padding = PaddingValues(20.dp),
            ) { PracticeList(practices, openId, onOpen, onPanic) }
            ScrollPane(Modifier.weight(1f).fillMaxHeight(), state = openScroll, padding = PaddingValues(24.dp)) {
                if (openId == null) {
                    LhCard {
                        CardTitle("Pick a tool or a skill")
                        Hint("It opens here, with the list still beside it.")
                    }
                } else {
                    OpenPractice(openId, onOpen)
                }
            }
        }
        return
    }
    ScrollPane(
        Modifier.fillMaxSize().padding(padding),
        state = if (openId == null) listScroll else openScroll,
        padding = PaddingValues(20.dp),
        center = true,
    ) {
        if (openId == null) PracticeList(practices, null, onOpen, onPanic) else OpenPractice(openId, onOpen)
    }
}

@Composable
private fun OpenPractice(openId: String, onOpen: (String?) -> Unit) {
    val open = Repo.byId[openId]
    when {
        openId == TOOL_THOUGHT -> ThoughtRecordScreen(onBack = { onOpen(null) })
        openId == TOOL_CARDS -> ConversationCardsScreen(onBack = { onOpen(null) })
        openId == TOOL_PARTNER -> PartnerQuestionsScreen(onBack = { onOpen(null) })
        openId == TOOL_WORRY_MAP -> WorryMapScreen(onBack = { onOpen(null) })
        openId.startsWith(TOOL_UNPACK) ->
            UnpackScreen(openId.removePrefix(TOOL_UNPACK).removePrefix(":").ifEmpty { null }, onBack = { onOpen(null) })
        open != null -> PracticeDetail(open, onBack = { onOpen(null) })
        else -> Hint("That practice isn't in the library any more.")
    }
}

const val TOOL_THOUGHT = "tool:thought"
const val TOOL_UNPACK = "tool:unpack"
const val TOOL_CARDS = "tool:cards"
const val TOOL_PARTNER = "tool:partner"

@Composable
private fun ToolCard(title: String, text: String, selected: Boolean = false, onClick: () -> Unit) {
    LhCard(Modifier.tappable(onClick), color = if (selected) Palette.TealSoft else null) {
        CardTitle(title)
        Hint(text)
    }
}

/** Which part of the Practices list is showing: tools, skills or learn cards. One at a time keeps it short. */
private val sections = listOf("Tools", "Skills", "Learn")

@Composable
private fun PracticeList(practices: List<LibraryItem>, openId: String?, onOpen: (String?) -> Unit, onPanic: () -> Unit) {
    val state by Repo.state.collectAsState()
    var section by rememberSaveable { mutableStateOf(0) }
    ScreenTitle("Practices", "Short skills to try, and short ideas to learn.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sections.forEachIndexed { i, label -> SelectChip(label, section == i, { section = i }, Modifier.weight(1f), sidePadding = 4.dp) }
    }
    when (section) {
        0 -> {
            ToolCard("Thought record", "Catch a thought, spot the thinking trap, and find a fairer one. About 5 minutes.", openId == TOOL_THOUGHT) { onOpen(TOOL_THOUGHT) }
            ToolCard("Unpack a feeling", "What happened, the story, the body and the urge. Does it fit the facts?", openId?.startsWith(TOOL_UNPACK) == true) { onOpen(TOOL_UNPACK) }
            ToolCard("Conversation cards", "Card decks for talking together. Best unfolded and propped up between you.", openId == TOOL_CARDS) { onOpen(TOOL_CARDS) }
            ToolCard("Questions for ${partnerName(state) ?: "your partner"}", "Send a few this-or-that questions by message, then add the answers to compare.", openId == TOOL_PARTNER) { onOpen(TOOL_PARTNER) }
            ToolCard("Worry map", "Rate how much risks worry you, apart from how likely and how bad. See where worry and risk come apart.", openId == TOOL_WORRY_MAP) { onOpen(TOOL_WORRY_MAP) }
            ToolCard("Panic help", "A calm guide through a panic wave. Also on the home-screen widget.", onClick = onPanic)
            PastUnpacks()
        }
        1 -> practices.forEach { p ->
            val logs = state.practiceLogs.filter { it.practiceId == p.id }
            val rated = logs.mapNotNull { it.helped }
            LhCard(Modifier.tappable { onOpen(p.id) }, color = if (openId == p.id) Palette.TealSoft else null) {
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
        else -> Repo.library.filter { it.type == ItemType.LEARN }.sortedBy { it.title }.forEach { LearnListItem(it) }
    }
}

@Composable
private fun PracticeDetail(p: LibraryItem, onBack: () -> Unit) {
    var finished by rememberSaveable(p.id) { mutableStateOf(false) }
    var helped by rememberSaveable(p.id) { mutableStateOf<Int?>(null) }
    var saved by rememberSaveable(p.id) { mutableStateOf(false) }

    if (!isWide()) SecondaryButton("Back to all practices", onBack)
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
