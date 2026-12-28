package app.lifehelper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ui.theme.Palette

/** True inside a dark panel, so the shared text, chips and buttons in it switch to light colours. */
val LocalOnDark = staticCompositionLocalOf { false }

/** Text colours that suit whatever they're drawn on: a light card, or a dark panel (see [LocalOnDark]). */
val surfaceInk: Color @Composable get() = if (LocalOnDark.current) Palette.NightText else Palette.Ink
val surfaceMuted: Color @Composable get() = if (LocalOnDark.current) Palette.NightMuted else Palette.Muted
val surfaceAccent: Color @Composable get() = if (LocalOnDark.current) Palette.Mint else Palette.TealDeep

/**
 * The width of the white panel a tool is open in on the PC, or null anywhere else. The panel names
 * the tool itself, and cards in it turn grey so they still show as cards.
 */
val LocalToolPanel = staticCompositionLocalOf<Dp?> { null }

/** The size of the panel a question has to itself, or null when it sits in an ordinary card. */
val LocalQuestionPanel = staticCompositionLocalOf<DpSize?> { null }

/** A panel too short for a question at full size. */
private val DpSize.short: Boolean get() = height < 440.dp

/** A question in its own words. Larger when it has a whole panel to itself, and smaller again the longer it is. */
@Composable
fun QuestionText(text: String) {
    val panel = LocalQuestionPanel.current
    val size = if (panel == null) 19f else {
        val room = minOf(panel.width.value / 17f, panel.height.value / 13f).coerceIn(24f, 44f)
        (room * if (text.length <= 80) 1f else if (text.length <= 140) 0.85f else 0.7f).coerceAtLeast(20f)
    }
    Text(text, fontSize = size.sp, fontWeight = FontWeight.ExtraBold, color = surfaceInk, lineHeight = (size * if (panel == null) 1.32f else 1.2f).sp)
}

/** A question's choices: chips in a card, or large blocks where the question has a whole panel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(options: List<String>, picked: (String) -> Boolean = { false }, onPick: (String) -> Unit) {
    val panel = LocalQuestionPanel.current
    if (panel == null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { c -> SelectChip(c, picked(c), { onPick(c) }, pill = false) }
        }
        return
    }
    val columns = if (panel.width >= 400.dp && options.size > 1) 2 else 1
    val gap = if (panel.short) 8.dp else 10.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { c -> ChoiceBlock(c, picked(c), panel.short, Modifier.weight(1f).fillMaxHeight()) { onPick(c) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChoiceBlock(text: String, on: Boolean, short: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val dark = LocalOnDark.current
    val back = when {
        dark -> if (on) Palette.Mint else Palette.NightRaised
        else -> if (on) Palette.TealSoft else Palette.Ground
    }
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(back).semantics { selected = on; role = Role.Button }
            .tappable(onClick).heightIn(min = if (short) 46.dp else 56.dp).padding(horizontal = if (short) 14.dp else 18.dp, vertical = if (short) 8.dp else 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, color = if (on) Palette.TealDeep else surfaceInk, fontSize = if (short) 14.sp else 15.sp, lineHeight = if (short) 18.sp else 20.sp, fontWeight = FontWeight.Bold)
    }
}

/** Text boxes with a white inside, so typing stays readable on a dark panel too. */
@Composable
fun fieldColors(): TextFieldColors = if (!LocalOnDark.current) OutlinedTextFieldDefaults.colors() else OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Palette.Card, unfocusedContainerColor = Palette.Card,
    focusedTextColor = Palette.Ink, unfocusedTextColor = Palette.Ink,
    focusedBorderColor = Palette.Mint, unfocusedBorderColor = Palette.Card,
)

@Composable
fun sliderColors(): SliderColors {
    if (!LocalOnDark.current) return SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal)
    return SliderDefaults.colors(
        thumbColor = Palette.Mint, activeTrackColor = Palette.Mint, activeTickColor = Palette.Night.copy(alpha = 0.35f),
        inactiveTrackColor = Palette.NightRaised, inactiveTickColor = Palette.NightMuted.copy(alpha = 0.6f),
    )
}

@Composable
fun LhCard(modifier: Modifier = Modifier, dark: Boolean = false, color: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        // Marked, so a big PC window can set cards side by side (see CardFlow).
        Modifier.layoutId(FlowCard).then(modifier).fillMaxWidth()
            .background(color ?: if (dark) Palette.Night else if (LocalToolPanel.current != null) Palette.Ground else Palette.Card, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun ScreenTitle(text: String, sub: String? = null) {
    if (LocalToolPanel.current != null) return
    Column {
        sub?.let { Text(it, color = Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        Text(text, color = Palette.Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun CardTitle(text: String, color: Color = surfaceInk, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun Hint(text: String, color: Color = surfaceMuted, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 12.5.sp, color = color)
}

/**
 * Content that keeps its state (typed text, sliders, picked chips) when it moves between the folded
 * and unfolded layouts. Without this, folding the phone starts it again from scratch.
 */
@Composable
fun rememberMovable(content: @Composable () -> Unit): @Composable () -> Unit {
    val latest by rememberUpdatedState(content)
    return remember { movableContentOf { latest() } }
}

@Composable
fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, pill: Boolean = true, onDark: Boolean = LocalOnDark.current, sidePadding: Dp = 16.dp) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        shape = if (pill) RoundedCornerShape(50) else RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.5.dp,
            when {
                onDark -> if (selected) Palette.Mint else Palette.NightMuted
                else -> if (selected) Palette.Teal else Palette.Line
            },
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = when {
                onDark -> if (selected) Palette.Mint else Palette.Night
                else -> if (selected) Palette.TealSoft else Palette.Card
            },
            contentColor = when {
                onDark -> if (selected) Palette.TealDeep else Palette.NightText
                else -> if (selected) Palette.TealDeep else Palette.Ink
            },
        ),
        contentPadding = PaddingValues(horizontal = sidePadding, vertical = 8.dp),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

/** Narrower than Material's 24dp, so two or three buttons fit side by side without breaking words. */
private val buttonPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = if (LocalOnDark.current) {
            ButtonDefaults.buttonColors(containerColor = Palette.Mint, contentColor = Palette.Night, disabledContainerColor = Palette.NightRaised, disabledContentColor = Palette.NightMuted)
        } else {
            ButtonDefaults.buttonColors(containerColor = Palette.Teal)
        },
        contentPadding = buttonPadding,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(label, fontWeight = FontWeight.ExtraBold) }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, onDark: Boolean = LocalOnDark.current) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        border = BorderStroke(1.5.dp, if (onDark) Palette.NightMuted else Palette.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (onDark) Palette.NightText else Palette.Ink),
        contentPadding = buttonPadding,
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

/** A row of 1 to 5 buttons. */
@Composable
fun ScaleRow(label: String, value: Int?, onChange: (Int) -> Unit) {
    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..5).forEach { n ->
            val on = n == value
            OutlinedButton(
                onClick = { onChange(n) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, if (on) Palette.Teal else Palette.Line),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (on) Palette.Teal else Palette.Card,
                    contentColor = if (on) Palette.Card else Palette.Ink,
                ),
                contentPadding = PaddingValues(0.dp),
            ) { Text("$n", fontWeight = FontWeight.ExtraBold) }
        }
    }
}
