package app.lifehelper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.ConnectionWeb
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.ProfileLogic
import app.lifehelper.core.Tone
import app.lifehelper.core.WebItem
import app.lifehelper.core.WebItemKind
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.util.UUID

private enum class AddMode(val label: String) { PERSON("Person"), NEED("Need"), TOPIC("Topic") }

/** Default role for a category, so prompts still match. Own categories count as friends. */
private fun roleFor(category: String): PersonRole = when (category) {
    "Partner" -> PersonRole.PARTNER
    "Family" -> PersonRole.FAMILY
    "Work" -> PersonRole.WORK
    else -> PersonRole.FRIEND
}

/** "Add to my web": a person in a category, a need, or a topic. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebAddForm() {
    val state by Repo.state.collectAsState()
    var mode by rememberSaveable { mutableStateOf<AddMode?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Friends") }
    var newCategory by rememberSaveable { mutableStateOf("") }
    var addingCategory by rememberSaveable { mutableStateOf(false) }
    var personId by rememberSaveable { mutableStateOf<String?>(null) }

    CardTitle("Add to my web")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AddMode.entries.forEach { m -> SelectChip("+ ${m.label}", mode == m, { mode = if (mode == m) null else m; text = "" }) }
    }
    val m = mode ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val hint = when (m) {
            AddMode.PERSON -> "Name or nickname"
            AddMode.NEED -> "A need, like quiet time or being asked first"
            AddMode.TOPIC -> "A topic, like money or holidays"
        }
        OutlinedTextField(text, { text = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(hint) }, singleLine = true)
        if (m == AddMode.PERSON) {
            Hint("Group")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileLogic.categories(state).forEach { c -> SelectChip(c, category == c, { category = c }) }
                SelectChip("+ New group", addingCategory, { addingCategory = !addingCategory })
            }
            if (addingCategory) {
                OutlinedTextField(newCategory, { newCategory = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Group name, like Climbing club") }, singleLine = true)
                SecondaryButton("Add group", {
                    Repo.update { ProfileLogic.addCategory(it, newCategory) }
                    category = newCategory.trim()
                    newCategory = ""
                    addingCategory = false
                }, Modifier.fillMaxWidth())
            }
        } else if (state.profile.people.isNotEmpty()) {
            Hint("Tie it to someone (optional)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("Just me", personId == null, { personId = null })
                state.profile.people.forEach { p -> SelectChip(p.name, personId == p.id, { personId = p.id }) }
            }
        }
        PrimaryButton("Add", {
            val label = text.trim()
            Repo.update { s ->
                when (m) {
                    AddMode.PERSON -> {
                        val isDefault = category in ProfileLogic.defaultCategories
                        ProfileLogic.addPerson(s, Person(UUID.randomUUID().toString(), label, roleFor(category), if (isDefault) null else category))
                    }
                    AddMode.NEED -> ProfileLogic.addWebItem(s, WebItem(UUID.randomUUID().toString(), WebItemKind.NEED, label, personId))
                    AddMode.TOPIC -> ProfileLogic.addWebItem(s, WebItem(UUID.randomUUID().toString(), WebItemKind.TOPIC, label, personId))
                }
            }
            text = ""
            mode = null
        }, Modifier.fillMaxWidth(), enabled = text.isNotBlank())
    }
}

/** Correct one link: set its tone yourself, hide it, or go back to automatic. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkEditor(web: ConnectionWeb.Web, e: ConnectionWeb.Edge) {
    val a = web.node(e.from)?.label ?: e.from
    val b = web.node(e.to)?.label ?: e.to
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("$a – $b", color = Palette.Ink, fontSize = 14.sp)
        Hint(
            when {
                e.edited -> "Set by you"
                e.count == 0 -> "Nothing logged yet"
                else -> "From what you've logged (${e.count} time${if (e.count == 1) "" else "s"})"
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Tone.WARM to "Warm", Tone.MIXED to "Mixed", Tone.TENSE to "Tense").forEach { (t, label) ->
                SelectChip(label, e.tone == t && e.edited, { Repo.update { ProfileLogic.editLink(it, e.from, e.to, t, hidden = false) } })
            }
            if (e.edited) SelectChip("Automatic", false, { Repo.update { ProfileLogic.editLink(it, e.from, e.to, null, hidden = false) } })
            SelectChip("Hide", false, { Repo.update { ProfileLogic.editLink(it, e.from, e.to, null, hidden = true) } })
        }
    }
}

/** Manual needs and topics, with a way to remove them. Hidden links can be shown again. */
@Composable
fun ManualItemsList() {
    val state by Repo.state.collectAsState()
    val items = state.profile.webItems
    val hidden = state.profile.linkEdits.filter { it.hidden }
    if (items.isEmpty() && hidden.isEmpty()) return
    if (items.isNotEmpty()) {
        Hint("Added by you")
        items.forEach { item ->
            val who = item.personId?.let { id -> state.profile.people.firstOrNull { it.id == id }?.name }
            SecondaryButton(
                "Remove ${item.label}" + (who?.let { " ($it)" } ?: ""),
                { Repo.update { ProfileLogic.removeWebItem(it, item.id) } },
                Modifier.fillMaxWidth(),
            )
        }
    }
    if (hidden.isNotEmpty()) {
        SecondaryButton(
            "Show ${hidden.size} hidden link${if (hidden.size == 1) "" else "s"} again",
            { Repo.update { s -> hidden.fold(s) { acc, h -> ProfileLogic.editLink(acc, h.from, h.to, null, hidden = false) } } },
            Modifier.fillMaxWidth(),
        )
    }
}
