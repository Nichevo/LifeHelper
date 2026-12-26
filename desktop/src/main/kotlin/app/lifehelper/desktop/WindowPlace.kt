package app.lifehelper.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import java.awt.GraphicsEnvironment
import java.awt.Rectangle

/** Where the window was and how big, so it opens the same way next time. */
object WindowPlace {
    private const val KEY = "window.place"

    /** First time: most of the screen, so the wide layouts have room. */
    private fun firstSize(): DpSize {
        val screen = runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }.getOrNull()
        val w = screen?.width?.times(0.85)?.coerceIn(900.0, 1500.0) ?: 1360.0
        val h = screen?.height?.times(0.85)?.coerceIn(640.0, 1000.0) ?: 900.0
        return DpSize(w.dp, h.dp)
    }

    data class Place(val size: DpSize, val position: WindowPosition, val placement: WindowPlacement)

    fun load(): Place {
        val parts = Prefs.get(KEY)?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val fallback = Place(firstSize(), WindowPosition.PlatformDefault, WindowPlacement.Floating)
        if (parts == null || parts.size != 5) return fallback
        val (x, y, w, h, max) = parts
        val size = DpSize(w.coerceAtLeast(420f).dp, h.coerceAtLeast(560f).dp)
        // Only put it back where it was if that spot is still on a screen (a monitor may have gone).
        val onScreen = runCatching {
            GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { d ->
                d.defaultConfiguration.bounds.intersects(Rectangle(x.toInt(), y.toInt(), 200, 100))
            }
        }.getOrDefault(false)
        return Place(
            size,
            if (onScreen) WindowPosition(x.dp, y.dp) else WindowPosition.PlatformDefault,
            if (max == 1f) WindowPlacement.Maximized else WindowPlacement.Floating,
        )
    }

    fun save(size: DpSize, position: WindowPosition, placement: WindowPlacement) {
        // A maximised window keeps its last ordinary size and place, for when it is restored.
        val old = Prefs.get(KEY)?.split(',')
        val keepOld = placement != WindowPlacement.Floating && old?.size == 5
        val x = if (keepOld) old!![0] else if (position.isSpecified) position.x.value.toString() else "-10000"
        val y = if (keepOld) old!![1] else if (position.isSpecified) position.y.value.toString() else "-10000"
        val w = if (keepOld) old!![2] else size.width.value.toString()
        val h = if (keepOld) old!![3] else size.height.value.toString()
        val max = if (placement == WindowPlacement.Maximized) "1" else "0"
        Prefs.set(KEY, listOf(x, y, w, h, max).joinToString(","))
    }
}
