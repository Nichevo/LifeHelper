package app.lifehelper.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Estimate
import app.lifehelper.core.JournalNotes
import app.lifehelper.core.JournalNotes.Note
import app.lifehelper.core.JournalPage
import app.lifehelper.core.JournalPage.Kind
import app.lifehelper.core.JournalState
import app.lifehelper.core.Lenses
import app.lifehelper.core.NoteReading
import app.lifehelper.core.Quadrant
import app.lifehelper.core.Safety
import app.lifehelper.data.Repo
import app.lifehelper.ui.Hint
import app.lifehelper.ui.JournalShelf
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.MePage
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.Need
import app.lifehelper.ui.PaneScrollbar
import app.lifehelper.ui.SafetyDialog
import app.lifehelper.ui.Tab
import app.lifehelper.ui.isVeryWide
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/** A shade under the page, so the note in the middle stands out from the list beside it. */
private val Shelf = Color(0xFFE2E8EB)

/** Notes listed under the calendar. Older ones are a click on their day away. */
private const val LISTED = 60

/**
 * The person's own journal on the PC. They write in Obsidian; this follows along, showing what
 * the note was read as and what goes with it. In a window beside Obsidian only that part shows,
 * since the note itself is right there.
 */
@Composable
internal fun JournalScreen(padding: PaddingValues, onOpenPractice: (String) -> Unit) {
    val shelf = LocalPlatform.current.journal()
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = System.currentTimeMillis() } }

    val notes = remember(shelf, today) { shelf?.let { JournalPage.shelf(it.notes, today) }.orEmpty() }
    val newest = remember(shelf, today, now / 60_000) { shelf?.let { JournalPage.current(it.notes, today, System.currentTimeMillis()) } }
    val path by Navigation.journalNote.collectAsState()
    val note = path?.let { p -> notes.firstOrNull { it.path == p } } ?: newest
    val pick = { n: Note? -> Navigation.journalNote.value = n?.path?.takeIf { it != newest?.path } }

    if (shelf == null || note == null) return NoJournal(shelf, padding)
    val reading = remember(note, state.noteReadings, state.profile.people) { JournalNotes.readingNow(note, state) }
    val page = Page(state, shelf, notes, note, reading, today, now, follows = note.path == newest?.path, pick, onOpenPractice)
    if (isVeryWide()) BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val left = (maxWidth * 0.18f).coerceIn(236.dp, 330.dp)
        val right = (maxWidth * 0.23f).coerceIn(290.dp, 420.dp)
        Row(Modifier.fillMaxSize()) {
            NoteList(page, Modifier.width(left).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().background(Palette.Card)) {
                NotePage(page, Modifier.weight(1f).fillMaxWidth())
                ReadAs(page, Modifier.fillMaxWidth())
            }
            ScrollColumn(note.path, Modifier.width(right).fillMaxHeight().background(Palette.Ground)) { Beside(page) }
        }
    } else ScrollColumn(note.path, Modifier.fillMaxSize().padding(padding).background(Palette.Ground)) {
        SmallHeader(page)
        Beside(page)
    }
}

/** Everything the parts of the screen share. */
private class Page(
    val state: JournalState, val shelf: JournalShelf, val notes: List<Note>, val note: Note, val reading: NoteReading, val today: Long, val now: Long,
    /** Whether this is the newest note, so it changes as they write. */
    val follows: Boolean,
    val pick: (Note?) -> Unit, val onOpenPractice: (String) -> Unit,
) {
    val people get() = state.profile.people

    fun correct(change: (NoteReading) -> NoteReading) = Repo.update { JournalNotes.correct(it, JournalNotes.readingNow(note, it), change) }
}

