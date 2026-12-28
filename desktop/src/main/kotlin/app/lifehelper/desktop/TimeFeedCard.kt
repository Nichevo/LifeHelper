package app.lifehelper.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.theme.Palette
import java.io.File
import javax.swing.JFileChooser

private fun pickFeedFolder(start: File?): File? {
    val c = JFileChooser(start ?: File(System.getProperty("user.home"), "Dropbox"))
    c.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    c.dialogTitle = "Choose LifeData's feed folder in Dropbox"
    return if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) c.selectedFile else null
}

/** The PC's part of Me > Time from LifeData: which folder is read, and when. */
@Composable
fun TimeFeedReader() {
    val view by TimeFeed.view.collectAsState()
    LaunchedEffect(view.folder) { TimeFeed.readIfStale() }
    var confirmForget by remember { mutableStateOf(false) }
    LhCard {
        CardTitle("LifeData's folder on this PC")
        val folder = view.folder
        if (folder == null) {
            Hint(
                "In LifeData, turn on Your data › Feed your own apps with minutes. Its nightly Dropbox sync then writes a file " +
                    "for each day in a feed folder, inside LifeData's folder under Dropbox\\Apps. Only that feed folder is read.",
            )
            view.found?.let { found ->
                Hint("Found: ${found.path}", Palette.TealDeep)
                PrimaryButton("Use this folder", { TimeFeed.choose(found) })
            }
            SecondaryButton(if (view.found == null) "Choose the feed folder" else "Choose another folder", {
                pickFeedFolder(view.found)?.let(TimeFeed::choose)
            }, Modifier.fillMaxWidth())
        } else {
            Hint(folder.path)
            Hint(
                when {
                    view.reading -> "Reading…"
                    view.files == 0 && view.withoutMinutes > 0 -> "Those files have no minutes in them. In LifeData, tick minutes under Feed your own apps."
                    view.files == 0 -> "No day files here yet. They come with LifeData's nightly sync."
                    else -> "${view.files} day files read. Looked again every half hour while LifeHelper is open."
                },
                if (view.reading) Palette.Muted else Palette.TealDeep,
            )
            view.problem?.let { Hint(it, Palette.Tense) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Read now", { TimeFeed.read() }, Modifier.weight(1f))
                SecondaryButton("Choose another", { pickFeedFolder(folder)?.let(TimeFeed::choose) }, Modifier.weight(1f))
            }
            if (!confirmForget) {
                SecondaryButton("Stop reading", { confirmForget = true }, Modifier.fillMaxWidth())
            } else {
                Hint("Stop reading LifeData's files. Keep the days already here, or take them out on this PC and your phone?")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Keep them", { TimeFeed.stop(forgetDays = false); confirmForget = false }, Modifier.weight(1f))
                    SecondaryButton("Take them out", { TimeFeed.stop(forgetDays = true); confirmForget = false }, Modifier.weight(1f))
                }
            }
        }
    }
}
