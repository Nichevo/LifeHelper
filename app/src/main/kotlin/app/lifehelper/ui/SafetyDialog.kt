package app.lifehelper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.TelephonyManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lifehelper.core.CrisisLines
import app.lifehelper.core.Safety
import java.util.Locale

internal fun countryCode(context: Context): String {
    val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    val fromNetwork = tm?.networkCountryIso?.takeIf { it.isNotBlank() }
    val fromSim = tm?.simCountryIso?.takeIf { it.isNotBlank() }
    return (fromNetwork ?: fromSim ?: Locale.getDefault().country).uppercase()
}

/** Shown when an entry mentions harm or danger. The entry is still saved. */
@Composable
fun SafetyDialog(level: Safety.Level, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lines = CrisisLines.forCountry(countryCode(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (level == Safety.Level.URGENT) "You don't have to handle this alone" else "Some support, if it helps") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (level == Safety.Level.URGENT) {
                        "What you wrote sounds really hard. This app can't help in a crisis, but these people can, right now."
                    } else {
                        "What you wrote mentions something that may not be safe. Talking to someone trained can help."
                    },
                )
                lines.forEach { line ->
                    Column {
                        Text(line.name, fontWeight = FontWeight.Bold)
                        Text(line.note)
                        Row {
                            line.phone?.let { phone ->
                                TextButton(onClick = {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                                }) { Text("Call") }
                            }
                            line.text?.let { number ->
                                TextButton(onClick = {
                                    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
                                }) { Text("Text") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
