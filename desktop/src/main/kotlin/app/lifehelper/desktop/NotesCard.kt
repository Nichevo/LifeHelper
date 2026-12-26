package app.lifehelper.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.JournalLink
import app.lifehelper.core.JournalNotes
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.ProfileLogic
import app.lifehelper.core.Tagger
import app.lifehelper.core.Tone
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.theme.Palette
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.swing.JFileChooser

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

private fun roleLabel(role: PersonRole?): String = when (role) {
    PersonRole.PARTNER -> "Partner"
    PersonRole.FAMILY -> "Family"
    PersonRole.FRIEND -> "Friends"
    PersonRole.WORK -> "Work"
    else -> "Someone"
}

private fun whoLabel(l: JournalLink) = l.personName ?: roleLabel(l.personRole)

private fun toneLabel(t: Tone?) = when (t) {
    Tone.WARM -> "warm"
    Tone.TENSE -> "tense"
    Tone.MIXED -> "mixed"
    null -> "no clear tone"
}

/** A folder chooser, since Windows' own file dialog can't pick a folder. Null if cancelled. */
private fun pickFolder(parent: Frame?, start: File?): File? {
    val c = JFileChooser(start ?: File(System.getProperty("user.home")))
    c.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    c.dialogTitle = "Choose your Obsidian vault"
    return if (c.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) c.selectedFile else null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalNotesCard(platform: DesktopPlatform) {
    val state by Repo.state.collectAsState()
    val view by Notes.view.collectAsState()
    val ai by platform.ollama.state.collectAsState()
    // Changes from the phone, or a person added here, change what the notes suggest. So does the AI starting.
    LaunchedEffect(state.profile.people, state.journalLinks, state.settings.useOnDeviceModel, ai) { Notes.refresh() }
    LaunchedEffect(view.folder) {
        if (view.folder != null && !view.reading && System.currentTimeMillis() - view.readAt > REREAD_MS) Notes.read()
    }
    var groupsShown by remember { mutableIntStateOf(GROUPS) }
    // Changes the person made to a suggestion before adding it.
    val edits = remember { mutableStateMapOf<String, JournalLink>() }
    // Groups opened to go through one by one, and how many of each are showing.
    val open = remember { mutableStateMapOf<String, Int>() }
    var showAdded by remember { mutableStateOf(false) }
    var onlyAuto by remember { mutableStateOf(false) }
    var confirmTakeOut by remember { mutableStateOf(false) }
    var addedShown by remember { mutableIntStateOf(ADDED_PAGE) }

    LhCard {
        CardTitle("Notes from my journal")
        Hint(
            "Reads the notes in your Obsidian vault on this PC and suggests links for your connection web: " +
                "who a note is about, what came up and how it felt. When it's clear who a note means, the link is added for you " +
                "and marked, so you can take it out. You're asked only about the ones that aren't clear. " +
                "Notes are only read, never changed, and their text stays on this PC. Only the links you add are saved and synced.",
        )
        val folder = view.folder
        if (folder == null) {
            PrimaryButton("Choose my vault folder", { pickFolder(platform.frame, null)?.let(Notes::choose) }, Modifier.fillMaxWidth())
            return@LhCard
        }
        Text(folder.path, color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Hint(
            when {
                view.problem != null -> view.problem!!
                view.reading -> "Reading your notes…"
                else -> "${view.notesRead} notes from the last ${view.days} days." +
                    (view.checking?.let { (done, total) -> " The AI on this PC is reading them: $done of $total." } ?: "")
            },
            if (view.problem != null) Palette.Tense else Palette.Muted,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30, 60, 180, 365).forEach { d -> SelectChip("$d days", view.days == d, { Notes.setDays(d) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Read again", { Notes.read() }, Modifier.weight(1f))
            SecondaryButton("Another folder", { pickFolder(platform.frame, folder)?.let(Notes::choose) }, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Add clear links for me", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                Hint("When a note names someone as you saved them, or says \"my partner\" and you have one. Off: you're asked about every link.")
            }
            Switch(checked = view.autoAdd, onCheckedChange = { Notes.setAutoAdd(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal))
        }

        val justAdded = state.journalLinks.filter { it.approved && it.auto && it.id in view.justAdded }
        if (justAdded.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().background(Palette.TealSoft, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val people = justAdded.groupingBy { whoLabel(it) }.eachCount().entries.sortedByDescending { it.value }
                Text("Added ${plural(justAdded.size, "clear link")} for you", color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Hint(people.take(4).joinToString(", ") { "${it.key} ${it.value}" } + (if (people.size > 4) " and ${people.size - 4} more" else "") + ".")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Look at them", { showAdded = true; onlyAuto = true; Notes.dismissJustAdded() }, Modifier.weight(1f))
                    SecondaryButton("Undo", { Notes.undoJustAdded() }, Modifier.weight(1f))
                    SecondaryButton("Fine", { Notes.dismissJustAdded() }, Modifier.weight(1f))
                }
            }
        }

        if (view.names.isNotEmpty()) {
            HorizontalDivider(color = Palette.Line)
            CardTitle("People your notes link to")
            Hint("Add someone and their notes can be linked too. Pick who they are to you, or say they aren't a person.")
            view.names.forEach { (name, count) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("$name, in $count notes", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(PersonRole.PARTNER, PersonRole.FAMILY, PersonRole.FRIEND, PersonRole.WORK).forEach { r ->
                            SelectChip(roleLabel(r).removeSuffix("s"), false, {
                                Repo.update { ProfileLogic.addPerson(it, Person(UUID.randomUUID().toString(), name, r)) }
                            })
                        }
                        SelectChip("Not a person", false, { Notes.ignoreName(name) })
                    }
                }
            }
        }

        HorizontalDivider(color = Palette.Line)
        val list = view.suggestions
        CardTitle(if (list.isEmpty()) "Nothing to check" else "${plural(list.size, "link")} to check")
        if (list.isEmpty() && !view.reading) {
            Hint("New ones show up as you write. Notes need to name someone saved under People in my life, or say \"my partner\", \"my boss\" and so on.")
        } else if (list.isNotEmpty()) {
            Hint("Grouped by who they're about, so one tap can settle a whole group. Open a group to go through it one by one.")
            if (!view.autoAdd) {
                val clear = JournalNotes.clear(list)
                if (clear.isNotEmpty()) {
                    PrimaryButton("Add the ${plural(clear.size, "clear one")}", {
                        Repo.update { st -> JournalNotes.addAll(st, clear.map { edits[it.link.id] ?: it.link }) }
                    }, Modifier.fillMaxWidth())
                }
            }
        }
        val groups = list.groupBy { whoLabel(it.link) }.entries.sortedByDescending { it.value.size }
        groups.take(groupsShown).forEach { (who, items) ->
            val linksNow = items.map { edits[it.link.id] ?: it.link }
            val opened = open[who]
            // Most notes about one person are unsure for the same reason, so the commonest is shown once.
            val topWhy = items.mapNotNull { it.unsureWhy }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            HorizontalDivider(color = Palette.Line)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (items.size == 1) who else "$who · ${items.size} links", color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                topWhy?.let { Hint(it, Palette.Tense) }
                if (items.size == 1) {
                    val s1 = items[0]
                    SuggestionBody(s1, linksNow[0], showWhy = false, onChange = { edits[s1.link.id] = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton("Add to my web", { Repo.update { st -> JournalNotes.add(st, linksNow[0]) }; edits.remove(s1.link.id) }, Modifier.weight(1f))
                        SecondaryButton("Skip", { Repo.update { st -> JournalNotes.skip(st, s1.link) }; edits.remove(s1.link.id) }, Modifier.weight(1f))
                    }
                } else {
                    Text(items.take(3).joinToString("  ·  ") { "\u201C" + it.excerpt.take(70).trimEnd() + (if (it.excerpt.length > 70) "…\u201D" else "\u201D") }, color = Palette.Muted, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton("Add all ${items.size}", {
                            Repo.update { st -> JournalNotes.addAll(st, linksNow) }
                            items.forEach { edits.remove(it.link.id) }
                        }, Modifier.weight(1f))
                        SecondaryButton("Skip all ${items.size}", {
                            Repo.update { st -> JournalNotes.skipAll(st, items.map { it.link }) }
                            items.forEach { edits.remove(it.link.id) }
                        }, Modifier.weight(1f))
                        SecondaryButton(if (opened == null) "One by one" else "Close", {
                            if (opened == null) open[who] = PAGE else open.remove(who)
                        }, Modifier.weight(1f))
                    }
                }
            }
            if (opened != null) {
                items.take(opened).forEachIndexed { i, s1 ->
                    val link = linksNow[i]
                    Suggestion(s1, link, showWhy = s1.unsureWhy != topWhy, onChange = { edits[s1.link.id] = it }, onAdd = {
                        Repo.update { st -> JournalNotes.add(st, link) }
                        edits.remove(s1.link.id)
                    }, onSkip = {
                        Repo.update { st -> JournalNotes.skip(st, s1.link) }
                        edits.remove(s1.link.id)
                    })
                }
                if (items.size > opened) SecondaryButton("Show more (${items.size - opened})", { open[who] = opened + PAGE }, Modifier.fillMaxWidth())
            }
        }
        if (groups.size > groupsShown) SecondaryButton("More people (${groups.size - groupsShown})", { groupsShown += GROUPS }, Modifier.fillMaxWidth())

        val added = state.journalLinks.filter { it.approved }.sortedByDescending { it.day }
        if (added.isNotEmpty()) {
            val auto = added.filter { it.auto }
            HorizontalDivider(color = Palette.Line)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CardTitle("${plural(added.size, "link")} added from notes")
                    if (auto.isNotEmpty()) Hint("${auto.size} of them added for you")
                }
                androidx.compose.material3.TextButton(onClick = { showAdded = !showAdded; confirmTakeOut = false }) {
                    Text(if (showAdded) "Hide" else "Show", color = Palette.TealDeep)
                }
            }
            if (showAdded) {
                if (auto.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectChip("All ${added.size}", !onlyAuto, { onlyAuto = false; confirmTakeOut = false })
                        SelectChip("Added for me ${auto.size}", onlyAuto, { onlyAuto = true })
                    }
                }
                val shownList = if (onlyAuto && auto.isNotEmpty()) auto else added
                if (onlyAuto && auto.isNotEmpty()) {
                    if (!confirmTakeOut) {
                        SecondaryButton("Take all ${auto.size} out", { confirmTakeOut = true }, Modifier.fillMaxWidth())
                    } else {
                        Hint("Take out every link added for you? Ones you added yourself stay. They won't be suggested again.", Palette.Tense)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton("Take ${auto.size} out", { Repo.update { st -> JournalNotes.takeOutAuto(st) }; confirmTakeOut = false; onlyAuto = false; Notes.dismissJustAdded() }, Modifier.weight(1f))
                            SecondaryButton("Keep them", { confirmTakeOut = false }, Modifier.weight(1f))
                        }
                    }
                }
                shownList.take(addedShown).forEach { l ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${whoLabel(l)} · ${toneLabel(l.tone)}", color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Hint(LocalDate.ofEpochDay(l.day).format(dayFormat) + (l.noteTitle?.let { " · $it" } ?: "") + (if (l.auto) " · added for you" else ""))
                        }
                        SecondaryButton("Take out", { Repo.update { st -> JournalNotes.skip(st, l) } })
                    }
                }
                if (shownList.size > addedShown) SecondaryButton("Show more (${shownList.size - addedShown})", { addedShown += ADDED_PAGE }, Modifier.fillMaxWidth())
            }
        }
    }
}

