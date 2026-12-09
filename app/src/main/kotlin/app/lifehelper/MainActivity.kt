package app.lifehelper

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import app.lifehelper.security.LockScreen
import app.lifehelper.security.unlockWithBiometrics
import app.lifehelper.ui.AppShell
import app.lifehelper.ui.Navigation
import app.lifehelper.ui.PanicHelpScreen
import app.lifehelper.widget.Widgets
import app.lifehelper.ui.theme.LifeHelperTheme

/**
 * FragmentActivity (not ComponentActivity) because BiometricPrompt needs it.
 * The app locks on launch and again after two minutes in the background.
 */
class MainActivity : FragmentActivity() {

    private var locked by mutableStateOf(true)
    private var lockMessage by mutableStateOf<String?>(null)
    private var backgroundedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep entries out of screenshots and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            LifeHelperTheme {
                val panic by Navigation.panic.collectAsState()
                val panicSource = panic
                if (locked && panicSource != null) {
                    // Panic help shows nothing personal, so it opens straight away, even when locked.
                    PanicHelpScreen(panicSource) { Navigation.panic.value = null }
                } else if (locked) {
                    LockScreen(message = lockMessage, onUnlock = ::requestUnlock)
                } else {
                    AppShell()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            Widgets.ACTION_CHECK_IN -> {
                intent.getStringExtra(Widgets.EXTRA_PROMPT)?.let { Navigation.preferredPrompt.value = it }
                Navigation.request.value = Navigation.CheckIn
            }
            Widgets.ACTION_WEEK -> Navigation.request.value = Navigation.Week
            Widgets.ACTION_RESET -> Navigation.request.value = Navigation.Practice("slow-breathing")
            Widgets.ACTION_PANIC -> Navigation.panic.value = "widget"
        }
    }

    override fun onStart() {
        super.onStart()
        if (backgroundedAt != 0L && SystemClock.elapsedRealtime() - backgroundedAt > RELOCK_AFTER_MS) {
            locked = true
        }
        // Don't put the fingerprint prompt over Panic help; it asks once that is closed.
        if (locked && Navigation.panic.value == null) requestUnlock()
    }

    override fun onStop() {
        super.onStop()
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    private fun requestUnlock() {
        unlockWithBiometrics(
            activity = this,
            onSuccess = { locked = false; lockMessage = null },
            onError = { lockMessage = it },
        )
    }

    private companion object {
        const val RELOCK_AFTER_MS = 2 * 60 * 1000L
    }
}
