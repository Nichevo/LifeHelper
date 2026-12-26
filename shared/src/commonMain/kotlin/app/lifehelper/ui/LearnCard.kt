package app.lifehelper.ui

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Journal
import app.lifehelper.core.Learn
import app.lifehelper.core.LibraryItem
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette

/** Today's learn card: one short idea that fits what you're working on. */
@Composable
fun TodayLearnCard() {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val card = remember(today) { Learn.pick(Repo.state.value, Repo.library, today) } ?: return
    val read = state.shown[card.id] == today
    LhCard {
        Hint("Learn", Palette.TealDeep)
        CardTitle(card.title ?: "")
        Text(card.text, color = Palette.Ink, fontSize = 14.sp, lineHeight = 21.sp)
        card.source?.let { Hint("Source: $it") }
        if (!read) SecondaryButton("Got it", { Repo.update { Journal.markShown(it, card.id, today) } })
    }
}

/** A learn card in a list: title, tap to open. */
@Composable
fun LearnListItem(card: LibraryItem) {
    var open by rememberSaveable(card.id) { mutableStateOf(false) }
    LhCard(Modifier.clickable { open = !open }) {
        CardTitle(card.title ?: "")
        if (open) {
            Text(card.text, color = Palette.Ink, fontSize = 14.sp, lineHeight = 21.sp)
            card.source?.let { Hint("Source: $it") }
        } else {
            Hint(card.text.take(90) + "…")
        }
    }
}