@Composable
private fun NoJournal(shelf: JournalShelf?, padding: PaddingValues) {
    Box(Modifier.fillMaxSize().padding(padding).background(Palette.Ground).padding(28.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val (title, text) = when {
                shelf == null -> "Keep writing in Obsidian" to "Show the app where your notes are, and this page follows along: what each note was read as, when you've been here before, and what might help. Your notes are only read, never changed."
                shelf.problem != null -> "Can't read your notes" to shelf.problem
                shelf.reading -> "Reading your notes" to "This takes a moment the first time."
                else -> "No notes yet" to "Notes you write in Obsidian show up here within a few seconds of being saved."
            }
            Text(title, color = Palette.Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(text, color = Palette.Muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
            if (shelf == null || !shelf.reading) NotesButton(if (shelf == null) "Choose the folder" else "Journal notes settings", main = shelf == null) { Navigation.request.value = Navigation.Me(MePage.NOTES) }
        }
    }
}

@Composable
private fun ScrollColumn(at: Any, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = key(at) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 28.dp, vertical = 26.dp), verticalArrangement = Arrangement.spacedBy(20.dp), content = content)
        PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

// ---- Which note ----

@Composable
private fun NoteList(page: Page, modifier: Modifier) {
    val scroll = rememberScrollState()
    val read = remember(page.state.noteReadings) { page.state.noteReadings.associateBy { it.id } }
    Column(modifier.background(Shelf).padding(vertical = 22.dp)) {
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Month(page)
                Spacer(Modifier.height(10.dp))
                page.notes.take(LISTED).forEach { n ->
                    key(n.path) {
                        val on = n.path == page.note.path
                        val r = read[JournalNotes.readingId(n.path)]
                        val title = remember(n) { JournalPage.title(n) }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Palette.Card else Color.Transparent)
                                .semantics { selected = on }.tappable { page.pick(n) }.padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Canvas(Modifier.padding(top = 2.dp).size(13.dp)) { toneMark(center, 4.5.dp.toPx(), r?.tags?.tone) }
                            Column(Modifier.weight(1f)) {
                                Text(dayWord(JournalNotes.dayOf(n), page.today) + if (r?.off == true) " · left out" else "", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
                                Text(title, color = Palette.Ink, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        Hint("Day colours are your check-ins. A dot is a note.", modifier = Modifier.padding(start = 26.dp, end = 16.dp, top = 12.dp))
    }
}

/** The month, coloured by how each day's check-ins felt. A day with notes opens the newest of them. */
@Composable
private fun Month(page: Page) {
    val day = JournalNotes.dayOf(page.note)
    // Turning to another month doesn't leave the note, and picking a note turns to its month.
    var shown by remember(day) { mutableLongStateOf(day) }
    val weeks = remember(shown, page.state.feelings, page.notes) { JournalPage.month(page.state, page.notes, shown) }
    val first = LocalDate.ofEpochDay(shown).withDayOfMonth(1)
    val sameYear = first.year == LocalDate.ofEpochDay(page.today).year
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(first.format(DateTimeFormatter.ofPattern(if (sameYear) "MMMM" else "MMMM yyyy")), color = Palette.Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
            MonthStep("‹", "The month before") { shown = first.minusMonths(1).toEpochDay() }
            if (first.plusMonths(1).toEpochDay() <= page.today) MonthStep("›", "The month after") { shown = first.plusMonths(1).toEpochDay() } else Spacer(Modifier.width(30.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, color = Palette.Muted, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                week.forEach { d ->
                    if (d == null) { Spacer(Modifier.weight(1f)); return@forEach }
                    val (back, ink) = areaColors(d.area)
                    val on = d.day == day
                    val open = page.notes.firstOrNull { JournalNotes.dayOf(it) == d.day }
                    val date = LocalDate.ofEpochDay(d.day)
                    Column(
                        Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp)).background(if (d.area == null) Color.Transparent else back)
                            .then(if (on) Modifier.border(2.dp, Palette.Teal, RoundedCornerShape(8.dp)) else Modifier)
                            .then(if (open != null) Modifier.tappable { page.pick(open) } else Modifier)
                            .semantics {
                                selected = on
                                contentDescription = listOfNotNull(date.format(DateTimeFormatter.ofPattern("d MMMM")), d.area?.lower, if (d.notes > 0) "${d.notes} note${if (d.notes == 1) "" else "s"}" else null).joinToString(", ")
                            },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${date.dayOfMonth}", color = if (d.area == null) Palette.Muted else ink, fontSize = 12.5.sp, lineHeight = 15.sp, fontWeight = if (d.notes > 0 || on) FontWeight.ExtraBold else FontWeight.Normal)
                        Box(Modifier.padding(top = 1.dp).size(4.dp).clip(CircleShape).background(if (d.notes > 0) (if (d.area == null) Palette.Muted else ink) else Color.Transparent))
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthStep(sign: String, what: String, onClick: () -> Unit) {
    Text(
        sign, color = Palette.Muted, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.width(30.dp).clip(RoundedCornerShape(8.dp)).semantics { contentDescription = what }.tappable(onClick).padding(vertical = 2.dp),
    )
}

/** The back and the text colour for how a day, or a feeling, sits on the grid. */
private fun areaColors(area: Quadrant?): Pair<Color, Color> = when (area) {
    Quadrant.WOUND_UP -> Palette.WoundUp to Palette.WoundUpInk
    Quadrant.LIT_UP -> Palette.LitUp to Palette.LitUpInk
    Quadrant.LOW -> Palette.Low to Palette.LowInk
    Quadrant.SETTLED -> Palette.Settled to Palette.SettledInk
    null -> Palette.Ground to Palette.Muted
}

private fun kindColors(kind: Kind, id: String): Pair<Color, Color> = when (kind) {
    Kind.PERSON -> Palette.Settled to Palette.SettledInk
    Kind.FEELING -> areaColors(JournalPage.quadrantOf(id))
    Kind.TOPIC -> Need.FEELING.tint to Need.FEELING.ink
    Kind.HABIT -> Palette.LitUp to Palette.LitUpInk
}

// ---- The note ----

private fun savedAgo(saved: Long, now: Long): String {
    val s = (now - saved) / 1000
    return when {
        s < 45 -> "a few seconds ago"
        s < 90 -> "a minute ago"
        s < 3600 -> "${(s + 30) / 60} minutes ago"
        s < 5400 -> "an hour ago"
        else -> "${(s + 1800) / 3600} hours ago"
    }
}

/** Whether the app is keeping up with this note, or which day it's from. */
@Composable
private fun Following(page: Page, modifier: Modifier) {
    val day = JournalNotes.dayOf(page.note)
    val fresh = page.follows && page.note.savedAt > page.now - 12 * 3_600_000L
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (page.follows) Box(Modifier.size(9.dp).clip(CircleShape).background(Palette.SettledDot))
        Hint(
            when {
                fresh -> "Following along. Saved in Obsidian ${savedAgo(page.note.savedAt, page.now)}"
                page.follows -> "Your newest note, from ${dayWord(day, page.today).let { if (page.today - day < 2) it.lowercase() else it }}"
                else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
            },
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!page.follows) DeskLink("Back to the newest") { page.pick(null) }
    }
}

@Composable
private fun NotePage(page: Page, modifier: Modifier) = BoxWithConstraints(modifier) {
    val scroll = key(page.note.path) { rememberScrollState() }
    val roomy = maxWidth >= 700.dp
    val sides = if (roomy) 44.dp else 28.dp
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = sides, vertical = if (roomy) 38.dp else 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 740.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (roomy) 26.dp else 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Following(page, Modifier.weight(1f))
                OpenButton(page)
            }
            NoteText(page, if (roomy) 18.5.sp else 16.5.sp)
        }
    }
    PaneScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
}

@Composable
private fun OpenButton(page: Page) = Text(
    "Open in Obsidian", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
    modifier = Modifier.clip(CircleShape).background(Palette.Night).tappable { page.shelf.open(page.note) }.padding(horizontal = 18.dp, vertical = 11.dp),
)

/** The note to read, with the words the app went by marked. It can be selected and copied, not changed. */
@Composable
private fun NoteText(page: Page, size: TextUnit) {
    val blocks = remember(page.note, page.reading, page.people) { JournalPage.blocks(page.note, page.reading, page.people) }
    val title = remember(page.note) { JournalPage.title(page.note) }
    SelectionContainer {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(size.value.dp)) {
            Text(title, color = Palette.Ink, fontSize = size * 1.85f, lineHeight = size * 2.2f, fontWeight = FontWeight.ExtraBold)
            blocks.forEach { b ->
                when (b.shape) {
                    JournalPage.Shape.HEADING -> Text(b.text, color = Palette.Ink, fontSize = size * 1.15f, lineHeight = size * 1.5f, fontWeight = FontWeight.ExtraBold)
                    JournalPage.Shape.TEXT -> Marked(b, size)
                    JournalPage.Shape.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.padding(top = (size.value * 0.72f).dp).size(6.dp).clip(CircleShape).background(Palette.Muted))
                        Marked(b, size)
                    }
                    JournalPage.Shape.QUOTE -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(Palette.Line))
                        Marked(b, size)
                    }
                }
            }
        }
    }
}

