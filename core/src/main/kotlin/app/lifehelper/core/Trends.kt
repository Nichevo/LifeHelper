package app.lifehelper.core

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * How things move over time, for the Patterns and Feelings pages: week by week mood and stress,
 * this week against last week, how often a tag comes up, and how parts of the day have shifted.
 * Weeks are runs of seven days that end today, so "this week" matches the rest of the app.
 */
object Trends {
    const val WEEKS = 8
    /** A change smaller than this, on the 1 to 5 scale, counts as steady. */
    private const val MIN_SHIFT = 0.4

    data class Week(
        /** First day of the seven. */
        val start: Long,
        val mood: Double?,
        val stress: Double?,
        /** Days with any mood or stress. */
        val daysIn: Int,
        val checks: Int,
        /** Share of feeling check-ins in each area of the grid; empty when there were none. */
        val share: Map<Quadrant, Double>,
    ) {
        val end: Long get() = start + 6
    }

    /** The last [weeks] weeks, oldest first, ending with this week. */
    fun weeks(state: JournalState, today: Long, weeks: Int = WEEKS): List<Week> =
        (weeks - 1 downTo 0).map { back ->
            val start = today - 7L * back - 6
            val days = start..start + 6
            val moods = days.mapNotNull { Feelings.dayMood(state, it) }
            val stresses = days.mapNotNull { Feelings.dayStress(state, it) }
            val checks = state.feelings.filter { it.day in days }
            Week(
                start,
                moods.takeIf { it.isNotEmpty() }?.average(),
                stresses.takeIf { it.isNotEmpty() }?.average(),
                days.count { Feelings.dayMood(state, it) != null || Feelings.dayStress(state, it) != null },
                checks.size,
                if (checks.isEmpty()) emptyMap() else Quadrant.entries.associateWith { q -> checks.count { it.quadrant == q }.toDouble() / checks.size },
            )
        }

    /**
     * Plain sentences on where mood and stress have gone: the last two weeks against the four before.
     * Null until there is something on both sides.
     */
    fun drift(weeks: List<Week>): List<String> {
        if (weeks.size < 3) return emptyList()
        val recent = weeks.takeLast(2)
        val earlier = weeks.dropLast(2).takeLast(4)
        fun avg(ws: List<Week>, f: (Week) -> Double?) = ws.mapNotNull(f).takeIf { it.isNotEmpty() }?.average()
        val out = mutableListOf<String>()
        val sThen = avg(earlier) { it.stress }
        val sNow = avg(recent) { it.stress }
        if (sThen != null && sNow != null) {
            out += when {
                sNow <= sThen - MIN_SHIFT -> "Stress has eased: ${f1(sThen)} before, ${f1(sNow)} the last two weeks."
                sNow >= sThen + MIN_SHIFT -> "Stress has crept up: ${f1(sThen)} before, ${f1(sNow)} the last two weeks."
                else -> "Stress has held steady around ${f1(sNow)}."
            }
        }
        val mThen = avg(earlier) { it.mood }
        val mNow = avg(recent) { it.mood }
        if (mThen != null && mNow != null) {
            out += when {
                mNow >= mThen + MIN_SHIFT -> "Mood has lifted: ${f1(mThen)} before, ${f1(mNow)} the last two weeks."
                mNow <= mThen - MIN_SHIFT -> "Mood has dipped: ${f1(mThen)} before, ${f1(mNow)} the last two weeks."
                else -> "Mood has held steady around ${f1(mNow)}."
            }
        }
        return out
    }

    // ---- This week against last week ----

    data class Change(val label: String, val then: Double, val now: Double, val lowerIsBetter: Boolean) {
        val diff: Double get() = now - then
        val steady: Boolean get() = abs(diff) < MIN_SHIFT
        val better: Boolean get() = if (lowerIsBetter) diff < 0 else diff > 0
    }

    data class WeekCompare(
        val changes: List<Change>,
        val thisWeek: Week,
        val lastWeek: Week,
        /** One line on the area of the grid that moved most, if any moved by a fifth or more. */
        val gridLine: String?,
        /** Feeling words this week that weren't used in the four weeks before. */
        val newWords: List<String>,
        /** Words used three or more times in the four weeks before that didn't come up this week. */
        val quietWords: List<String>,
    )

