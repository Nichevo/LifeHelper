package app.lifehelper

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import app.lifehelper.data.SyncManager
import app.lifehelper.security.LockScreen
import app.lifehelper.security.unlockWithBiometrics
import app.lifehelper.ui.AppShell
import app.lifehelper.ui.LocalPlatform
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
        // The app is always light, so keep the system bar icons dark even when the phone is in dark mode.
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        // Only act on a fresh tap: a rebuilt activity, or one reopened from recent apps, still carries
        // the old intent and would jump back to where an earlier widget tap went.
        val reopened = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !reopened) handle(intent)
        setContent {
            val platform = remember { AndroidPlatform(this) }
            CompositionLocalProvider(LocalPlatform provides platform) { LifeHelperTheme {
                val panic by Navigation.panic.collectAsState()
                val panicSource = panic
                // Keeps half-written answers and the open screen while the app is locked.
                val kept = rememberSaveableStateHolder()
                if (locked && panicSource != null) {
                    // Panic help shows nothing personal, so it opens straight away, even when locked.
                    PanicHelpScreen(panicSource) { Navigation.panic.value = null }
                } else if (locked) {
                    LockScreen(message = lockMessage, onUnlock = ::requestUnlock)
                } else {
                    kept.SaveableStateProvider("app") { AppShell() }
                }
            } }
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
        // Picks up anything new from the PC. Does nothing unless sync is turned on.
        SyncManager.syncNow()
    }

    override fun onStop() {
        super.onStop()
        backgroundedAt = SystemClock.elapsedRealtime()
        SyncManager.syncNow()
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
