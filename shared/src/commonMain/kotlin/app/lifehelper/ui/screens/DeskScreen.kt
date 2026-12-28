package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Desk
import app.lifehelper.core.Journal
import app.lifehelper.core.JournalState
import app.lifehelper.core.Learn
import app.lifehelper.core.QuickStack
import app.lifehelper.core.Tone
import app.lifehelper.data.Repo
import app.lifehelper.ui.BackLink
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LocalOnDark
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.LocalQuestionPanel
import app.lifehelper.ui.MePage
import app.lifehelper.ui.MoodLine
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.PaneScrollbar
import app.lifehelper.ui.QuestionText
import app.lifehelper.ui.ScrollPane
import app.lifehelper.ui.Tab
import app.lifehelper.ui.Toolbox
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Gap = 18.dp
private val Corner = RoundedCornerShape(22.dp)

/**
 * The desk is laid out to fill the window, and scrolls instead once the window is shorter than
 * this. Narrower columns wrap more, so they need more height.
 */
private fun deskMinHeight(width: Dp): Dp = if (width < 1240.dp) 860.dp else 780.dp

/**
 * Today on a big PC window: the day's question, the feeling grid, who's on your mind, one
 * pattern, your tools, eight weeks of mood and your last journal note, all in view at once.
 */
@Composable
internal fun DeskScreen(
    state: JournalState,
    today: Long,
    hour: Int,
    padding: PaddingValues,
    onOpenPractice: (String) -> Unit,
    hero: @Composable (Modifier) -> Unit,
    feelings: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val scroll = rememberScrollState()
        val height = maxOf(maxHeight, deskMinHeight(maxWidth))
        val top = 20.dp
        val header = 48.dp
        val bottomRow = (height * 0.235f).coerceIn(196.dp, 300.dp)
        val topRow = height - top * 2 - header - Gap - Gap - bottomRow
        val sides = 26.dp
        // The same width in both rows, so the cards on the right line up.
        val side = (maxWidth - sides * 2 - Gap * 2) * 0.267f
        // In a shorter window the cards on the right hold less, so they still fit.
        val roomy = topRow >= 560.dp
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll).height(height).padding(horizontal = sides, vertical = top),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            DeskHeader(state, today, Modifier.height(header))
            Row(Modifier.fillMaxWidth().height(topRow), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                hero(Modifier.weight(1.25f).fillMaxHeight())
                feelings(Modifier.weight(1f).fillMaxHeight())
                SideCards(topRow, Modifier.width(side).fillMaxHeight()) {
                    MindCard(state, today, max = if (roomy) 3 else 2)
                    PatternCard(state, today)
                    ReachCard(state, today, onOpenPractice, roomy)
                }
            }
            Row(Modifier.fillMaxWidth().height(bottomRow), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                DeskCard(Modifier.weight(1f).fillMaxHeight()) { MoodLine(state, today, Modifier.weight(1f)) }
                JournalCard(state, today, Modifier.width(side).fillMaxHeight())
            }
        }
        PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun DeskHeader(state: JournalState, today: Long, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(
            LocalDate.ofEpochDay(today).format(DateTimeFormatter.ofPattern("EEEE d MMMM")),
            color = Palette.Ink, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
        )
        Box(Modifier.weight(1f)) {
            val problem = Repo.loadError
            val intention = Journal.currentIntention(state, today)
            if (problem != null) Hint(problem, Palette.Tense)
            else if (intention != null) {
                Text("This week: $intention", color = Palette.TealDeep, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.width(260.dp).clip(RoundedCornerShape(50)).background(Palette.Card)
                .tappable { Navigation.jumpOpen.value = true }.padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Go to anything", color = Palette.Muted, fontSize = 13.5.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Text("Ctrl K", color = Palette.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

// ---- The question ----

/**
 * The day's question with a whole dark panel to itself. When the quick questions are done, or
 * put away for the day, it holds something to write about instead.
 *
 * [inNotes] starts a note in the person's own notes app. Without one, [onWriteHere] opens the
 * writing box in the app.
 */
@Composable
internal fun QuestionHero(
    state: JournalState,
    quick: QuickStack.Today,
    today: Long,
    hour: Int,
    chaining: Boolean,
    onChain: (Boolean) -> Unit,
    slotBody: @Composable (QuickStack.Slot) -> Unit,
    prompt: String?,
    promptWhy: String?,
    onAnotherPrompt: () -> Unit,
    inNotes: ((String) -> Unit)?,
    onPromptWritten: () -> Unit,
    onWriteHere: () -> Unit,
    modifier: Modifier,
) {
    val slot = if (quick.paused && !chaining) null else quick.current ?: quick.more?.takeIf { chaining }
    val waiting = if (quick.current != null) quick.total - quick.position + 1 else 0
    val done = slot == null && waiting == 0
    Column(modifier.clip(Corner).background(Palette.Night).padding(horizontal = 30.dp, vertical = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    slot == null -> "Something to write about"
                    slot != quick.current -> "One more"
                    hour < 12 -> "This morning's question"
                    hour < 17 -> "This afternoon's question"
                    else -> "Tonight's question"
                },
                color = Palette.Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            when {
                slot != null -> {
                    val place = if (slot == quick.current) "${quick.position} of ${quick.total}" else "${quick.answeredToday} answered today"
                    Text(place, color = Palette.Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                waiting > 0 -> CornerLink("$waiting quick question${if (waiting == 1) "" else "s"} ›") { Repo.update { QuickStack.resume(it, today) } }
                quick.more != null -> CornerLink("More quick questions ›") { onChain(true) }
            }
        }
        CompositionLocalProvider(LocalOnDark provides true) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val room = maxHeight
                val panel = DpSize(maxWidth, maxHeight)
                key(slot?.item?.id ?: prompt) {
                    val scroll = rememberScrollState()
                    // In the middle of the panel when it fits, from the top and scrolling when it doesn't.
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = room).padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    ) {
                        CompositionLocalProvider(LocalQuestionPanel provides panel) {
                            if (slot != null) {
                                lastReveal(state, today)?.let { Hint(it, Palette.Mint) }
                                SlotIntro(state, slot, today)
                                slotBody(slot)
                            } else {
                                if (done && quick.total > 0) {
                                    Hint((listOf(doneTitle(quick)) + whatTheyAdded(state, today)).joinToString(" "), Palette.NightMuted)
                                }
                                QuestionText(prompt ?: "That's everything for today.")
                                if (prompt != null && promptWhy != null) Hint("Why this one: $promptWhy.")
                            }
                        }
                    }
                    if (scroll.canScrollForward) {
                        // Fades out at the bottom, to show there's more below.
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Palette.Night))))
                    }
                    PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).offset(x = 20.dp).fillMaxHeight())
                }
            }
        }
        HeroActions { narrow ->
            val writeLabel = if (narrow) "Write in Obsidian" else "Write about it in Obsidian"
            when {
                slot != null -> {
                    if (inNotes != null) HeroButton(writeLabel) { inNotes(slot.item.let { if (slot is QuickStack.Slot.FollowUp) it.followUp ?: it.text else it.text }) }
                    HeroLink("Skip") { Repo.update { QuickStack.skip(it, slot, today) } }
                    HeroLink("Done for now") {
                        onChain(false)
                        if (quick.current != null || !chaining) Repo.update { QuickStack.pause(it, today) }
                    }
                }
                prompt != null -> {
                    if (inNotes != null) HeroButton(writeLabel) { inNotes(prompt); onPromptWritten() }
                    else HeroButton("Write about it", onWriteHere)
                    HeroLink("Different question", onAnotherPrompt)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroActions(content: @Composable (narrow: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 500.dp
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (narrow) 0.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) { content(narrow) }
    }
}

@Composable
private fun HeroButton(label: String, onClick: () -> Unit) {
    Text(
        label, color = Palette.Night, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.Mint).tappable(onClick).padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

@Composable
private fun HeroLink(label: String, onClick: () -> Unit) {
    Text(
        label, color = Palette.NightMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).tappable(onClick).padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@Composable
private fun CornerLink(label: String, onClick: () -> Unit) {
    Text(
        label, color = Palette.Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).tappable(onClick),
    )
}

/** The writing box in place of the question, where there's no notes app to write in. */
@Composable
internal fun WritingPanel(modifier: Modifier, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ScrollPane(modifier, maxWidth = Dp.Infinity) {
        BackLink("Today's questions", onBack)
        content()
    }
}

// ---- Beside it ----

@Composable
private fun DeskCard(modifier: Modifier = Modifier, spacing: Dp = 10.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(Corner).background(Palette.Card).padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(spacing), content = content,
    )
}

/**
 * Cards one above the other. The last keeps its own height, the others share out any room left
 * over, and they all scroll together when there isn't enough.
 */
@Composable
private fun SideCards(height: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Layout(content, Modifier.fillMaxWidth().clip(Corner).verticalScroll(scroll).heightIn(min = height)) { cards, constraints ->
            val width = constraints.maxWidth
            val gap = Gap.roundToPx()
            // The last one wraps its tools onto lines, so only measuring it says how tall it is.
            val last = cards.last().measure(Constraints(width, width, 0, Constraints.Infinity))
            val others = cards.dropLast(1)
            val natural = others.map { it.maxIntrinsicHeight(width) }
            val spare = (constraints.minHeight - last.height - natural.sum() - gap * others.size).coerceAtLeast(0) / others.size.coerceAtLeast(1)
            val placed = others.mapIndexed { i, c -> c.measure(Constraints(width, width, natural[i] + spare, Constraints.Infinity)) } + last
            val total = placed.sumOf { it.height } + gap * (cards.size - 1)
            layout(width, maxOf(total, constraints.minHeight)) {
                var y = 0
                placed.forEach { it.place(0, y); y += it.height + gap }
            }
        }
        // Out in the margin, so it never covers a card.
        PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).offset(x = 14.dp).fillMaxHeight())
    }
}