private fun plural(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"

@Composable
private fun Suggestion(s: JournalNotes.Suggestion, link: JournalLink, showWhy: Boolean, onChange: (JournalLink) -> Unit, onAdd: () -> Unit, onSkip: () -> Unit) {
    HorizontalDivider(color = Palette.Line)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SuggestionBody(s, link, showWhy, onChange)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Add to my web", onAdd, Modifier.weight(1f))
            SecondaryButton("Skip", onSkip, Modifier.weight(1f))
        }
    }
}

/** What one note says about them, with its themes and tone to change before adding. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionBody(s: JournalNotes.Suggestion, link: JournalLink, showWhy: Boolean, onChange: (JournalLink) -> Unit) {
    Hint(LocalDate.ofEpochDay(link.day).format(dayFormat) + (link.noteTitle?.let { " · $it" } ?: "") + (if (link.byModel) " · read by AI" else ""))
    if (showWhy) s.unsureWhy?.let { Hint(it, Palette.Tense) }
    Text("\u201C${s.excerpt}\u201D", color = Palette.Muted, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    // Themes found can be taken off with a tap; the original ones can be put back.
    val themes = (s.link.themes + link.themes).distinct()
    if (themes.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            themes.forEach { t ->
                val on = t in link.themes
                SelectChip(Tagger.themeLabels[t] ?: t, on, { onChange(link.copy(themes = if (on) link.themes - t else link.themes + t)) })
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Tone.WARM, Tone.TENSE, Tone.MIXED).forEach { t ->
            SelectChip(toneLabel(t).replaceFirstChar { it.uppercase() }, link.tone == t, { onChange(link.copy(tone = if (link.tone == t) null else t)) })
        }
    }
}

private const val PAGE = 6
private const val GROUPS = 8
private const val ADDED_PAGE = 50
private const val REREAD_MS = 10 * 60_000L
