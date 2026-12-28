package app.lifehelper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ui.theme.Palette

@Composable
fun LhCard(modifier: Modifier = Modifier, dark: Boolean = false, color: androidx.compose.ui.graphics.Color? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        // Marked, so a big PC window can set cards side by side (see CardFlow).
        Modifier.layoutId(FlowCard).then(modifier).fillMaxWidth()
            .background(color ?: if (dark) Palette.Night else Palette.Card, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun ScreenTitle(text: String, sub: String? = null) {
    Column {
        sub?.let { Text(it, color = Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        Text(text, color = Palette.Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun CardTitle(text: String, color: androidx.compose.ui.graphics.Color = Palette.Ink, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun Hint(text: String, color: androidx.compose.ui.graphics.Color = Palette.Muted, modifier: Modifier = Modifier) {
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
fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, pill: Boolean = true, onDark: Boolean = false, sidePadding: Dp = 16.dp) {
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
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
        contentPadding = buttonPadding,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(label, fontWeight = FontWeight.ExtraBold) }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, onDark: Boolean = false) {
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