@Composable
private fun Marked(b: JournalPage.Block, size: TextUnit) {
    var layout by remember(b) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        b.text, color = Palette.Ink, fontSize = size, lineHeight = size * 1.75f, onTextLayout = { layout = it },
        modifier = Modifier.drawBehind {
            val l = layout ?: return@drawBehind
            val tall = size.toPx() * 1.35f
            b.marks.forEach { m ->
                if (m.to > l.layoutInput.text.length) return@forEach
                // One rounded box for each line the words run over.
                (l.getLineForOffset(m.from)..l.getLineForOffset(m.to - 1)).forEach { line ->
                    val from = l.getHorizontalPosition(maxOf(m.from, l.getLineStart(line)), true)
                    val last = minOf(m.to, l.getLineEnd(line, visibleEnd = true))
                    val to = l.getBoundingBox(last - 1).right
                    val middle = (l.getLineTop(line) + l.getLineBottom(line)) / 2
                    drawRoundRect(kindColors(m.kind, m.id).first, Offset(from - 3.dp.toPx(), middle - tall / 2), Size(to - from + 6.dp.toPx(), tall), CornerRadius(5.dp.toPx()))
                }
            }
        },
    )
}

/** In a window beside Obsidian, the note's name and what it was read as. Its text is one click away. */
@Composable
private fun ColumnScope.SmallHeader(page: Page) {
    var showing by rememberSaveable { mutableStateOf(false) }
    val title = remember(page.note) { JournalPage.title(page.note) }
    val at = page.notes.indexOfFirst { it.path == page.note.path }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Following(page, Modifier.fillMaxWidth())
        if (!showing) Text(title, color = Palette.Ink, fontSize = 25.sp, lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            DeskLink(if (showing) "Hide the note" else "Show the note") { showing = !showing }
            DeskLink("Open in Obsidian") { page.shelf.open(page.note) }
            page.notes.getOrNull(at + 1)?.takeIf { at >= 0 }?.let { DeskLink("Earlier note") { page.pick(it) } }
        }
    }
    if (showing) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.Card).padding(24.dp)) { NoteText(page, 16.sp) }
    ReadAs(page, Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)))
}

