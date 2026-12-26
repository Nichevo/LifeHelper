package app.lifehelper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lifehelper.core.Entry
import app.lifehelper.core.Journal
import app.lifehelper.core.Tagger
import app.lifehelper.core.Tone
import app.lifehelper.data.Repo
import androidx.compose.ui.unit.dp

/** What the app noticed in an entry, with a way to accept it or clear it. */
@Composable
fun TagsView(entry: Entry) {
    val tags = entry.tags ?: return
    val parts = buildList {
        if (tags.emotions.isNotEmpty()) add("feelings: " + tags.emotions.joinToString(", "))
        if (tags.themes.isNotEmpty()) add("topics: " + tags.themes.joinToString(", ") { Tagger.themeLabels[it] ?: it })
        if (tags.traps.isNotEmpty()) add("thinking habits: " + tags.traps.joinToString(", ") { Tagger.trapLabels[it] ?: it })
        tags.tone?.let { add("tone: " + when (it) { Tone.WARM -> "warm"; Tone.TENSE -> "tense"; Tone.MIXED -> "mixed" }) }
    }
    if (parts.isEmpty()) return
    Hint("Noticed" + (if (tags.byModel) " (on-device AI)" else "") + ": " + parts.joinToString(" · ") + (if (!tags.confirmed) ". Did the app read this right?" else ""))
    if (!tags.confirmed) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Looks right", {
                Repo.update { s -> Journal.updateEntry(s, entry.id) { e -> e.copy(tags = e.tags?.copy(confirmed = true)) } }
            }, Modifier.weight(1f))
            SecondaryButton("Not right", {
                Repo.update { s ->
                    // Remember which words were misread so they don't count next time.
                    Journal.updateEntry(Tagger.learnFrom(s, entry), entry.id) { e ->
                        e.copy(tags = e.tags?.copy(emotions = emptyList(), traps = emptyList(), tone = null, confirmed = true))
                    }
                }
            }, Modifier.weight(1f))
        }
    }
}
