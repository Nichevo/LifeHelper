package app.lifehelper.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemindersTest {
    private val s = ReminderSettings()
    private fun r(kind: ReminderKind) = s.reminders.first { it.kind == kind }

    @Test fun quietHoursWrapPastMidnight() {
        assertTrue(ReminderPlan.inQuietHours(22 * 60, s))
        assertTrue(ReminderPlan.inQuietHours(3 * 60, s))
        assertFalse(ReminderPlan.inQuietHours(8 * 60 + 30, s))
        assertFalse(ReminderPlan.inQuietHours(12 * 60, s.copy(quietStart = 0, quietEnd = 0)))
    }

    @Test fun nextFiresTodayOrTomorrow() {
        val now = LocalDateTime.of(2026, 12, 9, 10, 0) // a Wednesday
        assertEquals(LocalDateTime.of(2026, 12, 9, 13, 0), ReminderPlan.next(r(ReminderKind.MIDDAY), s, now))
        assertEquals(LocalDateTime.of(2026, 12, 10, 8, 30), ReminderPlan.next(r(ReminderKind.MORNING), s, now))
    }

    @Test fun weeklyWaitsForItsDayAndDaysOffAreSkipped() {
        val now = LocalDateTime.of(2026, 12, 9, 10, 0)
        assertEquals(LocalDateTime.of(2026, 12, 13, 19, 0), ReminderPlan.next(r(ReminderKind.WEEKLY), s, now))
        val off = s.copy(daysOff = setOf(4)) // Thursday
        assertEquals(LocalDateTime.of(2026, 12, 11, 8, 30), ReminderPlan.next(r(ReminderKind.MORNING), off, now))
    }

    @Test fun disabledOrQuietRemindersNeverFire() {
        val now = LocalDateTime.of(2026, 12, 9, 10, 0)
        assertNull(ReminderPlan.next(r(ReminderKind.MORNING).copy(enabled = false), s, now))
        assertNull(ReminderPlan.next(r(ReminderKind.EVENING).copy(minute = 23 * 60), s, now))
    }

    @Test fun skipsWhenAlreadyCheckedIn() {
        val today = LocalDate.of(2026, 12, 9).toEpochDay()
        var st = JournalState()
        assertTrue(ReminderPlan.shouldShow(ReminderKind.MORNING, st, today))
        st = Journal.logMood(st, MoodLog(today, 1, 4))
        assertFalse(ReminderPlan.shouldShow(ReminderKind.MORNING, st, today))
        assertTrue(ReminderPlan.shouldShow(ReminderKind.EVENING, st, today))
        assertEquals(4, Journal.moodToday(st, today))
        st = ReminderPlan.update(st) { it.copy(skipIfCheckedIn = false) }
        assertTrue(ReminderPlan.shouldShow(ReminderKind.MORNING, st, today))
    }

    @Test fun moodLogsRoundTripAndValidate() {
        val st = Journal.logMood(JournalState(), MoodLog(5, 10, 2))
        assertEquals(st, Journal.decode(Journal.encode(st)))
        assertFailsWith<IllegalArgumentException> { MoodLog(5, 10, 9) }
    }

    @Test fun setReminderReplacesByKind() {
        val st = ReminderPlan.setReminder(JournalState(), r(ReminderKind.MIDDAY).copy(minute = 14 * 60))
        assertEquals(14 * 60, st.settings.reminders.reminders.first { it.kind == ReminderKind.MIDDAY }.minute)
        assertEquals(4, st.settings.reminders.reminders.size)
    }
}

class WidgetSummaryTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())

    @Test fun promptIsStableForTheDayAndClearsOnceAnswered() {
        var s = JournalState()
        val a = WidgetSummary.build(s, library, 100)
        assertEquals(a.promptId, WidgetSummary.build(s, library, 100).promptId)
        s = Journal.addEntry(s, Entry(id = "e", day = 100, createdAt = 1, promptId = a.promptId!!, mood = 4, stress = 2))
        val b = WidgetSummary.build(s, library, 100)
        assertTrue(b.checkedIn)
        assertNull(b.promptId)
        assertEquals(1, b.daysThisWeek)
        assertEquals(listOf(null, null, null, null, null, null, 2.0), b.weekStress)
        assertEquals(4, b.moodToday)
    }
}
