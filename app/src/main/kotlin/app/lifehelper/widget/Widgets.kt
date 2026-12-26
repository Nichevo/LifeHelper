package app.lifehelper.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import app.lifehelper.MainActivity
import app.lifehelper.R
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.Feelings
import app.lifehelper.core.Journal
import app.lifehelper.core.Quadrant
import app.lifehelper.core.MoodLog
import app.lifehelper.core.WidgetSummary
import app.lifehelper.data.Repo
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home-screen widgets. The home screen is not behind the app lock, so widgets never show
 * anything the person wrote. Private mode also hides the prompt, the numbers and the intention.
 */
object Widgets {
    const val ACTION_CHECK_IN = "app.lifehelper.action.CHECK_IN"
    const val ACTION_RESET = "app.lifehelper.action.RESET"
    const val ACTION_WEEK = "app.lifehelper.action.WEEK"
    const val ACTION_LOG_MOOD = "app.lifehelper.action.LOG_MOOD"
    const val ACTION_PANIC = "app.lifehelper.action.PANIC"
    const val EXTRA_QUADRANT = "quadrant"
    const val EXTRA_MOOD = "mood"
    const val EXTRA_SOURCE = "source"
    const val EXTRA_PROMPT = "prompt"
    const val EXTRA_NOTIFICATION = "notification"

    /** The four feeling-grid cells, in the order of [Quadrant]: the tap target, its label and its count on the week widget. */
    private class Cell(val tap: Int, val label: Int, val count: Int, val text: Int, val bg: Int, val bgOn: Int)

    private val cells = mapOf(
        Quadrant.WOUND_UP to Cell(R.id.feel_wound, R.id.label_wound, R.id.count_wound, R.string.feel_wound, R.drawable.widget_cell_wound, R.drawable.widget_cell_wound_on),
        Quadrant.LIT_UP to Cell(R.id.feel_lit, R.id.label_lit, R.id.count_lit, R.string.feel_lit, R.drawable.widget_cell_lit, R.drawable.widget_cell_lit_on),
        Quadrant.LOW to Cell(R.id.feel_low, R.id.label_low, R.id.count_low, R.string.feel_low, R.drawable.widget_cell_low, R.drawable.widget_cell_low_on),
        Quadrant.SETTLED to Cell(R.id.feel_settled, R.id.label_settled, R.id.count_settled, R.string.feel_settled, R.drawable.widget_cell_settled, R.drawable.widget_cell_settled_on),
    )

    /*
     * Each widget hands the launcher one layout per size and the launcher shows the biggest one
     * that fits, so a resize changes the layout at once, with no update from the app. Sizes are in dp.
     */
    private val todayStrip = SizeF(200f, 40f)
    private val todaySmall = SizeF(100f, 100f)
    private val todayWide = SizeF(200f, 100f)
    private val todayTall = SizeF(200f, 230f)
    private val weekSmall = SizeF(100f, 100f)
    private val weekWide = SizeF(200f, 100f)
    private val weekTall = SizeF(200f, 230f)
    private val actionIcon = SizeF(40f, 40f)
    private val actionRow = SizeF(100f, 40f)
    private val actionStacked = SizeF(100f, 100f)

    /** The four feeling buttons by id, used by the morning reminder. */
    val feelIds: Map<Quadrant, Int> = cells.mapValues { it.value.tap }

    @Volatile private var last: WidgetSummary? = null

