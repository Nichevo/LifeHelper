package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Format
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.ProfileLogic
import app.lifehelper.core.Scenes
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Handle { DOT, LOW, HIGH }

/**
 * A spectrum between two poles: a dot for "usually" and a shaded band for "it depends".
 * Tap to move the dot; drag the dot or either end of the band.
 */
@Composable
fun SpectrumSlider(
    left: String,
    right: String,
    usual: Int, low: Int, high: Int,
    onChange: (usual: Int, low: Int, high: Int) -> Unit,
    previous: Int? = null,
) {
    val current by rememberUpdatedState(Triple(usual, low, high))
    val change by rememberUpdatedState(onChange)
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(56.dp)
                .semantics { contentDescription = "Spectrum from $left to $right" }
                .pointerInput(Unit) {
                    detectTapGestures { o ->
                        val v = (o.x / size.width * 100).roundToInt().coerceIn(0, 100)
                        val (u, lo, hi) = current
                        val span = (hi - lo)
                        // Keep the band around the dot when it moves.
                        val nLo = (v - (u - lo)).coerceIn(0, v)
                        val nHi = (nLo + span).coerceIn(v, 100)
                        change(v, nLo, nHi)
                    }
                }
                .pointerInput(Unit) {
                    var handle = Handle.DOT
                    // Sideways only, so scrolling the page over the slider doesn't move the dot.
                    detectHorizontalDragGestures(
                        onDragStart = { o ->
                            val v = o.x / size.width * 100
                            val (u, lo, hi) = current
                            handle = when {
                                hi > lo && abs(v - lo) < abs(v - u) && abs(v - lo) <= abs(v - hi) -> Handle.LOW
                                hi > lo && abs(v - hi) < abs(v - u) -> Handle.HIGH
                                else -> Handle.DOT
                            }
                        },
                        onHorizontalDrag = { pc, _ ->
                            val v = (pc.position.x / size.width * 100).roundToInt().coerceIn(0, 100)
                            val (u, lo, hi) = current
                            when (handle) {
                                Handle.DOT -> change(v, lo.coerceAtMost(v), hi.coerceAtLeast(v))
                                Handle.LOW -> change(u, v.coerceAtMost(u), hi)
                                Handle.HIGH -> change(u, lo, v.coerceAtLeast(u))
                            }
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height / 2
                val x = { p: Int -> p / 100f * size.width }
                drawLine(Palette.Line, Offset(0f, cy), Offset(size.width, cy), 6f)
                if (high > low) {
                    drawRoundRect(
                        Palette.Mint.copy(alpha = 0.6f),
                        topLeft = Offset(x(low), cy - 16f),
                        size = Size(x(high) - x(low), 32f),
                        cornerRadius = CornerRadius(16f, 16f),
                    )
                    drawLine(Palette.TealDeep, Offset(x(low), cy - 22f), Offset(x(low), cy + 22f), 5f)
                    drawLine(Palette.TealDeep, Offset(x(high), cy - 22f), Offset(x(high), cy + 22f), 5f)
                }
                previous?.let { drawCircle(Palette.Muted, 12f, Offset(x(it), cy), style = Stroke(3f)) }
                drawCircle(Color.White, 22f, Offset(x(usual), cy))
                drawCircle(Palette.Teal, 17f, Offset(x(usual), cy))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(left, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
            Text(right, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        }
    }
}

/** A two-way grid: tap or drag to place yourself. Labels are left, right, bottom, top. */
@Composable
fun GridPicker(labels: List<String>, x: Int?, y: Int?, onChange: (Int, Int) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(labels[3], fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(16.dp))
                .background(Palette.TealSoft).border(1.dp, Palette.Line, RoundedCornerShape(16.dp))
                .semantics { contentDescription = "Grid: ${labels[0]} to ${labels[1]} across, ${labels[2]} to ${labels[3]} up" }
                .pointerInput(Unit) {
                    fun report(o: Offset) = change(
                        (o.x / size.width * 100).roundToInt().coerceIn(0, 100),
                        ((1 - o.y / size.height) * 100).roundToInt().coerceIn(0, 100),
                    )
                    detectTapGestures { report(it) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { c, _ ->
                        change(
                            (c.position.x / size.width * 100).roundToInt().coerceIn(0, 100),
                            ((1 - c.position.y / size.height) * 100).roundToInt().coerceIn(0, 100),
                        )
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawLine(Palette.Line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3f)
                drawLine(Palette.Line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3f)
                if (x != null && y != null) {
                    val p = Offset(x / 100f * size.width, (1 - y / 100f) * size.height)
                    drawCircle(Color.White, 24f, p)
                    drawCircle(Palette.Teal, 18f, p)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels[0], fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
            Text(labels[2], fontSize = 12.sp, color = Palette.Muted)
            Text(labels[1], fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        }
    }
}

private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy")

/** A quick question answered on a spectrum or a two-way grid. */
@Composable
fun ScaledQuestionBody(item: LibraryItem, today: Long) {
    val state = Repo.state.value
    val prev = ProfileLogic.previousAnswer(state, item.id)
    if (item.format == Format.SPECTRUM) {
        var usual by rememberSaveable(item.id) { mutableIntStateOf(prev?.usual ?: 50) }
        var low by rememberSaveable(item.id) { mutableIntStateOf(prev?.low ?: usual) }
        var high by rememberSaveable(item.id) { mutableIntStateOf(prev?.high ?: usual) }
        Hint("Drag the dot. Widen the shaded band if it depends.")
        SpectrumSlider(item.choices[0], item.choices[1], usual, low, high, { u, l, h -> usual = u; low = l; high = h }, previous = prev?.usual)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("It depends", high > low, {
                if (high > low) { low = usual; high = usual } else { low = (usual - 20).coerceAtLeast(0); high = (usual + 20).coerceAtMost(100) }
            })
        }
        prev?.let { pa -> pa.usual?.let { p -> pa.day to p } }?.let { (day, p) ->
            val date = LocalDate.ofEpochDay(day).format(monthYear)
            val moved = when {
                usual - p >= 15 -> "Your answer in $date was further left."
                p - usual >= 15 -> "Your answer in $date was further right."
                else -> "About where you were in $date."
            }
            Hint(moved, Palette.TealDeep)
        }
        PrimaryButton("Save", { Repo.update { Scenes.afterAnswer(ProfileLogic.answerSpectrum(it, item, usual, low, high, today), Repo.byId, today) } })
    } else {
        var x by rememberSaveable(item.id) { mutableStateOf(prev?.usual) }
        var y by rememberSaveable(item.id) { mutableStateOf(prev?.y) }
        Hint("Tap where you sit.")
        GridPicker(item.choices, x, y) { a, b -> x = a; y = b }
        PrimaryButton("Save", {
            val gx = x ?: return@PrimaryButton
            val gy = y ?: return@PrimaryButton
            Repo.update { Scenes.afterAnswer(ProfileLogic.answerGrid(it, item, gx, gy, today), Repo.byId, today) }
        }, enabled = x != null && y != null)
    }
}

/** A question about you: tap to answer where one tap is enough. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickQuestionBody(item: LibraryItem, today: Long) {
    val picked = remember(item.id) { mutableStateListOf<String>() }
    Text(item.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink, lineHeight = 25.sp)
    when (item.format) {
        Format.SPECTRUM, Format.GRID -> ScaledQuestionBody(item, today)
        Format.THIS_OR_THAT, Format.PICK_ONE -> {
            Hint("Tap the closest.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c ->
                    SelectChip(c, false, { Repo.update { Scenes.afterAnswer(ProfileLogic.answerQuickQuestion(it, item, listOf(c), today), Repo.byId, today) } }, pill = false)
                }
            }
        }
        else -> {
            Hint("Pick any that fit.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEach { c ->
                    SelectChip(c, c in picked, { if (c in picked) picked.remove(c) else picked.add(c) }, pill = false)
                }
            }
            PrimaryButton("Save", {
                Repo.update { Scenes.afterAnswer(ProfileLogic.answerQuickQuestion(it, item, picked.toList(), today), Repo.byId, today) }
            }, enabled = picked.isNotEmpty())
        }
    }
}
