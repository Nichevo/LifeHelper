package app.lifehelper.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.Serializable

@Serializable
enum class ReminderKind(val title: String, val text: String) {
    MORNING("How's today going?", "Tap where you are to check in."),
    MIDDAY("Quick stress check", "Shoulders, jaw, breathing: how are they?"),
    EVENING("Today's question is ready", "One short answer is enough."),
    WEEKLY("Time for your weekly review", "Look back at the week and pick one thing for next week."),
}

@Serializable
data class Reminder(
    val kind: ReminderKind,
    val enabled: Boolean,
    /** Minutes after midnight. */
    val minute: Int,
    /** For WEEKLY: ISO day of week, 1 = Monday ... 7 = Sunday. */
    val dayOfWeek: Int = 7,
)

@Serializable
data class ReminderSettings(
    val reminders: List<Reminder> = listOf(
        Reminder(ReminderKind.MORNING, true, 8 * 60 + 30),
        Reminder(ReminderKind.MIDDAY, true, 13 * 60),
        Reminder(ReminderKind.EVENING, true, 20 * 60),
        Reminder(ReminderKind.WEEKLY, true, 19 * 60, dayOfWeek = 7),
    ),
    val skipIfCheckedIn: Boolean = true,
    val quietStart: Int = 21 * 60 + 30,
    val quietEnd: Int = 7 * 60 + 30,
    /** ISO days with no reminders at all. */
    val daysOff: Set<Int> = emptySet(),
)

/** Pure scheduling rules for reminders, so they can be tested off the phone. */
object ReminderPlan {

    fun inQuietHours(minute: Int, s: ReminderSettings): Boolean =
        if (s.quietStart == s.quietEnd) false
        else if (s.quietStart < s.quietEnd) minute >= s.quietStart && minute < s.quietEnd
        else minute >= s.quietStart || minute < s.quietEnd

    /** The next time this reminder should fire after [now], or null if it never can. */
    fun next(r: Reminder, s: ReminderSettings, now: LocalDateTime): LocalDateTime? {
        if (!r.enabled || inQuietHours(r.minute, s)) return null
        val time = LocalTime.of(r.minute / 60, r.minute % 60)
        for (i in 0..14) {
            val day = now.toLocalDate().plusDays(i.toLong())
            val at = LocalDateTime.of(day, time)
            if (!at.isAfter(now)) continue
            if (day.dayOfWeek.value in s.daysOff) continue
            if (r.kind == ReminderKind.WEEKLY && day.dayOfWeek != DayOfWeek.of(r.dayOfWeek)) continue
            return at
        }
        return null
    }

    /** How late a reminder may still be shown if its alarm was lost, for example to a restart. */
    const val CATCH_UP_MINUTES = 60L

    /** The latest time this reminder should have fired within the catch-up window, or null. */
    private fun lastDue(r: Reminder, s: ReminderSettings, now: LocalDateTime): LocalDateTime? =
        next(r, s, now.minusMinutes(CATCH_UP_MINUTES))?.takeIf { !it.isAfter(now) }

    /**
     * When to set the alarm while the app is starting: a reminder that was due just now but never
     * fired comes first, otherwise the next one. Without this, the app starting between a
     * reminder's time and its (inexact) alarm would drop it for the day.
     */
    fun nextOrMissed(r: Reminder, s: ReminderSettings, now: LocalDateTime, lastFired: LocalDateTime?): LocalDateTime? {
        val due = lastDue(r, s, now)
        return if (due != null && (lastFired == null || lastFired.isBefore(due))) due else next(r, s, now)
    }

    /** True if this occurrence was already handled, so a second alarm for it should do nothing. */
    fun alreadyFired(r: Reminder, s: ReminderSettings, now: LocalDateTime, lastFired: LocalDateTime?): Boolean {
        val due = lastDue(r, s, now) ?: return false
        return lastFired != null && !lastFired.isBefore(due)
    }

    /** Whether a reminder that is due now should actually be shown. */
    fun shouldShow(kind: ReminderKind, state: JournalState, today: Long): Boolean {
        val s = state.settings.reminders
        if (!s.skipIfCheckedIn) return true
        val answered = Journal.promptAnswered(state, today)
        val moodLogged = state.moodLogs.any { it.day == today } || state.feelings.any { it.day == today }
        return when (kind) {
            ReminderKind.MORNING -> !answered && !moodLogged
            // Writing is optional, so any of the day's questions counts.
            ReminderKind.EVENING -> !Journal.anythingAnswered(state, today)
            ReminderKind.MIDDAY -> true
            ReminderKind.WEEKLY -> WeeklyReview.noteWeekEnd(today).let { end -> state.weeklyNotes.none { it.weekEnd == end } }
        }
    }

    fun update(state: JournalState, change: (ReminderSettings) -> ReminderSettings): JournalState =
        state.copy(settings = state.settings.copy(reminders = change(state.settings.reminders)))

    fun setReminder(state: JournalState, r: Reminder): JournalState =
        update(state) { s -> s.copy(reminders = s.reminders.map { if (it.kind == r.kind) r else it }) }
}