    fun open(context: Context, action: String, code: Int, prompt: String? = null): PendingIntent =
        PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).setAction(action).putExtra(EXTRA_PROMPT, prompt)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** A tap that saves a feeling check-in in the middle of one area of the grid, without opening the app. */
    fun logFeeling(context: Context, q: Quadrant, source: String, notificationId: Int = 0): PendingIntent =
        PendingIntent.getBroadcast(
            context, 200 + q.ordinal + notificationId * 10,
            Intent(context, MoodReceiver::class.java).setAction(ACTION_LOG_MOOD)
                .putExtra(EXTRA_QUADRANT, q.name).putExtra(EXTRA_SOURCE, source).putExtra(EXTRA_NOTIFICATION, notificationId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** A tap that logs a mood without opening (or unlocking) the app. */
    fun logMood(context: Context, mood: Int, source: String, notificationId: Int = 0): PendingIntent =
        PendingIntent.getBroadcast(
            context, 100 + mood + notificationId * 10,
            Intent(context, MoodReceiver::class.java).setAction(ACTION_LOG_MOOD)
                .putExtra(EXTRA_MOOD, mood).putExtra(EXTRA_SOURCE, source).putExtra(EXTRA_NOTIFICATION, notificationId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun summary(): WidgetSummary = WidgetSummary.build(Repo.state.value, Repo.library, Repo.today(), Repo.hour())

    private fun days(d: WidgetSummary) = "${d.daysThisWeek} of 7 days"

    /**
     * Today: 4x1 is a row of four feeling buttons, 2x2 and 4x2 are the feeling grid with today's
     * check-ins drawn on it as numbered dots, and 4x3 or taller puts today's question over the grid.
     */
    fun todayViews(context: Context, d: WidgetSummary = summary()): RemoteViews = RemoteViews(
        mapOf(
            todayStrip to todayLayout(context, d, R.layout.widget_today_strip, header = false, labelsOnTap = true),
            todaySmall to todayLayout(context, d, R.layout.widget_today_small, header = false, path = SizeF(150f, 150f)),
            todayWide to todayLayout(context, d, R.layout.widget_today, header = false, path = SizeF(330f, 155f)),
            todayTall to todayLayout(context, d, R.layout.widget_today_tall, header = true, path = SizeF(310f, 150f)),
        ),
    )

    /**
     * [labelsOnTap] is for the 4x1 row, where each button is its own label. [path] is the rough size
     * of the grid in dp, for drawing today's dots; null where the layout has no grid.
     */
    private fun todayLayout(
        context: Context,
        d: WidgetSummary,
        layout: Int,
        header: Boolean,
        labelsOnTap: Boolean = false,
        path: SizeF? = null,
    ): RemoteViews =
        RemoteViews(context.packageName, layout).apply {
            if (header) {
                setTextViewText(R.id.widget_date, LocalDate.now().format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())))
                val top = when {
                    d.private -> ""
                    d.checkInsToday > 0 -> "${d.checkInsToday} check-in${if (d.checkInsToday == 1) "" else "s"} today"
                    else -> days(d)
                }
                setTextViewText(R.id.widget_days, top)
                val prompt = when {
                    d.checkedIn -> context.getString(R.string.widget_checked_in)
                    d.private || d.promptText == null -> context.getString(R.string.widget_prompt_ready)
                    else -> d.promptText
                }
                setTextViewText(R.id.widget_prompt, prompt)
                setOnClickPendingIntent(R.id.widget_prompt, open(context, ACTION_CHECK_IN, 1, d.promptId))
                setOnClickPendingIntent(R.id.widget_date, open(context, ACTION_CHECK_IN, 1, d.promptId))
            }
            // Private mode still offers the grid, but doesn't show where today's check-ins landed.
            val dots = path != null && !d.private && d.pathToday.isNotEmpty()
            if (path != null) {
                setViewVisibility(R.id.widget_path, if (dots) View.VISIBLE else View.GONE)
                if (dots) setImageViewBitmap(R.id.widget_path, pathBitmap(context, d.pathToday, path))
            }
            cells.forEach { (q, cell) ->
                // The 4x1 row has no room for dots, so it marks the area of the latest check-in instead.
                val selected = labelsOnTap && !d.private && d.quadrantToday == q
                setInt(cell.tap, "setBackgroundResource", if (selected) cell.bgOn else cell.bg)
                val name = context.getString(cell.text)
                setTextViewText(if (labelsOnTap) cell.tap else cell.label, if (selected) "✓ $name" else name)
                val latest = !d.private && d.quadrantToday == q
                setContentDescription(cell.tap, if (latest) "$name, latest check-in. Tap to check in." else "$name. Tap to check in.")
                setOnClickPendingIntent(cell.tap, logFeeling(context, q, "widget"))
            }
        }

    /**
     * My week: 2x2 is the number of days with the averages, 4x2 adds the stress bars, and 4x3 or taller
     * adds how this week's check-ins spread over the feeling grid.
     */
    fun weekViews(context: Context, d: WidgetSummary = summary()): RemoteViews {
        // One bitmap shared by both layouts that show the bars.
        val chart = if (d.private) null else bars(context, d.weekStress)
        return RemoteViews(
            mapOf(
                weekSmall to weekLayout(context, d, R.layout.widget_week_small, chart = null, grid = false),
                weekWide to weekLayout(context, d, R.layout.widget_week, chart = chart, grid = false),
                weekTall to weekLayout(context, d, R.layout.widget_week_tall, chart = chart, grid = true),
            ),
        )
    }

    private fun weekLayout(context: Context, d: WidgetSummary, layout: Int, chart: Bitmap?, grid: Boolean): RemoteViews =
        RemoteViews(context.packageName, layout).apply {
            setOnClickPendingIntent(R.id.widget_root, open(context, ACTION_WEEK, 3))
            val bars = layout != R.layout.widget_week_small
            if (d.private) {
                if (bars) setViewVisibility(R.id.widget_bars, View.GONE)
                if (grid) setViewVisibility(R.id.widget_week_grid, View.GONE)
                setViewVisibility(R.id.widget_private, View.VISIBLE)
                setViewVisibility(R.id.widget_avgs, View.GONE)
                setViewVisibility(R.id.widget_intention, View.GONE)
                setTextViewText(R.id.widget_days, "")
                if (!bars) setViewVisibility(R.id.widget_days, View.GONE)
                return@apply
            }
            setViewVisibility(R.id.widget_private, View.GONE)
            setTextViewText(R.id.widget_days, days(d))
            if (bars && chart != null) {
                setViewVisibility(R.id.widget_bars, View.VISIBLE)
                setImageViewBitmap(R.id.widget_bars, chart)
            }
            if (grid) {
                setViewVisibility(R.id.widget_week_grid, View.VISIBLE)
                cells.forEach { (q, cell) ->
                    val n = d.quadrantsWeek.getOrElse(q.ordinal) { 0 }
                    setTextViewText(cell.count, "${context.getString(cell.text)}  $n")
                }
            }
            val avgs = listOfNotNull(
                d.avgMood?.let { "Mood %.1f".format(it) },
                d.avgStress?.let { "Stress %.1f".format(it) },
                d.checkInsWeek.takeIf { it > 0 }?.let { "$it check-in${if (it == 1) "" else "s"}" },
            ).joinToString("  ·  ").ifEmpty { "Tap a feeling on the Today widget to start" }
            setViewVisibility(R.id.widget_avgs, View.VISIBLE)
            setTextViewText(R.id.widget_avgs, avgs)
            setViewVisibility(R.id.widget_intention, if (d.intention != null) View.VISIBLE else View.GONE)
            setTextViewText(R.id.widget_intention, d.intention?.let { "This week: $it" } ?: "")
        }

    /**
     * Today's check-ins as numbered dots joined in time order, on a clear bitmap laid over the grid,
     * as in the app. It isn't clickable, so taps still reach the area underneath. [size] is in dp and
     * is stretched to the grid, so it is drawn at about the grid's shape for each layout.
     */
    private fun pathBitmap(context: Context, path: List<Pair<Int, Int>>, size: SizeF): Bitmap {
        // Capped so three layouts' worth of bitmaps stay well inside what a widget update may carry.
        val dp = minOf(context.resources.displayMetrics.density, 2f)
        val w = (size.width * dp).toInt()
        val h = (size.height * dp).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val deep = ContextCompat.getColor(context, R.color.lh_teal_deep)
        val r = 10 * dp
        // Keep dots inside the grid's edge so a check-in in a corner is still a whole dot.
        fun x(pleasant: Int) = r + (pleasant + 100) / 200f * (w - 2 * r)
        fun y(energy: Int) = r + (1 - (energy + 100) / 200f) * (h - 2 * r)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = deep
            alpha = 140
            strokeWidth = 3 * dp
            strokeCap = Paint.Cap.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = deep }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2 * dp
        }
        val num = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10 * dp
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        // A long day shows its latest dots; the numbers still count from the first check-in.
        // Widget taps all land in the middle of an area, so a dot that would cover another is
        // moved along beside it.
        val placed = mutableListOf<Pair<Float, Float>>()
        fun free(px: Float, py: Float) = placed.none { (ox, oy) -> (ox - px) * (ox - px) + (oy - py) * (oy - py) < (1.6f * r) * (1.6f * r) }
        val spots = path.map { p ->
            var px = x(p.second)
            val py = y(p.first)
            var step = 0
            while (!free(px, py) && step < 8) {
                step++
                val dx = 1.8f * r * ((step + 1) / 2) * if (step % 2 == 1) 1 else -1
                px = (x(p.second) + dx).coerceIn(r, w - r)
            }
            placed += px to py
            px to py
        }
        val shown = path.indices.toList().takeLast(MAX_DOTS)
        spots.zipWithNext().drop(path.size - minOf(path.size, MAX_DOTS)).forEach { (a, b) -> c.drawLine(a.first, a.second, b.first, b.second, line) }
        shown.forEach { i ->
            val (cx, cy) = spots[i]
            c.drawCircle(cx, cy, r - dp, fill)
            c.drawCircle(cx, cy, r - dp, ring)
            c.drawText("${i + 1}", cx, cy - (num.descent() + num.ascent()) / 2, num)
        }
        return bmp
    }

    private const val MAX_DOTS = 12

    /** Seven stress bars with day initials, drawn as a bitmap (RemoteViews has no charts). */
    private fun bars(context: Context, stress: List<Double?>): Bitmap {
        val dp = context.resources.displayMetrics.density
        val w = (260 * dp).toInt()
        val h = (64 * dp).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.lh_char_muted)
            textSize = 10 * dp
            textAlign = Paint.Align.CENTER
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelH = 14 * dp
        val slot = w / 7f
        val barW = slot * 0.45f
        val maxH = h - labelH - 2 * dp
        val today = LocalDate.now()
        stress.forEachIndexed { i, v ->
            val cx = slot * i + slot / 2
            val day = today.minusDays((6 - i).toLong())
            c.drawText(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()), cx, h - 2 * dp, label)
            val barH = if (v == null) 3 * dp else maxH * (v / 5.0).toFloat()
            fill.color = ContextCompat.getColor(
                context,
                when {
                    v == null -> R.color.lh_charcoal_soft
                    v >= 4 -> R.color.lh_tense
                    v >= 3 -> R.color.lh_mixed
                    else -> R.color.lh_mint
                },
            )
            val top = maxH - barH
            c.drawRoundRect(RectF(cx - barW / 2, top, cx + barW / 2, maxH), 4 * dp, 4 * dp, fill)
        }
        return bmp
    }

    fun resetViews(context: Context): RemoteViews =
        actionViews(context, R.layout.widget_reset, R.string.widget_reset_label, open(context, ACTION_RESET, 2))

    fun panicViews(context: Context): RemoteViews =
        actionViews(context, R.layout.widget_panic, R.string.widget_panic_label, open(context, ACTION_PANIC, 4))

    /** One-tap widgets: an icon at 1x1, icon and label side by side at 2x1, stacked and larger at 2x2. */
    private fun actionViews(context: Context, row: Int, label: Int, tap: PendingIntent): RemoteViews {
        val text = context.getString(label)
        val icon = RemoteViews(context.packageName, R.layout.widget_action_icon).apply {
            setContentDescription(R.id.widget_icon, text)
            setOnClickPendingIntent(R.id.widget_root, tap)
        }
        val side = RemoteViews(context.packageName, row).apply { setOnClickPendingIntent(R.id.widget_root, tap) }
        val stacked = RemoteViews(context.packageName, R.layout.widget_action_stacked).apply {
            setTextViewText(R.id.widget_label, text)
            setOnClickPendingIntent(R.id.widget_root, tap)
        }
        return RemoteViews(mapOf(actionIcon to icon, actionRow to side, actionStacked to stacked))
    }

    /** Redraws the widgets if what they show has changed. */
    fun refresh(context: Context, force: Boolean = false) {
        val d = summary()
        if (!force && d == last) return
        last = d
        val mgr = AppWidgetManager.getInstance(context)
        mgr.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            .takeIf { it.isNotEmpty() }?.let { mgr.updateAppWidget(it, todayViews(context, d)) }
        mgr.getAppWidgetIds(ComponentName(context, WeekWidget::class.java))
            .takeIf { it.isNotEmpty() }?.let { mgr.updateAppWidget(it, weekViews(context, d)) }
    }
}

