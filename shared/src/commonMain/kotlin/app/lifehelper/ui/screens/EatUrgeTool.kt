package app.lifehelper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.EatUrge
import app.lifehelper.core.EatingUrges
import app.lifehelper.data.Repo
import app.lifehelper.ui.BreathingCircle
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.nowMinute
import app.lifehelper.ui.theme.Palette
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.math.roundToInt

const val TOOL_EAT = app.lifehelper.core.Toolkit.EAT

private val eatSteps = listOf("Notice the urge", "What's it really about?", "Meet the real need", "Check in again")

/**
 * Urge to eat: a short walk through an urge to eat that comes from boredom or stress. Like Panic
 * help, it treats the urge as a wave that rises and falls. Eating is always allowed; it ends with a choice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EatUrgeScreen(onBack: () -> Unit) {
    val state by Repo.state.collectAsState()
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val startMinute = rememberSaveable { nowMinute() }
    val startedAt = rememberSaveable { System.currentTimeMillis() }
    val startDay = rememberSaveable { Repo.today() }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var before by rememberSaveable { mutableFloatStateOf(6f) }
    var after by rememberSaveable { mutableFloatStateOf(6f) }
    var hunger by rememberSaveable { mutableStateOf(listOf<String>()) }
    var trigger by rememberSaveable { mutableStateOf<String?>(null) }
    var tried by rememberSaveable { mutableStateOf(listOf<String>()) }
    var waveLeft by rememberSaveable { mutableIntStateOf(-1) }
    var closing by rememberSaveable { mutableStateOf<String?>(null) }

    fun finish(outcome: String) {
        val urge = EatUrge(
            id, startDay, startMinute, startedAt, trigger, before.roundToInt(), after.roundToInt(), tried, outcome,
        )
        Repo.update { EatingUrges.log(it, urge) }
        closing = EatingUrges.closing(outcome, urge.before, urge.after)
    }

    ScreenTitle("Urge to eat", if (closing == null) "${step + 1} of ${eatSteps.size} · ${eatSteps[step]}" else "Saved")
    closing?.let { text ->
        LhCard(dark = true) {
            CardTitle("Saved", Palette.NightText)
            Hint(text, Palette.NightMuted)
        }
        EatingUrges.pattern(state, Repo.today())?.let(EatingUrges::describe)?.let { LhCard { Hint(it) } }
        PrimaryButton("Done", onBack)
        return
    }

    when (step) {
        0 -> {
            LhCard {
                CardTitle("An urge is a wave")
                Hint(
                    "It rises, peaks and fades, usually within 10 to 20 minutes, whether you eat or not. " +
                        "You don't have to fight it or obey it. Just look at it for a minute.",
                )
                Text("How strong is it? ${before.roundToInt()} of 10", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                UrgeSlider(before) { before = it; after = it }
            }
            LhCard {
                CardTitle("Is it body hunger?")
                Hint("Tick any that are true.")
                EatingUrges.hungerSigns.forEach { s ->
                    SelectChip(s, s in hunger, { hunger = if (s in hunger) hunger - s else hunger + s }, pill = false)
                }
                if (EatingUrges.looksHungry(hunger)) Hint("That sounds like real hunger. It's worth feeding.", Palette.TealDeep)
            }
            PrimaryButton("Next", {
                if (EatingUrges.looksHungry(hunger)) trigger = EatingUrges.HUNGRY
                step = 1
            })
        }
        1 -> {
            LhCard {
                CardTitle("What's it really about?")
                Hint("Head hunger comes on fast and wants something specific. Pick the closest.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EatingUrges.triggers.forEach { t -> SelectChip(t, trigger == t, { trigger = if (trigger == t) null else t }) }
                }
                trigger?.let { Hint(EatingUrges.meaning(it), Palette.TealDeep) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Back", { step = 0 }, Modifier.weight(1f))
                PrimaryButton("Next", { step = 2 }, Modifier.weight(1f))
            }
        }
        2 -> {
            val t = trigger
            LhCard {
                CardTitle(if (t == EatingUrges.HUNGRY) "Eat, and enjoy it" else "Try one of these first")
                Hint(
                    if (t == EatingUrges.HUNGRY) "Pick what fits." else "Each one meets the need under the urge. Pick one or two, then give the wave ${EatingUrges.WAVE_MINUTES} minutes.",
                )
                EatingUrges.ideas(t).forEach { idea ->
                    SelectChip(idea, idea in tried, { tried = if (idea in tried) tried - idea else tried + idea }, Modifier.fillMaxWidth(), pill = false)
                }
            }
            if (t == EatingUrges.STRESSED || "Slow breathing with the circle" in tried) {
                LhCard(dark = true) {
                    Hint("Breathe with the circle. Make the out-breath the long one.", Palette.NightMuted)
                    BreathingCircle()
                }
            }
            if (t != EatingUrges.HUNGRY) WaveTimer(waveLeft) { waveLeft = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Back", { step = 1 }, Modifier.weight(1f))
                PrimaryButton("Check in", { step = 3 }, Modifier.weight(1f))
            }
        }
        else -> {
            LhCard {
                CardTitle("How strong is it now?")
                Text("${after.roundToInt()} of 10 (it was ${before.roundToInt()})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                UrgeSlider(after) { after = it }
                Hint("Whatever you choose now is fine. The point is that it's a choice.")
            }
            PrimaryButton("It's passed", { finish(EatingUrges.PASSED) })
            SecondaryButton("I'll eat something, calmly", { finish(EatingUrges.ATE_CALMLY) }, Modifier.fillMaxWidth())
            SecondaryButton("I ate anyway", { finish(EatingUrges.ATE_ANYWAY) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun UrgeSlider(value: Float, onChange: (Float) -> Unit) {
    Slider(
        value = value, onValueChange = onChange, valueRange = 0f..10f, steps = 9,
        colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal),
    )
}

/** Counts down the wave. [secondsLeft] is -1 before it starts and 0 when it's done. */
@Composable
private fun WaveTimer(secondsLeft: Int, onTick: (Int) -> Unit) {
    LaunchedEffect(secondsLeft > 0) {
        var left = secondsLeft
        while (left > 0) {
            delay(1000)
            left -= 1
            onTick(left)
        }
    }
    LhCard {
        when {
            secondsLeft < 0 -> {
                CardTitle("Ride the wave")
                Hint("Set the food aside and do the thing you picked. Check in when the time's up.")
                PrimaryButton("Start ${EatingUrges.WAVE_MINUTES} minutes", { onTick(EatingUrges.WAVE_MINUTES * 60) })
            }
            secondsLeft > 0 -> {
                CardTitle("%d:%02d left".format(secondsLeft / 60, secondsLeft % 60))
                Hint("Notice the urge without acting on it. Is it rising, peaking or already fading?")
            }
            else -> {
                CardTitle("Time's up")
                Hint("Check in with the urge now.")
            }
        }
    }
}
