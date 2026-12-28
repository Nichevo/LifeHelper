package app.lifehelper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.em

/** Colours from the screen mockups. */
object Palette {
    val Ground = Color(0xFFEEF2F4)
    val Card = Color(0xFFFFFFFF)
    val Ink = Color(0xFF1B2630)
    val Muted = Color(0xFF52606B)
    val Line = Color(0xFFD3DCE1)
    val Teal = Color(0xFF1F6F6B)
    val TealSoft = Color(0xFFE3EFEC)
    val TealDeep = Color(0xFF16524F)
    val Night = Color(0xFF1F3A44)
    /** Blocks and picked items that sit on [Night]. */
    val NightRaised = Color(0xFF2F5560)
    val Mint = Color(0xFF9FD3CC)
    val NightText = Color(0xFFF3F7F8)
    val NightMuted = Color(0xFFB9CCD1)
    val Tense = Color(0xFFC25B3F)
    val Mixed = Color(0xFFC9962B)

    // Feeling grid areas
    val WoundUp = Color(0xFFF6DDD3)
    val LitUp = Color(0xFFF7E9C6)
    val Low = Color(0xFFDDE5EE)
    val Settled = Color(0xFFD6ECE6)
    val WoundUpInk = Color(0xFF8A3B22)
    val LitUpInk = Color(0xFF7A5A12)
    val LowInk = Color(0xFF3B4F66)
    val SettledInk = Color(0xFF1D5A52)

    // Feeling grid dots
    val WoundUpDot = Color(0xFFD9775B)
    val LitUpDot = Color(0xFFD4A32B)
    val LowDot = Color(0xFF6E8DB4)
    val SettledDot = Color(0xFF3F9F8C)
}

private val colors = lightColorScheme(
    primary = Palette.Teal,
    onPrimary = Color.White,
    secondary = Palette.Night,
    background = Palette.Ground,
    surface = Palette.Card,
    onBackground = Palette.Ink,
    onSurface = Palette.Ink,
    surfaceVariant = Palette.TealSoft,
    outline = Palette.Line,
    // Without these, the selected tab and dialogs fall back to Material's purple tints.
    secondaryContainer = Palette.TealSoft,
    onSecondaryContainer = Palette.TealDeep,
    surfaceTint = Palette.Teal,
    surfaceContainerLow = Palette.Card,
    surfaceContainer = Palette.Card,
    surfaceContainerHigh = Palette.Card,
    surfaceContainerHighest = Palette.TealSoft,
)

@Composable
fun LifeHelperTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors) {
        // Line spacing that follows the text size, so small print isn't double-spaced and big titles don't collide when
        // they wrap. Set here and not in the typography: labelled text fields blend two of its styles, and crash if one uses em.
        ProvideTextStyle(MaterialTheme.typography.bodyLarge.copy(lineHeight = 1.4.em), content)
    }
}