// ---- What it was read as ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadAs(page: Page, modifier: Modifier) = BoxWithConstraints(modifier.background(Palette.Card)) {
    val chips = remember(page.note, page.reading, page.people) { JournalPage.chips(page.note, page.reading, page.people) }
    var fixing by remember(page.note.path) { mutableStateOf(false) }
    val out = page.reading.off
    // With less room, what can be done about it goes under the chips.
    val narrow = maxWidth < 640.dp
    val actions = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (out) DeskLink("Put it back") { Repo.update { JournalNotes.restoreReading(it, page.reading.id) } }
            else {
                DeskLink(if (fixing) "Done" else "Fix this") { fixing = !fixing }
                if (!fixing) Text(
                    "Leave this note out", color = Palette.Muted, fontSize = 13.sp, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).tappable { Repo.update { JournalNotes.leaveOut(it, page.reading) } }.padding(vertical = 2.dp),
                )
            }
        }
    }
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
        Column(Modifier.padding(horizontal = if (narrow) 22.dp else 28.dp, vertical = if (narrow) 14.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val gap = if (narrow) 6.dp else 8.dp
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(if (out) "Left out" else "Read as", color = Palette.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(end = 4.dp))
                    if (out) Hint("Nothing in the app goes by this note.")
                    else if (chips.isEmpty()) Hint(if (fixing) "Pick what it's about below." else "Nothing picked out yet.")
                    chips.forEach { c ->
                        ReadChip(c, sign = if (fixing && c.kind != Kind.PERSON) "×" else null, small = narrow) {
                            if (fixing) { if (c.kind != Kind.PERSON) page.correct { JournalPage.set(it, c, false) } }
                            else if (c.kind == Kind.PERSON) Navigation.openMap(c.id)
                            else if (c.kind == Kind.TOPIC) Navigation.openMap("topic:${c.id}")
                            else fixing = true
                        }
                    }
                }
                if (!narrow) actions()
            }
            if (fixing && !out) {
                val more = remember(page.reading) { JournalPage.addable(page.reading) }
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Kind.FEELING to "Feelings", Kind.TOPIC to "What it's about", Kind.HABIT to "Thinking habits").forEach { (kind, name) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Hint(name, modifier = Modifier.width(110.dp).padding(top = 7.dp))
                            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                more.filter { it.kind == kind }.forEach { c -> ReadChip(c, sign = "+", off = true, small = narrow) { page.correct { JournalPage.set(it, c, true) } } }
                            }
                        }
                    }
                }
            }
            if (narrow) actions()
        }
    }
}

