package app.lifehelper.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.lifehelper.ui.theme.Palette

private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/** Shows the system unlock sheet: fingerprint, face, or the phone's PIN as a fallback. */
fun unlockWithBiometrics(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val status = BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS)
    if (status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
        onError("Set a screen lock on this phone to protect your entries.")
        return
    }
    if (status != BiometricManager.BIOMETRIC_SUCCESS) {
        onError("Phone unlock is not available right now.")
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onError(errString.toString())
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock LifeHelper")
        .setSubtitle("Your entries stay on this phone")
        .setAllowedAuthenticators(AUTHENTICATORS)
        .build()
    prompt.authenticate(info)
}

@Composable
fun LockScreen(message: String?, onUnlock: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Ground).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("LifeHelper", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
        Text(message ?: "Locked to keep your entries private.", color = Palette.Muted)
        Button(
            onClick = onUnlock,
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
        ) { Text("Unlock") }
    }
}
