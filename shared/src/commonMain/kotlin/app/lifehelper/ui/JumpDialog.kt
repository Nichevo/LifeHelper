package app.lifehelper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.lifehelper.ui.screens.TOOL_CARDS
import app.lifehelper.ui.screens.TOOL_THOUGHT
import app.lifehelper.ui.screens.TOOL_UNPACK
import app.lifehelper.ui.theme.Palette

/** One place "Go to" can take you. */
private data class Place(val title: String, val where: String, val target: Navigation.Target)

@Composable
private fun places(): List<Place> {
    val platform = LocalPlatform.current
    val pc = platform.deviceName == "PC"
    val tabs = Tab.entries.map { Place(it.label, "Tab", Navigation.GoTab(it)) }
    val me = MePage.entries.filter { page ->
        page != MePage.HOME &&
            (page != MePage.WIDGETS || platform.hasWidgets) &&
            (page != MePage.NOTES || platform.hasNotes) &&
            (page != MePage.UPDATES || platform.hasUpdates)
    }.map { page ->
        val title = when (page) {
            MePage.SYNC -> "Sync with my ${if (pc) "phone" else "PC"}"
            MePage.AI -> if (pc) "AI on this PC" else "On-device AI"
            else -> page.title
        }
        Place(title, if (page.group == MePage.Group.SETTINGS) "Me › Settings" else "Me", Navigation.Me(page))
    }
    val tools = listOf(
        Place("Thought record", "Practices", Navigation.Practice(TOOL_THOUGHT)),
        Place("Unpack a feeling", "Practices", Navigation.Practice(TOOL_UNPACK)),
        Place("Conversation cards", "Practices", Navigation.Practice(TOOL_CARDS)),
        Place("Worry map", "Practices", Navigation.Practice(TOOL_WORRY_MAP)),
        Place("Panic help", "Practices", Navigation.Panic),
    )
    return tabs + me + tools
}

/** "Go to": type a few letters of any page or setting and press Enter. Ctrl+K on a PC. */
@Composable
fun JumpDialog(onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = places()
    val matches = all.filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) || it.where.contains(query.trim(), ignoreCase = true) }
    val focus = remember { FocusRequester() }
    fun go(p: Place) {
        onClose()
        if (p.target == Navigation.Panic) Navigation.panic.value = "app" else Navigation.request.value = p.target
    }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().background(Palette.Card, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardTitle("Go to")
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                    when {
                        e.type == KeyEventType.KeyDown && e.key == Key.Enter -> { matches.firstOrNull()?.let(::go); true }
                        e.type == KeyEventType.KeyDown && e.key == Key.Escape -> { onClose(); true }
                        else -> false
                    }
                },
                placeholder = { Text("Type a page or setting, such as sync") },
                singleLine = true,
            )
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                matches.forEachIndexed { i, p ->
                    PageRow(p.title, p.where, selected = i == 0 && query.isNotBlank(), first = i == 0, trailing = {}) { go(p) }
                }
                if (matches.isEmpty()) Hint("Nothing called that.", modifier = Modifier.padding(8.dp))
            }
            Text("Enter opens the top one · Esc closes", fontSize = 11.5.sp, color = Palette.Muted, fontWeight = FontWeight.SemiBold)
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