@Composable
private fun ReadChip(c: JournalPage.Chip, sign: String?, off: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    val (back, ink) = kindColors(c.kind, c.id)
    Text(
        when (sign) { null -> c.label; "+" -> "+ ${c.label}"; else -> "${c.label}  $sign" },
        color = if (off) Palette.Muted else ink, fontSize = if (small) 12.5.sp else 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(if (off) Palette.Ground else back).tappable(onClick).padding(horizontal = if (small) 10.dp else 13.dp, vertical = if (small) 5.dp else 7.dp),
    )
}

// ---- Beside it ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Beside(page: Page) {
    val (state, note, reading) = Triple(page.state, page.note, page.reading)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Beside what you wrote", color = Palette.Ink, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.ExtraBold)
        Hint(if (page.follows) "Changes each time Obsidian saves. Worked out on this PC." else "Worked out on this PC.")
    }
    if (reading.off) return Said("You left this note out, so there's nothing beside it.")

    val worry = remember(note) { Safety.check(JournalNotes.body(note.text)) }
    if (worry != Safety.Level.NONE) {
        var asking by remember(note.path) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.WoundUp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (worry == Safety.Level.URGENT) "You don't have to handle this alone" else "Some support, if it helps", color = Palette.WoundUpInk, fontSize = 15.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
            Said(if (worry == Safety.Level.URGENT) "What you wrote sounds really hard. There are people you can talk to right now." else "What you wrote mentions something that may not be safe. Talking to someone trained can help.")
            NotesButton("Who to call or text", main = true) { asking = true }
        }
        if (asking) SafetyDialog(worry) { asking = false }
        // Patterns and skills can wait for another day.
        if (worry == Safety.Level.URGENT) return
    }

    val before = remember(note, reading, page.notes, state.noteReadings, state.entries) { JournalPage.before(note, reading, page.notes, state) }
    val estimates = remember(state) { Lenses.estimates(state, Repo.byId, page.today) }
    val known = remember(note, reading, estimates) { JournalPage.known(note, reading, estimates, state) }
    val closer = remember(note, reading) { if (worry == Safety.Level.NONE) JournalPage.closer(note, reading) else null }
    val repeat = remember(note, reading, page.notes, state.noteReadings, state.entries) { JournalPage.repeat(note, reading, page.notes, state) }
    val next = remember(reading, state.practiceLogs) { JournalPage.next(reading, state, Repo.byId) }

    before?.let { b ->
        Part("You've been here before") {
            Said("“${b.quote}”")
            Hint("${dayWord(b.day, page.today)}, ${b.also}.")
            DeskLink(if (b.path != null) "Read that note" else "Open that day") {
                val there = b.path?.let { p -> page.notes.firstOrNull { it.path == p } }
                if (there != null) page.pick(there) else { Navigation.timelineDay.value = b.day; Navigation.request.value = Navigation.GoTab(Tab.TIMELINE) }
            }
        }
    }
    known?.let { FromProfiles(page, it, estimates[it.dim]) }
    closer?.takeIf { it.words.isNotEmpty() }?.let { c ->
        Part("A closer word than ${c.said}?") {
            FlowRow(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                c.words.forEach { w ->
                    val (back, ink) = areaColors(w.quadrant)
                    val on = w == c.picked
                    Text(
                        w.word, color = if (on) Color.White else ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(if (on) Palette.Teal else back).semantics { selected = on }
                            .tappable { page.correct { JournalPage.pick(it, c, w) } }.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            c.picked?.let { Said(it.blurb, Modifier.padding(top = 4.dp)); Hint("What can help: ${it.helps.replaceFirstChar { ch -> ch.lowercase() }}.") }
        }
    }
    repeat?.let { r ->
        Part("It keeps coming up") {
            Said(r.text)
            LastMonth(r.days, JournalNotes.dayOf(note), Modifier.padding(top = 4.dp).widthIn(max = 460.dp).fillMaxWidth().height(20.dp))
        }
    }
    next?.let { n ->
        Part("When you've finished") {
            Column(
                Modifier.padding(top = 3.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Night).tappable { page.onOpenPractice(n.item.id) }.padding(horizontal = 18.dp, vertical = 15.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(n.item.title ?: n.item.text, color = Palette.NightText, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                val helped = n.helped?.takeIf { it >= 4 }?.let { "helped before" }
                Text(listOfNotNull(n.why, helped, n.item.minutes?.let { "$it min" }).joinToString(" · "), color = Palette.NightMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
        }
    }
    if (before == null && known == null && closer == null && repeat == null && next == null) {
        Said("Nothing goes with this one yet. It fills in as you write more and answer questions.")
    }
}

@Composable
private fun FromProfiles(page: Page, known: JournalPage.Known, estimate: Estimate?) = Part("From your profiles") {
    Said(known.text)
    when (known.said) {
        null -> {
            if (known.early) Hint("An early guess, so your answer helps.")
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NotesButton("That fits") { page.correct { JournalPage.fits(it, known, estimate, yes = true) } }
                NotesButton("Not this time") { page.correct { JournalPage.fits(it, known, estimate, yes = false) } }
            }
        }
        else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Hint(if (known.said == true) "You said this fits." else "You said not this time.")
            DeskLink("Change") { page.correct { it.copy(fits = it.fits - known.dim) } }
        }
    }
}

/** The last month as a row of days, with the ones it came up on filled in. */
@Composable
private fun LastMonth(days: List<Long>, last: Long, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = "${days.size} days in the last ${JournalPage.REPEAT_DAYS}" }) {
        val step = size.width / JournalPage.REPEAT_DAYS
        val on = days.toSet()
        repeat(JournalPage.REPEAT_DAYS) { i ->
            val at = Offset(step * (i + 0.5f), size.height / 2)
            if (last - JournalPage.REPEAT_DAYS + 1 + i in on) drawCircle(Palette.Teal, minOf(step * 0.46f, 6.dp.toPx()), at)
            else drawCircle(Palette.Line, minOf(step * 0.25f, 2.5.dp.toPx()), at)
        }
    }
}

@Composable
private fun NotesButton(label: String, main: Boolean = false, onClick: () -> Unit) = Text(
    label, color = if (main) Color.White else Palette.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (main) Palette.Teal else Palette.Card).tappable(onClick).padding(horizontal = 16.dp, vertical = 10.dp),
)
