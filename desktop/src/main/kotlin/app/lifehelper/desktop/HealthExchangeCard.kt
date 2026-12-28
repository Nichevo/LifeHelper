package app.lifehelper.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Health
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.theme.Palette
import java.io.File
import javax.swing.JFileChooser

private fun pickSwapFolder(start: File?): File? {
    val c = JFileChooser(start ?: File(System.getProperty("user.home"), "Dropbox"))
    c.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    c.dialogTitle = "Choose the folder LifeHelper and HealthDashboard share in Dropbox"
    return if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) c.selectedFile else null
}

/** The PC's part of Me > Body stress from HealthDashboard: the shared folder, the mood switch, and when files last moved. */
@Composable
fun HealthExchangeCard() {
    val view by HealthExchange.view.collectAsState()
    LaunchedEffect(view.folder) { HealthExchange.tick() }
    var confirmStop by remember { mutableStateOf(false) }
    LhCard {
        CardTitle("The shared folder on this PC")
        val folder = view.folder
        if (folder == null) {
            Hint(
                "LifeHelper and HealthDashboard swap two small files in one Dropbox folder: ${Health.STRESS_FILE} from HealthDashboard, " +
                    "and ${Health.MOOD_FILE} from LifeHelper if you share your mood. A lifehelper folder inside HealthDashboard's own " +
                    "folder under Dropbox\\Apps is the usual place. No other file there is read.",
            )
            view.found?.let { found ->
                Hint("Found: ${found.path}", Palette.TealDeep)
                PrimaryButton("Use this folder", { HealthExchange.choose(found) })
            }
            SecondaryButton(if (view.found == null) "Choose the folder" else "Choose another folder", {
                pickSwapFolder(view.found)?.let(HealthExchange::choose)
            }, Modifier.fillMaxWidth())
            return@LhCard
        }
        Hint(folder.path)
        Hint(
            when {
                view.busy -> "Reading…"
                view.stressDays == null -> "No file from HealthDashboard here yet. It comes once HealthDashboard is set to write it."
                view.stressDays == 0 -> "HealthDashboard's file has no days in it yet."
                else -> "${view.stressDays} days in HealthDashboard's file. Looked at again every half hour while LifeHelper is open."
            },
            if (view.busy) Palette.Muted else Palette.TealDeep,
        )
        view.problem?.let { Hint(it, Palette.Tense) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Share my daily mood with HealthDashboard", fontSize = 14.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
            Switch(checked = view.shareMood, onCheckedChange = { HealthExchange.share(it) })
        }
        Hint(
            if (view.shareMood) {
                if (view.wroteAt > 0) "Each day's average mood is in ${Health.MOOD_FILE}: ${view.moodDays} day${if (view.moodDays == 1) "" else "s"}. It is brought up to date when a day changes."
                else "Writing ${Health.MOOD_FILE}…"
            } else {
                "Off. Turn it on to leave each day's average mood, 1 to 5, in the folder. Nothing else goes in it, and turning it off takes the file out."
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Read now", { HealthExchange.readNow() }, Modifier.weight(1f))
            SecondaryButton("Choose another", { pickSwapFolder(folder)?.let(HealthExchange::choose) }, Modifier.weight(1f))
        }
        if (!confirmStop) {
            SecondaryButton("Stop the swap", { confirmStop = true }, Modifier.fillMaxWidth())
        } else {
            Hint("Stop swapping with HealthDashboard. Your mood file is taken out either way. Keep the stress days already here, or take them out on this PC and your phone?")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Keep them", { HealthExchange.stop(forgetDays = false); confirmStop = false }, Modifier.weight(1f))
                SecondaryButton("Take them out", { HealthExchange.stop(forgetDays = true); confirmStop = false }, Modifier.weight(1f))
            }
        }
    }
}
