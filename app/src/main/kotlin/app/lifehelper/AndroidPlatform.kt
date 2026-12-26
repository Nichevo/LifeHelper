package app.lifehelper

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.compose.runtime.Composable
import app.lifehelper.ui.Platform
import java.util.Locale

/** The phone's side of [Platform]. [context] is the activity, so it can start other apps. */
class AndroidPlatform(private val context: Context) : Platform {
    override val deviceName = "phone"

    override fun countryCode(): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val fromNetwork = tm?.networkCountryIso?.takeIf { it.isNotBlank() }
        val fromSim = tm?.simCountryIso?.takeIf { it.isNotBlank() }
        return (fromNetwork ?: fromSim ?: Locale.getDefault().country).uppercase()
    }

    override val canCall = true
    override fun call(number: String) = context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    override fun text(number: String) = context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))

    override fun share(text: String, title: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, title))
    }

    override fun copy(text: String, confirmation: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LifeHelper", text))
        toast(confirmation)
    }

    override fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    @Composable override fun RemindersCard() = app.lifehelper.ui.screens.RemindersCard()
    @Composable override fun WidgetsCard() = app.lifehelper.ui.screens.WidgetsCard()
    @Composable override fun AiCard() = app.lifehelper.ui.screens.AiCard()
    @Composable override fun DataCard() = app.lifehelper.ui.screens.DataCard()
}