    fun compareWeeks(state: JournalState, today: Long): WeekCompare? {
        val (last, now) = weeks(state, today, 2)
        if (now.daysIn == 0 || last.daysIn == 0) return null
        val changes = listOfNotNull(
            if (last.mood != null && now.mood != null) Change("Mood", last.mood, now.mood, lowerIsBetter = false) else null,
            if (last.stress != null && now.stress != null) Change("Stress", last.stress, now.stress, lowerIsBetter = true) else null,
            Change("Days checked in", last.daysIn.toDouble(), now.daysIn.toDouble(), lowerIsBetter = false),
        )
        val gridLine = if (now.share.isNotEmpty() && last.share.isNotEmpty() && now.checks >= 3 && last.checks >= 3) {
            Quadrant.entries.map { it to (now.share.getValue(it) - last.share.getValue(it)) }
                .maxBy { abs(it.second) }
                .takeIf { abs(it.second) >= 0.2 }
                ?.let { (q, d) ->
                    val pct = (abs(d) * 100).toInt()
                    "${q.label} ${if (d > 0) "up" else "down"} $pct points on last week " +
                        "(${(last.share.getValue(q) * 100).toInt()}% to ${(now.share.getValue(q) * 100).toInt()}% of check-ins)."
                }
        } else null
        val thisWords = state.feelings.filter { it.day in now.start..today }.mapNotNull { it.word }
        val before = state.feelings.filter { it.day in (now.start - 28) until now.start }.mapNotNull { it.word }
        val newWords = thisWords.distinct().filter { it !in before }
        val quiet = before.groupingBy { it }.eachCount().filter { it.value >= 3 && it.key !in thisWords }
            .entries.sortedByDescending { it.value }.map { it.key }
        return WeekCompare(changes, now, last, gridLine, newWords, quiet.take(4))
    }

    // ---- Tags over time ----

    data class TagOverTime(
        /** Days the tag came up in each of the last six weeks, oldest first. */
        val perWeek: List<Int>,
        /** A line on whether it comes up more or less than before, or null if about the same. */
        val often: String?,
        /** How the days with it felt in the first three weeks and the last three, on the factor's measure. */
        val then: Double?,
        val now: Double?,
    ) {
        fun thenNow(f: FactorPatterns.Factor): String? {
            if (then == null || now == null) return null
            val what = f.measure.label.lowercase()
            if (abs(now - then) < MIN_SHIFT) return "Its days felt about the same lately ($what ${f1(now)})."
            val easier = if (f.measure == FactorPatterns.Measure.STRESS) now < then else now > then
            return "Its days have felt ${if (easier) "easier" else "harder"} lately: $what ${f1(then)} in the first three weeks, ${f1(now)} in the last three."
        }
    }

    fun tag(state: JournalState, f: FactorPatterns.Factor, today: Long): TagOverTime {
        val weeks = FactorPatterns.WINDOW_DAYS / 7
        val tagDays = state.feelings.filter { f.tag in it.tags && it.day > today - FactorPatterns.WINDOW_DAYS && it.day <= today }
            .map { it.day }.toSet()
        val perWeek = (weeks - 1 downTo 0).map { back ->
            val end = today - 7L * back
            tagDays.count { it in (end - 6)..end }
        }
        val half = weeks / 2
        val early = perWeek.take(half).sum()
        val late = perWeek.drop(half).sum()
        val often = when {
            late >= early + 2 && late >= early * 1.5 -> "Coming up more often: $late days in the last three weeks, $early in the three before."
            early >= late + 2 && early >= late * 1.5 -> "Coming up less often: $late days in the last three weeks, $early in the three before."
            else -> null
        }
        val split = today - 7L * half
        fun measure(d: Long): Double? = when (f.measure) {
            FactorPatterns.Measure.STRESS -> Feelings.dayStress(state, d)
            FactorPatterns.Measure.MOOD -> Feelings.dayMood(state, d)
            FactorPatterns.Measure.NEXT_DAY_MOOD -> Feelings.dayMood(state, d + 1)
        }
        val thenVals = tagDays.filter { it <= split }.mapNotNull(::measure)
        val nowVals = tagDays.filter { it > split }.mapNotNull(::measure)
        return TagOverTime(
            perWeek, often,
            thenVals.takeIf { it.size >= 2 }?.average(),
            nowVals.takeIf { it.size >= 2 }?.average(),
        )
    }

    // ---- Parts of the day, then and now ----

    /**
     * Parts of the day whose usual feeling has changed: the last two weeks against the four before.
     * Needs three check-ins in that part of the day on each side.
     */
    fun partShifts(state: JournalState, today: Long): List<String> {
        val split = today - 14
        val recent = state.feelings.filter { it.day in (split + 1)..today }
        val earlier = state.feelings.filter { it.day in (split - 27)..split }
        return DayPart.entries.mapNotNull { p ->
            val now = recent.filter { it.part == p }
            val then = earlier.filter { it.part == p }
            if (now.size < 3 || then.size < 3) return@mapNotNull null
            val qNow = now.groupingBy { it.quadrant }.eachCount().maxBy { it.value }.key
            val qThen = then.groupingBy { it.quadrant }.eachCount().maxBy { it.value }.key
            if (qNow == qThen) null
            else "${p.label}s were mostly ${qThen.lower} before, and mostly ${qNow.lower} the last two weeks."
        }
    }

    /** "16 Nov" for the first day of a week. */
    fun weekLabel(start: Long): String {
        val d = LocalDate.ofEpochDay(start)
        return "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"
    }

    private fun f1(v: Double) = "%.1f".format(v)
}
