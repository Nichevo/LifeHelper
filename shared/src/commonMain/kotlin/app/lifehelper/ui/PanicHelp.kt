package app.lifehelper.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.CrisisLines
import app.lifehelper.core.Feelings
import app.lifehelper.core.PanicLog
import app.lifehelper.core.Wording
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.util.UUID

private const val IN_MS = 4000
private const val OUT_MS = 6000

/**
 * Panic help: a calm, full-screen guide through a panic wave. It shows nothing the person wrote,
 * so it can open from the home screen without unlocking. It saves a short log when closed.
 */
@Composable
fun PanicHelpScreen(source: String, onClose: () -> Unit) {
    val platform = LocalPlatform.current
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val startMinute = rememberSaveable { nowMinute() }
    val startedAt = rememberSaveable { System.currentTimeMillis() }
    val startDay = rememberSaveable { Repo.today() }
    var stillStrong by rememberSaveable { mutableStateOf(false) }

    fun finish(outcome: String?) {
        Repo.update { Feelings.logPanic(it, PanicLog(id, startDay, startMinute, startedAt, outcome = outcome, source = source)) }
        onClose()
    }
    PlatformBackHandler { finish(null) }

    val line = remember { CrisisLines.forCountry(platform.countryCode()).firstOrNull() }

    Column(
        Modifier.fillMaxSize().background(Palette.Night).systemBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { finish(null) }) { Text("Close", color = Palette.NightText, fontWeight = FontWeight.Bold) }
            Text("started ${timeLabel(startMinute)}", color = Palette.NightMuted, fontSize = 13.sp)
        }
        Text("This is a panic wave", color = Palette.NightText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "It feels awful, but it can't hurt you. It rises, peaks and passes, usually within minutes. You don't have to fight it.",
            color = Palette.NightMuted, fontSize = 16.sp, lineHeight = 23.sp,
        )
        BreathingCircle()
        if (!stillStrong) {
            Step(1, "Make the out-breath longer", "Follow the circle. Long, slow breaths out calm the racing heart.")
            Step(2, "Feet on the floor", "Press them down. Name 5 things you can see.")
            Step(3, "Let it be there", "Sweating and a fast heartbeat are your alarm going off. Notice them, then let them fade.")
        } else {
            Step(1, "You're near the peak", "This is the hardest part, and it's already on its way down. Keep the out-breath long.")
            Step(2, "Cool down", "Cold water on your face or wrists, or hold something cold. It slows the body's alarm.")
            Step(3, "Count what's around you", "4 things you can touch, 3 you can hear, 2 you can smell, 1 you can taste.")
            Step(4, "Stay where you are", "Leaving or fighting it teaches your body it was dangerous. Riding it out teaches it was a false alarm.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Still strong", { stillStrong = true }, Modifier.weight(1f), onDark = true)
            PrimaryButton("It's easing", { finish("easing") }, Modifier.weight(1f))
        }
        if (stillStrong) {
            SecondaryButton("Still strong after all this", { finish("still strong") }, Modifier.fillMaxWidth(), onDark = true)
        }
        Text(
            "Saved to your check-ins so you can spot patterns." +
                (line?.let { " Need to talk to someone? ${it.name} (${Wording.midSentence(it.note)})." } ?: ""),
            color = Palette.NightMuted, fontSize = 13.sp,
        )
        line?.phone?.let { phone ->
            if (platform.canCall) {
                SecondaryButton("Call ${line.name}", { platform.call(phone) }, Modifier.fillMaxWidth(), onDark = true)
            } else {
                Text("${line.name}: $phone", color = Palette.NightText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** A circle that grows and shrinks at the pace of slow breathing: in for 4 seconds, out for 6. */
@Composable
internal fun BreathingCircle() {
    val t = rememberInfiniteTransition(label = "breath")
    val scale by t.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = IN_MS + OUT_MS
                0.55f at 0
                1f at IN_MS
                0.55f at IN_MS + OUT_MS
            },
            RepeatMode.Restart,
        ),
        label = "scale",
    )
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(IN_MS + OUT_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val breathingIn = phase < IN_MS.toFloat() / (IN_MS + OUT_MS)
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(200.dp).scale(scale).background(Palette.Mint.copy(alpha = 0.35f), CircleShape))
        Box(Modifier.size(120.dp).background(Palette.Teal, CircleShape), contentAlignment = Alignment.Center) {
            Text(if (breathingIn) "Breathe in" else "Breathe out", color = Palette.NightText, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(28.dp).background(Palette.Mint, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", color = Palette.Night, fontWeight = FontWeight.ExtraBold)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.NightText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(body, color = Palette.NightMuted, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}