private fun toneTint(tone: Tone?): Pair<Color, Color> = when (tone) {
    Tone.WARM -> Palette.Settled to Palette.SettledInk
    Tone.TENSE -> Palette.WoundUp to Palette.WoundUpInk
    Tone.MIXED -> Palette.LitUp to Palette.LitUpInk
    null -> Palette.Low to Palette.LowInk
}

@Composable
private fun MindCard(state: JournalState, today: Long, max: Int) {
    val minds = remember(state, today, max) { Desk.onYourMind(state, Repo.byId, today, max) }
    DeskCard(Modifier.tappable { Navigation.request.value = Navigation.Me(MePage.WEB) }) {
        CardTitle("On your mind")
        if (minds.isEmpty()) Hint("Tag who you're with when you check in, and the people who come up most show here.")
        minds.forEach { m ->
            val (back, ink) = toneTint(m.tone)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).tappable { Navigation.openMap(m.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).background(back, CircleShape), contentAlignment = Alignment.Center) {
                    Text(m.label.take(1).uppercase(), color = ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(Modifier.weight(1f)) {
                    Text(m.label, color = Palette.Ink, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp)
                    Text(m.text, color = Palette.Muted, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}

@Composable
private fun PatternCard(state: JournalState, today: Long) {
    val f = remember(state, today) { Desk.pattern(state, today) }
    DeskCard(Modifier.tappable { Navigation.request.value = Navigation.Me(MePage.PATTERNS) }) {
        if (f == null) {
            CardTitle("Your patterns")
            Hint("Tag a few days, with Outdoors or Slept badly say, and the app compares them with your other days here.")
            return@DeskCard
        }
        Column {
            CardTitle(Desk.patternTitle(f))
            Hint(Desk.patternBasis(f))
        }
        PatternBar("Those days", f.with, if (f.helps) Palette.SettledDot else Palette.WoundUpDot)
        PatternBar("Other days", f.without, Palette.LowDot)
    }
}

@Composable
private fun PatternBar(label: String, value: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = Palette.Ink, fontSize = 13.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(84.dp))
        Box(Modifier.weight(1f).height(16.dp).background(Palette.Ground, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth((value / 5).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(color, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
        }
        Text("%.1f".format(value), color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReachCard(state: JournalState, today: Long, onOpenPractice: (String) -> Unit, roomy: Boolean) {
    val items = Toolbox.all()
    val tools = Toolbox.withinReach(items, state.settings.pinnedTools, state.settings.recentTools, max = if (roomy) 5 else 2)
    // Chosen once a day, so opening it doesn't swap it for another.
    val idea = remember(today) { Learn.pick(Repo.state.value, Repo.library, today) }
    DeskCard {
        CardTitle("Within reach")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            tools.forEach { t ->
                Text(
                    t.title, color = t.need.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(t.need.tint).tappable { Toolbox.open(t) }.padding(horizontal = 13.dp, vertical = 9.dp),
                )
            }
        }
        if (roomy) idea?.let { card ->
            Text(
                "Today's idea: ${card.title} ›", color = Palette.TealDeep, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).tappable {
                    Repo.update { Journal.markShown(it, card.id, today) }
                    onOpenPractice(card.id)
                }.padding(vertical = 2.dp),
            )
        }
    }
}

/** "Today", "Yesterday", "Saturday" or "12 December". */
internal fun dayWord(day: Long, today: Long): String = when (today - day) {
    0L -> "Today"
    1L -> "Yesterday"
    in 2L..6L -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEEE"))
    else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMMM"))
}

@Composable
private fun JournalCard(state: JournalState, today: Long, modifier: Modifier) {
    val platform = LocalPlatform.current
    val note = platform.lastNote()
    val entry = remember(state.entries) { state.entries.filter { it.text.isNotBlank() }.maxByOrNull { it.createdAt } }
    DeskCard(modifier) {
        CardTitle("Last in your journal")
        val (text, from) = when {
            note != null -> note.text to "${dayWord(note.day, today)}, from Obsidian"
            entry != null -> entry.text to "${dayWord(entry.day, today)}, written here"
            else -> null to null
        }
        if (text == null) {
            Hint(if (platform.hasNotes) "Show the app where your Obsidian notes are, and the newest one shows here." else "What you write shows here.")
            Spacer(Modifier.weight(1f))
            if (platform.hasNotes) DeskLink("Choose the folder") { Navigation.request.value = Navigation.Me(MePage.NOTES) }
            return@DeskCard
        }
        Text(text, color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 21.sp, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Hint(from!!, modifier = Modifier.weight(1f))
            DeskLink("Open it") {
                Navigation.journalNote.value = null
                Navigation.request.value = if (note != null) Navigation.GoTab(Tab.JOURNAL) else Navigation.Me(MePage.ENTRIES)
            }
        }
    }
}

@Composable
internal fun DeskLink(label: String, onClick: () -> Unit) {
    Text(
        label, color = Palette.TealDeep, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).tappable(onClick).padding(vertical = 2.dp),
    )
}
