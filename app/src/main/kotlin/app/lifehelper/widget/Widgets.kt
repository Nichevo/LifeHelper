package app.lifehelper.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.lifehelper.MainActivity
import app.lifehelper.R
import app.lifehelper.core.Journal
import app.lifehelper.data.Repo

/**
 * Home-screen widgets. The home screen is not behind the app lock, so widgets never show
 * anything the person wrote: only whether they checked in, a day count, and their
 * chosen intention (picked from the app's own suggestions).
 */
object Widgets {
    const val ACTION_CHECK_IN = "app.lifehelper.action.CHECK_IN"
    const val ACTION_RESET = "app.lifehelper.action.RESET"

    private data class TodayData(val checkedIn: Boolean, val days: Int, val intention: String?)
    @Volatile private var last: TodayData? = null

    private fun open(context: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun todayData(): TodayData {
        val s = Repo.state.value
        val today = Repo.today()
        return TodayData(
            checkedIn = Journal.entriesForDay(s, today).isNotEmpty(),
            days = Journal.daysAnsweredThisWeek(s, today),
            intention = Journal.currentIntention(s, today),
        )
    }

    fun todayViews(context: Context): RemoteViews {
        val d = todayData()
        return RemoteViews(context.packageName, R.layout.widget_today).apply {
            setTextViewText(
                R.id.widget_status,
                context.getString(if (d.checkedIn) R.string.widget_checked_in else R.string.widget_not_checked_in),
            )
            val sub = when {
                d.intention != null -> "This week: ${d.intention}"
                d.days > 0 -> "${d.days} of the last 7 days"
                else -> context.getString(R.string.widget_sub_default)
            }
            setTextViewText(R.id.widget_sub, sub)
            setTextViewText(R.id.widget_checkin, if (d.checkedIn) "Open" else context.getString(R.string.widget_check_in))
            setOnClickPendingIntent(R.id.widget_checkin, open(context, ACTION_CHECK_IN, 1))
            setOnClickPendingIntent(R.id.widget_status, open(context, ACTION_CHECK_IN, 1))
            setOnClickPendingIntent(R.id.widget_reset, open(context, ACTION_RESET, 2))
            setViewVisibility(R.id.widget_sub, View.VISIBLE)
        }
    }

    fun resetViews(context: Context): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_reset).apply {
            setOnClickPendingIntent(R.id.widget_root, open(context, ACTION_RESET, 2))
        }

    /** Redraws the Today widgets if what they show has changed. */
    fun refresh(context: Context, force: Boolean = false) {
        val d = todayData()
        if (!force && d == last) return
        last = d
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
        if (ids.isNotEmpty()) mgr.updateAppWidget(ids, todayViews(context))
    }
}

class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Repo.init(context)
        manager.updateAppWidget(ids, Widgets.todayViews(context))
    }
}

class ResetWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, Widgets.resetViews(context))
    }
}
