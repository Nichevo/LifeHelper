package app.lifehelper.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlin.test.Test
import kotlin.test.assertEquals

/** Cards side by side on a big PC window, one above the other on a narrow one. */
class CardFlowTest {
    private data class Spot(val x: Int, val y: Int, val w: Int)

    private fun place(width: Int, content: @Composable (MutableMap<String, Spot>) -> Unit): Map<String, Spot> {
        val spots = mutableMapOf<String, Spot>()
        ImageComposeScene(width, 2000, Density(1f)) { content(spots) }.use { it.render() }
        return spots
    }

    @Composable
    private fun Item(name: String, height: Int, card: Boolean, spots: MutableMap<String, Spot>) {
        val mark = if (card) Modifier.layoutId(FlowCard) else Modifier
        Box(
            mark.fillMaxWidth().height(height.dp).onGloballyPositioned {
                val p = it.positionInParent()
                spots[name] = Spot(p.x.toInt(), p.y.toInt(), it.size.width)
            },
        )
    }

    private val page: @Composable (MutableMap<String, Spot>) -> Unit = { s ->
        CardFlow(spacing = 10.dp, minColumn = 400.dp) {
            Item("title", 40, card = false, s)
            Item("a", 300, card = true, s)
            Item("b", 100, card = true, s)
            Item("c", 100, card = true, s)
            Item("hint", 20, card = false, s)
            Item("d", 50, card = true, s)
        }
    }

    @Test fun cardsShareColumnsWhenThereIsRoom() {
        val s = place(1000, page)
        assertEquals(Spot(0, 0, 1000), s["title"])
        assertEquals(Spot(0, 50, 495), s["a"])
        assertEquals(Spot(505, 50, 495), s["b"])
        // The shorter column takes the next card.
        assertEquals(Spot(505, 160, 495), s["c"])
        // A hint goes across the whole width, below the taller column.
        assertEquals(Spot(0, 360, 1000), s["hint"])
        assertEquals(Spot(0, 390, 495), s["d"])
    }

    @Test fun cardsStackInANarrowWindow() {
        val s = place(600, page)
        assertEquals(listOf(0, 50, 360, 470, 580, 610), listOf("title", "a", "b", "c", "hint", "d").map { s[it]!!.y })
        assertEquals(setOf(600), s.values.map { it.w }.toSet())
    }

    @Test fun neverMoreThanThreeColumns() {
        val s = place(2000, page)
        assertEquals(setOf(0, 670, 1340), listOf("a", "b", "c").map { s[it]!!.x }.toSet())
    }
}
