package app.lifehelper.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * How one finished day was spent, in minutes by top-level group (such as Home, Work or Social),
 * as the person's location app summed it up. Only these totals are kept: no places, visits or
 * times of day.
 */
@Serializable
data class TimeDay(val day: Long, val minutes: Map<String, Int>)

/**
 * Time spent, from the daily files of the person's location app (LifeData), and how it lines up
 * with how they felt. Rules and plain averages only; the model is never needed.
 */
object TimeSpent {
    /** What the location app counts time at private places under. Too mixed to compare. */
    const val PRIVATE = "Private"
    private const val MAX_GROUPS = 12
    private const val MAX_MINUTES = 24 * 60 + 60 // a day that gains an hour when the clocks go back

    private val json = Json { ignoreUnknownKeys = true }

    /** The file's name says its day: 2026-12-22.json. */
    fun dayOfFile(name: String): Long? =
        Regex("""(\d{4}-\d{2}-\d{2})\.json""").matchEntire(name)?.let { runCatching { LocalDate.parse(it.groupValues[1]).toEpochDay() }.getOrNull() }

    /**
     * Reads one daily file, keeping only its day and minutes. Null if it isn't one, or if it has
     * no minutes (the person may have turned minutes off and only sent visits).
     */
    fun parse(text: String): TimeDay? {
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val day = o["date"]?.jsonPrimitive?.contentOrNull?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() } ?: return null
        val m = o["minutes"] as? JsonObject ?: return null
        val minutes = m.entries.mapNotNull { (k, v) ->
            val n = runCatching { v.jsonPrimitive.intOrNull }.getOrNull() ?: return@mapNotNull null
            val name = k.trim().take(40)
            if (name.isEmpty() || n <= 0) null else name to n.coerceAtMost(MAX_MINUTES)
        }.sortedByDescending { it.second }.take(MAX_GROUPS).toMap()
        return TimeDay(day, minutes)
    }

    /** Adds or replaces days; a day that is already the same is left alone, so nothing needs syncing. */
    fun merge(state: JournalState, days: List<TimeDay>): JournalState {
        val have = state.timeDays.associateBy { it.day }
        val changed = days.filter { have[it.day] != it }.associateBy { it.day }
        if (changed.isEmpty()) return state
        return state.copy(timeDays = (have + changed).values.sortedBy { it.day })
    }

    fun forget(state: JournalState) = state.copy(timeDays = emptyList())

    fun on(state: JournalState, day: Long): TimeDay? = state.timeDays.firstOrNull { it.day == day }

    /** "3 h 20", "45 min", "12 h". */
    fun hours(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 || minutes >= 600 -> "${(minutes / 60.0).roundToInt()} h"
        else -> "${minutes / 60} h ${"%02d".format(minutes % 60)}"
    }

    // --- What yesterday looked like ---

    private val SOCIAL = setOf("social", "friends", "people")
    private val WORK = setOf("work", "study", "school", "uni")
    private val HOME = setOf("home")
    private val EXERCISE = setOf("exercise", "sport", "gym", "fitness", "outdoors")

    private fun TimeDay.sum(names: Set<String>) = minutes.entries.filter { it.key.lowercase() in names }.sumOf { it.value }

    private fun median(xs: List<Int>): Int? = xs.sorted().takeIf { it.isNotEmpty() }?.let { it[(it.size - 1) / 2] }

    /**
     * What yesterday looked like, from its file, against the person's own usual over the four
     * weeks before it. Each shape comes with the reason shown beside a prompt. Empty when
     * yesterday hasn't come in.
     */
    fun shapes(state: JournalState, today: Long): Map<DayShape, String> {
        val byDay = state.timeDays.associateBy { it.day }
        val y = byDay[today - 1] ?: return emptyMap()
        val before = state.timeDays.filter { it.day in (today - 29)..(today - 2) }
        val usual = before.size >= 5
        val out = linkedMapOf<DayShape, String>()

        val social = y.sum(SOCIAL)
        val usualSocial = median(before.map { it.sum(SOCIAL) }) ?: 0
        if (social >= 180 && (!usual || social >= usualSocial * 3 / 2)) out[DayShape.LONG_SOCIAL] = "yesterday had ${hours(social)} with people"

        val work = y.sum(WORK)
        val usualWork = median(before.map { it.sum(WORK) }.filter { it > 0 })
        if (work >= 570 || (usualWork != null && work >= 480 && work >= usualWork + 120)) out[DayShape.LONG_WORK] = "yesterday had ${hours(work)} at work"

        val total = y.minutes.values.sum()
        val home = y.sum(HOME)
        if (total >= 1200 && home >= total * 23 / 25) out[DayShape.STAYED_HOME] = "you were home all of yesterday"
        else if (total >= 1200 && home < total / 2) out[DayShape.OUT_ALL_DAY] = "you were away from home ${hours(total - home)} yesterday"

        val last3 = (today - 3..today - 1).map { byDay[it] }
        if (usual && usualSocial >= 60 && last3.all { it != null && it.sum(SOCIAL) < 30 }) {
            out[DayShape.QUIET_DAYS] = "the last three days had little time with people"
        }

        val moved = y.sum(EXERCISE)
        if (moved >= 30) out[DayShape.MOVED] = "yesterday had ${hours(moved)} of exercise"
        return out
    }

    // --- Time and how you felt ---

    /**
     * Days with more time in [group] against days with less, for mood or stress. "More" is above
     * the person's own middle amount for that group; when most days have none, it is any at all.
     */
    data class Factor(
        val group: String,
        /** Days with more than this many minutes count as "more". */
        val over: Int,
        val moreHours: Double,
        val lessHours: Double,
        val compare: FactorPatterns.Factor,
    ) {
        val helps get() = compare.helps
        val early get() = compare.early
        val title get() = if (over == 0) "Days with $group time" else "More $group time"

        fun headline(): String = compare.headline()

        fun detail(): String {
            val split = if (over == 0) "days with any against days with none" else "days over ${hours(over)} against the rest"
            return "${compare.measure.axis} · $split · ${compare.daysWith} days with, ${compare.daysWithout} without"
        }

        fun amounts(): String = "On average %.1f h against %.1f h".format(moreHours, lessHours)
    }

    private data class Day(val day: Long, val minutes: Map<String, Int>, val mood: Double?, val stress: Double?)

    fun find(state: JournalState, today: Long): List<Factor> {
        val from = today - FactorPatterns.WINDOW_DAYS
        val days = state.timeDays.filter { it.day > from && it.day <= today }.mapNotNull { t ->
            val mood = Feelings.dayMood(state, t.day)
            val stress = Feelings.dayStress(state, t.day)
            if (mood == null && stress == null) null else Day(t.day, t.minutes, mood, stress)
        }
        if (days.size < 2 * FactorPatterns.MIN_DAYS) return emptyList()
        val groups = days.flatMap { it.minutes.keys }.toSet() - PRIVATE
        return groups.mapNotNull { g ->
            val amounts = days.map { it.minutes[g] ?: 0 }.sorted()
            val over = amounts[(amounts.size - 1) / 2]
            val more = days.filter { (it.minutes[g] ?: 0) > over }
            val less = days.filter { (it.minutes[g] ?: 0) <= over }
            if (more.size < FactorPatterns.MIN_DAYS || less.size < FactorPatterns.MIN_DAYS) return@mapNotNull null
            val label = if (over == 0) "Days with $g time" else "More $g time"
            val best = listOfNotNull(
                FactorPatterns.compare(label, FactorPatterns.Measure.STRESS, more.mapNotNull { it.stress }, less.mapNotNull { it.stress }, lowerIsBetter = true),
                FactorPatterns.compare(label, FactorPatterns.Measure.MOOD, more.mapNotNull { it.mood }, less.mapNotNull { it.mood }, lowerIsBetter = false),
                FactorPatterns.compare(
                    label, FactorPatterns.Measure.NEXT_DAY_MOOD,
                    more.mapNotNull { Feelings.dayMood(state, it.day + 1) },
                    less.mapNotNull { Feelings.dayMood(state, it.day + 1) },
                    lowerIsBetter = false,
                ),
            ).maxByOrNull { abs(it.with - it.without) } ?: return@mapNotNull null
            Factor(
                group = g,
                over = over,
                moreHours = more.map { (it.minutes[g] ?: 0) / 60.0 }.average(),
                lessHours = less.map { (it.minutes[g] ?: 0) / 60.0 }.average(),
                compare = best,
            )
        }.sortedWith(compareBy<Factor> { it.early }.thenByDescending { abs(it.compare.with - it.compare.without) })
    }

    // --- Day by day, for the PC's timeline ---

    /** What everything outside the biggest groups is drawn as. */
    const val OTHER = "Other"

    /** One day's minutes in the named groups, biggest first, then Other. */
    data class Split(val day: Long, val parts: List<Pair<String, Int>>) {
        val total: Int get() = parts.sumOf { it.second }
    }

    /** The [n] groups with the most time over [days], biggest first. Private time is never one of them. */
    fun biggest(state: JournalState, days: LongRange, n: Int = 4): List<String> {
        val sum = mutableMapOf<String, Int>()
        state.timeDays.filter { it.day in days }.forEach { d -> d.minutes.forEach { (g, m) -> if (g != PRIVATE) sum[g] = (sum[g] ?: 0) + m } }
        return sum.entries.sortedByDescending { it.value }.take(n).map { it.key }
    }

    fun splits(state: JournalState, days: LongRange, groups: List<String>): List<Split> =
        state.timeDays.filter { it.day in days }.sortedBy { it.day }.map { d ->
            val named = groups.mapNotNull { g -> d.minutes[g]?.let { g to it } }
            val rest = d.minutes.filterKeys { it !in groups }.values.sum()
            Split(d.day, named + listOfNotNull(if (rest > 0) OTHER to rest else null))
        }

    /** The day in words: "Home 11 h, Work 8 h and Social 3 h 20." Null when that day hasn't come in. */
    fun words(state: JournalState, day: Long): String? {
        val parts = on(state, day)?.minutes?.entries?.sortedByDescending { it.value }?.map { (g, m) -> "$g ${hours(m)}" } ?: return null
        if (parts.isEmpty()) return null
        return (if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()) + "."
    }

    // --- Where the week went ---

    data class Week(
        /** Days this week the location app sent. */
        val days: Int,
        /** Hours by group, most first. */
        val groups: List<Pair<String, Int>>,
        /** Minutes more (or fewer) than the week before, by group, when that week is covered too. */
        val change: Map<String, Int>,
    ) {
        /** One line, such as "Where your week went (6 days): Home 61 h, Work 38 h, Social 7 h. Social up 3 h on last week." */
        fun line(): String {
            val top = groups.take(4).joinToString(", ") { (g, m) -> "$g ${hours(m)}" }
            val moved = change.entries.filter { abs(it.value) >= 120 && it.key != PRIVATE }.maxByOrNull { abs(it.value) }
            val then = moved?.let { (g, m) -> " $g ${if (m > 0) "up" else "down"} ${hours(abs(m))} on last week." } ?: ""
            val covered = if (days >= 7) "" else " ($days day${if (days == 1) "" else "s"})"
            return "Where your week went$covered: $top.$then"
        }
    }

    /**
     * The seven days ending [end]. Null when the location app sent none of them. Its files are for
     * finished days, so while today has none the week ends yesterday instead.
     */
    fun week(state: JournalState, end: Long): Week? {
        val weekEnd = if (state.timeDays.none { it.day == end }) end - 1 else end
        fun totals(range: LongRange): Pair<Int, Map<String, Int>> {
            val ds = state.timeDays.filter { it.day in range }
            val sum = mutableMapOf<String, Int>()
            ds.forEach { d -> d.minutes.forEach { (g, m) -> sum[g] = (sum[g] ?: 0) + m } }
            return ds.size to sum
        }
        val (n, now) = totals((weekEnd - 6)..weekEnd)
        if (n == 0 || now.isEmpty()) return null
        val (nBefore, before) = totals((weekEnd - 13)..(weekEnd - 7))
        // Only compare whole weeks against whole weeks, or a missing day looks like a change.
        val change = if (n >= 6 && nBefore >= 6) (now.keys + before.keys).associateWith { (now[it] ?: 0) - (before[it] ?: 0) } else emptyMap()
        return Week(n, now.entries.sortedByDescending { it.value }.map { it.key to it.value }, change)
    }
}
