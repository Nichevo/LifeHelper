package app.lifehelper.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import app.lifehelper.R
import app.lifehelper.core.ReminderKind
import app.lifehelper.core.ReminderPlan
import app.lifehelper.data.Repo
import app.lifehelper.widget.Widgets
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Check-in reminders. Times come from [ReminderPlan] in core. Alarms are inexact (a
 * ten-minute window) so they need no special permission and are kind to the battery.
 * Notifications only use the app's own fixed wording, never anything the person wrote.
 */
object Reminders {
    private const val CHANNEL = "checkins"
    const val ACTION_FIRE = "app.lifehelper.action.REMINDER"
    const val ACTION_SNOOZE = "app.lifehelper.action.SNOOZE"
    private const val EXTRA_KIND = "kind"
    private const val WINDOW_MS = 10 * 60 * 1000L
    private const val SNOOZE_MS = 30 * 60 * 1000L

    fun notificationId(kind: ReminderKind) = 50 + kind.ordinal

    fun canNotify(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.reminder_channel_desc)
            },
        )
    }

    private fun alarm(context: Context, kind: ReminderKind, action: String = ACTION_FIRE): PendingIntent =
        PendingIntent.getBroadcast(
            context, 200 + kind.ordinal + if (action == ACTION_SNOOZE) 10 else 0,
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_KIND, kind.name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** When each reminder last fired. Times only, so nothing personal is kept here. */
    private fun firedPrefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    private fun lastFired(context: Context, kind: ReminderKind): LocalDateTime? =
        firedPrefs(context).getLong(kind.name, 0L).takeIf { it > 0 }
            ?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }

    /**
     * Cancels and re-sets every reminder from the current settings. With [catchUp], one that was due
     * just now but never came is set to come straight away; used when the app starts, not when the
     * person changes a time.
     */
    fun scheduleAll(context: Context, catchUp: Boolean = false) {
        app.lifehelper.initData(context)
        val s = Repo.state.value.settings.reminders
        val now = LocalDateTime.now()
        ReminderKind.entries.forEach { kind ->
            val r = s.reminders.firstOrNull { it.kind == kind }
            schedule(
                context, kind,
                r?.let { if (catchUp) ReminderPlan.nextOrMissed(it, s, now, lastFired(context, kind)) else ReminderPlan.next(it, s, now) },
            )
        }
    }

    private fun schedule(context: Context, kind: ReminderKind, at: LocalDateTime?) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = alarm(context, kind)
        am.cancel(pi)
        if (at == null) return
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setWindow(AlarmManager.RTC_WAKEUP, millis, WINDOW_MS, pi)
    }

    fun snooze(context: Context, kind: ReminderKind) {
        val s = Repo.state.value.settings.reminders
        val at = LocalDateTime.now().plusMinutes(30)
        if (ReminderPlan.inQuietHours(at.hour * 60 + at.minute, s)) return
        context.getSystemService(AlarmManager::class.java)
            .setWindow(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + SNOOZE_MS, WINDOW_MS, alarm(context, kind, ACTION_SNOOZE))
    }

    internal fun fire(context: Context, kind: ReminderKind, rescheduleAfter: Boolean) {
        app.lifehelper.initData(context)
        val now = LocalDateTime.now()
        val s = Repo.state.value.settings.reminders
        val r = s.reminders.firstOrNull { it.kind == kind }
        val quiet = ReminderPlan.inQuietHours(now.hour * 60 + now.minute, s)
        // Only the scheduled alarm can repeat itself; "Later" is always the person's own ask.
        val repeat = rescheduleAfter && r != null && ReminderPlan.alreadyFired(r, s, now, lastFired(context, kind))
        if (rescheduleAfter) firedPrefs(context).edit().putLong(kind.name, System.currentTimeMillis()).apply()
        if (!repeat && !quiet && ReminderPlan.shouldShow(kind, Repo.state.value, Repo.today())) show(context, kind)
        if (rescheduleAfter) {
            // Look from a minute ahead so a slightly early alarm does not schedule itself again today.
            schedule(context, kind, r?.let { ReminderPlan.next(it, s, now.plusMinutes(1)) })
        }
    }

    fun show(context: Context, kind: ReminderKind) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val id = notificationId(kind)
        val tap = when (kind) {
            ReminderKind.MIDDAY -> Widgets.open(context, Widgets.ACTION_RESET, 30)
            ReminderKind.WEEKLY -> Widgets.open(context, Widgets.ACTION_WEEK, 31)
            else -> Widgets.open(context, Widgets.ACTION_CHECK_IN, 32)
        }
        val b = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(kind.title)
            .setContentText(kind.text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_REMINDER)
        when (kind) {
            ReminderKind.MORNING -> {
                val views = RemoteViews(context.packageName, R.layout.notification_mood).apply {
                    setTextViewText(R.id.notif_title, kind.title)
                    Widgets.feelIds.forEach { (q, v) ->
                        setOnClickPendingIntent(v, Widgets.logFeeling(context, q, "reminder", id))
                    }
                }
                b.setStyle(Notification.DecoratedCustomViewStyle()).setCustomContentView(views).setCustomBigContentView(views)
            }
            ReminderKind.MIDDAY -> {
                b.addAction(Notification.Action.Builder(null, "2-min reset", Widgets.open(context, Widgets.ACTION_RESET, 30)).build())
                b.addAction(Notification.Action.Builder(null, "Later", alarmAction(context, kind, id)).build())
            }
            else -> b.addAction(Notification.Action.Builder(null, "Later", alarmAction(context, kind, id)).build())
        }
        context.getSystemService(NotificationManager::class.java).notify(id, b.build())
    }

    private fun alarmAction(context: Context, kind: ReminderKind, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, 300 + kind.ordinal,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_LATER).putExtra(EXTRA_KIND, kind.name).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    const val ACTION_LATER = "app.lifehelper.action.LATER"

    fun kindOf(intent: Intent): ReminderKind? =
        intent.getStringExtra(EXTRA_KIND)?.let { n -> ReminderKind.entries.firstOrNull { it.name == n } }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = Reminders.kindOf(intent) ?: return
        when (intent.action) {
            Reminders.ACTION_FIRE -> Reminders.fire(context, kind, rescheduleAfter = true)
            Reminders.ACTION_SNOOZE -> Reminders.fire(context, kind, rescheduleAfter = false)
            Reminders.ACTION_LATER -> {
                context.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("id", 0))
                app.lifehelper.initData(context)
                Reminders.snooze(context, kind)
            }
        }
    }
}

/** Alarms are cleared on reboot, app update and clock changes, so set them again. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.scheduleAll(context, catchUp = true)
    }
}
