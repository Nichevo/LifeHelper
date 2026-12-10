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
import android.graphics.Paint
import android.graphics.RectF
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

    /** The four feeling-grid buttons, in the order of [Quadrant]. */
    val feelIds = mapOf(
        Quadrant.WOUND_UP to R.id.feel_wound,
        Quadrant.LIT_UP to R.id.feel_lit,
        Quadrant.LOW to R.id.feel_low,
        Quadrant.SETTLED to R.id.feel_settled,
    )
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

    fun todayViews(context: Context, d: WidgetSummary = summary()): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_today).apply {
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
            feelIds.forEach { (q, id) ->
                val selected = !d.private && d.quadrantToday == q
                setInt(id, "setBackgroundResource", if (selected) R.drawable.widget_button else R.drawable.widget_button_soft)
                setOnClickPendingIntent(id, logFeeling(context, q, "widget"))
            }
        }

    fun weekViews(context: Context, d: WidgetSummary = summary()): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_week).apply {
            setOnClickPendingIntent(R.id.widget_root, open(context, ACTION_WEEK, 3))
            if (d.private) {
                setViewVisibility(R.id.widget_bars, View.GONE)
                setViewVisibility(R.id.widget_private, View.VISIBLE)
                setViewVisibility(R.id.widget_avgs, View.GONE)
                setViewVisibility(R.id.widget_intention, View.GONE)
                setTextViewText(R.id.widget_days, "")
                return@apply
            }
            setViewVisibility(R.id.widget_bars, View.VISIBLE)
            setViewVisibility(R.id.widget_private, View.GONE)
            setTextViewText(R.id.widget_days, days(d))
            setImageViewBitmap(R.id.widget_bars, bars(context, d.weekStress))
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
        RemoteViews(context.packageName, R.layout.widget_reset).apply {
            setOnClickPendingIntent(R.id.widget_root, open(context, ACTION_RESET, 2))
        }

    fun panicViews(context: Context): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_panic).apply {
            setOnClickPendingIntent(R.id.widget_root, open(context, ACTION_PANIC, 4))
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
        Repo.init(context)
        manager.updateAppWidget(ids, Widgets.todayViews(context))
    }
}

class WeekWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Repo.init(context)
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
        Repo.init(context)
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
        Widgets.refresh(context, force = true)
        val notification = intent.getIntExtra(Widgets.EXTRA_NOTIFICATION, 0)
        if (notification != 0) {
            context.getSystemService(android.app.NotificationManager::class.java).cancel(notification)
        }
    }
}
