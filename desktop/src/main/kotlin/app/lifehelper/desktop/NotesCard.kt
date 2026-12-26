package app.lifehelper.desktop

import androidx.compose.foundation.layout.Arrangement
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
    var shown by remember { mutableIntStateOf(PAGE) }
    // Changes the person made to a suggestion before adding it.
    val edits = remember { mutableStateMapOf<String, JournalLink>() }
    var showAdded by remember { mutableStateOf(false) }

    LhCard {
        CardTitle("Notes from my journal")
        Hint(
            "Reads the notes in your Obsidian vault on this PC and suggests links for your connection web: " +
                "who a note is about, what came up and how it felt. Nothing is added until you say so. " +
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
        CardTitle(if (list.isEmpty()) "No new links to look at" else "${list.size} links to look at")
        if (list.isEmpty() && !view.reading) {
            Hint("New ones show up as you write. Notes need to name someone saved under People in my life, or say \"my partner\", \"my boss\" and so on.")
        }
        list.take(shown).forEach { s ->
            val link = edits[s.link.id] ?: s.link
            Suggestion(s, link, onChange = { edits[s.link.id] = it }, onAdd = {
                Repo.update { st -> JournalNotes.add(st, link) }
                edits.remove(s.link.id)
            }, onSkip = {
                Repo.update { st -> JournalNotes.skip(st, s.link) }
                edits.remove(s.link.id)
            })
        }
        if (list.size > shown) SecondaryButton("Show more (${list.size - shown})", { shown += PAGE }, Modifier.fillMaxWidth())

        val added = state.journalLinks.filter { it.approved }.sortedByDescending { it.day }
        if (added.isNotEmpty()) {
            HorizontalDivider(color = Palette.Line)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CardTitle("${added.size} links added from notes")
                androidx.compose.material3.TextButton(onClick = { showAdded = !showAdded }) {
                    Text(if (showAdded) "Hide" else "Show", color = Palette.TealDeep)
                }
            }
            if (showAdded) {
                added.take(50).forEach { l ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${whoLabel(l)} · ${toneLabel(l.tone)}", color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Hint(LocalDate.ofEpochDay(l.day).format(dayFormat) + (l.noteTitle?.let { " · $it" } ?: ""))
                        }
                        SecondaryButton("Take out", { Repo.update { st -> JournalNotes.skip(st, l) } })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestion(s: JournalNotes.Suggestion, link: JournalLink, onChange: (JournalLink) -> Unit, onAdd: () -> Unit, onSkip: () -> Unit) {
    HorizontalDivider(color = Palette.Line)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Hint(LocalDate.ofEpochDay(link.day).format(dayFormat) + (link.noteTitle?.let { " · $it" } ?: "") + (if (link.byModel) " · read by AI" else ""))
        Text(whoLabel(link), color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Add to my web", onAdd, Modifier.weight(1f))
            SecondaryButton("Skip", onSkip, Modifier.weight(1f))
        }
    }
}

private const val PAGE = 6
private const val REREAD_MS = 10 * 60_000L
