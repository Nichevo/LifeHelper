package app.lifehelper.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ui.theme.Palette

/** Cards stop growing past this, so lines stay easy to read in a big PC window. */
val ReadableWidth = 720.dp

/** How wide a page of cards may grow on a big PC window: three columns of cards at most. */
val PageFlowWidth = 1500.dp

/** From this width (a big PC window) screens use three columns instead of two. */
val VeryWideFrom = 1100.dp

@Composable
fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/** True for a big window, such as a PC window that's most of the screen. */
@Composable
fun isVeryWide(): Boolean = windowWidth() >= VeryWideFrom

/** A scrollbar you can drag, where the device has a mouse. Nothing on the phone. */
@Composable
expect fun PaneScrollbar(state: ScrollState, modifier: Modifier)

/** Room kept clear on the right for [PaneScrollbar], so it never sits on top of a card. */
expect val ScrollbarRoom: Dp

/**
 * A column that scrolls on its own, with a scrollbar on a PC, and that stops widening past
 * [maxWidth]. Each side of a two- or three-column screen is one of these.
 */
@Composable
fun ScrollPane(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    padding: PaddingValues = PaddingValues(0.dp),
    spacing: Dp = 14.dp,
    maxWidth: Dp = ReadableWidth,
    center: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().verticalScroll(state).padding(padding).padding(end = ScrollbarRoom)
                .wrapContentWidth(if (center) Alignment.CenterHorizontally else Alignment.Start).widthIn(max = maxWidth),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
        PaneScrollbar(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/** What [LhCard] marks itself with, so [CardFlow] knows which children are cards. */
const val FlowCard = "lh-card"

/** Narrowest a card gets when [CardFlow] puts cards side by side. */
val FlowColumnMin = 460.dp

/**
 * A page's cards, side by side in two or three columns when there's room, as on a big PC
 * window, and one above the other otherwise. Cards in a run go to whichever column is
 * shortest, so the columns stay even. Anything that isn't a card (a title, a hint, a button)
 * runs across the full width and starts a new run below it.
 */
@Composable
fun CardFlow(
    modifier: Modifier = Modifier,
    spacing: Dp = 14.dp,
    minColumn: Dp = FlowColumnMin,
    maxColumns: Int = 3,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val width = constraints.maxWidth
        val columns = ((width + gap) / (minColumn.roundToPx() + gap)).coerceIn(1, maxColumns)
        val colWidth = (width - gap * (columns - 1)) / columns
        val full = Constraints(maxWidth = width)
        val narrow = Constraints(minWidth = colWidth, maxWidth = colWidth)
        class Spot(val p: Placeable, val x: Int, val y: Int)
        val spots = ArrayList<Spot>(measurables.size)
        var top = 0
        val tops = IntArray(columns)
        var inRun = false
        fun endRun() {
            if (inRun) top = tops.max()
            inRun = false
        }
        measurables.forEach { m ->
            if (columns > 1 && m.layoutId == FlowCard) {
                if (!inRun) {
                    tops.fill(top)
                    inRun = true
                }
                val c = tops.indices.minBy { tops[it] }
                val p = m.measure(narrow)
                spots += Spot(p, c * (colWidth + gap), tops[c])
                tops[c] += p.height + gap
            } else {
                endRun()
                val p = m.measure(full)
                if (p.height == 0) return@forEach
                spots += Spot(p, 0, top)
                top += p.height + gap
            }
        }
        endRun()
        val height = (top - gap).coerceAtLeast(0)
        layout(width, height) { spots.forEach { it.p.place(it.x, it.y) } }
    }
}

/** A tappable thing, with a hand pointer when a mouse is over it. */
fun Modifier.tappable(onClick: () -> Unit): Modifier = pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick)

/** A white block of rows with lines between them, like a phone's settings list. */
@Composable
fun RowGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(16.dp)), content = content)
}

/** A small heading above a [RowGroup]. */
@Composable
fun GroupHeading(text: String) {
    Text(
        text.uppercase(), color = Palette.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

/** One row in a [RowGroup]: a title, a line saying what's inside, and an arrow. */
@Composable
fun PageRow(title: String, hint: String?, selected: Boolean = false, first: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    if (!first) HorizontalDivider(color = Palette.Ground, thickness = 1.dp)
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) Palette.TealSoft else Color.Transparent, RoundedCornerShape(16.dp))
            .tappable(onClick).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            hint?.let { Hint(it) }
        }
        if (trailing != null) trailing() else Text("›", color = Palette.Muted, fontSize = 20.sp)
    }
}

/** "‹ Me" at the top of a page, to go back up. */
@Composable
fun BackLink(label: String, onBack: () -> Unit) {
    TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp), modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
        Text("‹ $label", color = Palette.TealDeep, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Back for devices without a back gesture: the PC's Esc key goes to the newest screen that
 * asked for it through [PlatformBackHandler].
 */
object BackKeys {
    private val handlers = mutableListOf<() -> Unit>()

    fun add(handler: () -> Unit) { handlers += handler }
    fun remove(handler: () -> Unit) { handlers.remove(handler) }

    /** Goes back one step. False when there's nowhere to go back to. */
    fun back(): Boolean {
        val top = handlers.lastOrNull() ?: return false
        top()
        return true
    }
}

/** Keyboard shortcuts for a PC: Ctrl+1 to 4 for the tabs, Ctrl+5 to 7 for the timeline, the map and the journal, Ctrl+K for "Go to", Esc for back. */
object AppKeys {
    fun handle(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val plainCtrl = event.isCtrlPressed && !event.isAltPressed && !event.isShiftPressed
        if (plainCtrl) {
            val tab = when (event.key) {
                Key.One -> Tab.TODAY
                Key.Two -> Tab.TOOLS
                Key.Three -> Tab.INSIGHTS
                Key.Four -> Tab.ME
                Key.Five -> Tab.TIMELINE
                Key.Six -> Tab.MAP
                Key.Seven -> Tab.JOURNAL
                else -> null
            }
            if (tab != null) {
                Navigation.jumpOpen.value = false
                Navigation.request.value = Navigation.GoTab(tab)
                return true
            }
            if (event.key == Key.K) {
                Navigation.jumpOpen.value = !Navigation.jumpOpen.value
                return true
            }
        }
        if (event.key == Key.Escape && !event.isCtrlPressed && !event.isAltPressed) {
            if (Navigation.jumpOpen.value) {
                Navigation.jumpOpen.value = false
                return true
            }
            return BackKeys.back()
        }
        return false
    }
}