class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        app.lifehelper.initData(context)
        manager.updateAppWidget(ids, Widgets.todayViews(context))
    }
}

class WeekWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        app.lifehelper.initData(context)
        manager.updateAppWidget(ids, Widgets.weekViews(context))
    }
}

class ResetWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, Widgets.resetViews(context))
    }
}

class PanicWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, Widgets.panicViews(context))
    }
}

/** Logs a one-tap feeling check-in (or an older 1 to 5 mood) from a widget or a reminder, without opening the app. */
class MoodReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Widgets.ACTION_LOG_MOOD) return
        val quadrant = intent.getStringExtra(Widgets.EXTRA_QUADRANT)?.let { n -> Quadrant.entries.firstOrNull { it.name == n } }
        val mood = intent.getIntExtra(Widgets.EXTRA_MOOD, 0)
        if (quadrant == null && mood !in 1..5) return
        app.lifehelper.initData(context)
        val source = intent.getStringExtra(Widgets.EXTRA_SOURCE) ?: "widget"
        val now = LocalTime.now()
        if (quadrant != null) {
            val check = FeelingCheck(
                id = UUID.randomUUID().toString(),
                day = Repo.today(),
                minute = now.hour * 60 + now.minute,
                createdAt = System.currentTimeMillis(),
                energy = quadrant.energy,
                pleasant = quadrant.pleasant,
                source = source,
            )
            Repo.update { Feelings.add(it, check) }
        } else {
            Repo.update { Journal.logMood(it, MoodLog(Repo.today(), System.currentTimeMillis(), mood, source)) }
        }
        // Hold the process until the check-in is written: Android may stop it once this returns.
        val pending = goAsync()
        Repo.whenSaved { pending.finish() }
        Widgets.refresh(context, force = true)
        val notification = intent.getIntExtra(Widgets.EXTRA_NOTIFICATION, 0)
        if (notification != 0) {
            context.getSystemService(android.app.NotificationManager::class.java).cancel(notification)
        }
    }
}
