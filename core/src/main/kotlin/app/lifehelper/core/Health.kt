package app.lifehelper.core

import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * One day of the body's stress signs, as the person's health dashboard (HealthDashboard) has them
 * from their ring. Only these numbers are kept. Each one is null when that day doesn't have it.
 */
@Serializable
data class HealthDay(
    val day: Long,
    /** Daytime minutes the ring counted as high stress. */
    val stressMin: Int? = null,
    /** Daytime minutes the ring counted as restful recovery. */
    val recoveryMin: Int? = null,
    /** Average heart rate variability over the night ending this day, ms. */
    val hrv: Int? = null,
    /** Lowest heart rate over that night, bpm. */
    val restingHr: Int? = null,
    /** The ring's readiness score for the day, 0 to 100. */
    val readiness: Int? = null,
) {
    val empty: Boolean get() = stressMin == null && recoveryMin == null && hrv == null && restingHr == null && readiness == null
}

/**
 * The swap with HealthDashboard, through one shared folder:
 *
 * - LifeHelper writes [MOOD_FILE]: each day's average mood, 1 to 5, and how many check-ins it came
 *   from. Nothing else: no words, notes, people or times of day. Only when the person turns it on.
 * - HealthDashboard writes [STRESS_FILE]: the body's stress signs by day. LifeHelper keeps only the
 *   numbers in [HealthDay] and sets them beside how the person felt.
 *
 * Rules and plain averages only; the model is never needed.
 */
object Health {
    const val MOOD_FILE = "lifehelper-mood.json"
    const val STRESS_FILE = "healthdashboard-stress.json"
    const val VERSION = 1

    /** How far back the mood file goes. */
    const val MOOD_DAYS = 400
    private const val MAX_DAYS = 2_000

    private val json = Json { ignoreUnknownKeys = true }
    private val pretty = Json { prettyPrint = true }

    // --- Mood out ---

    data class MoodDay(val day: Long, val mood: Double, val checkins: Int)

    /** Every day up to [today] that has a mood, oldest first: check-ins, answered prompts and one-tap logs. */
    fun moodDays(state: JournalState, today: Long, days: Int = MOOD_DAYS): List<MoodDay> {
        val from = today - days + 1
        val counts = HashMap<Long, Int>()
        fun count(day: Long) { if (day in from..today) counts[day] = (counts[day] ?: 0) + 1 }
        state.feelings.forEach { count(it.day) }
        state.entries.filter { it.followUpOf == null && it.moodKnown }.forEach { count(it.day) }
        state.moodLogs.forEach { count(it.day) }
        return counts.keys.sorted().mapNotNull { d ->
            Feelings.dayMood(state, d)?.let { MoodDay(d, (it * 10).roundToInt() / 10.0, counts.getValue(d)) }
        }
    }

    /**
     * The mood file's text. [days] alone decides whether it needs writing again; [written] is only
     * a stamp for the reader.
     */
    fun moodFile(days: List<MoodDay>, written: Instant): String = pretty.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("from", "LifeHelper")
            put("version", VERSION)
            put("written", written.toString())
            put("scale", "mood 1 to 5, higher is better; the day's average")
            put(
                "days",
                buildJsonArray {
                    days.forEach { d ->
                        add(
                            buildJsonObject {
                                put("date", LocalDate.ofEpochDay(d.day).toString())
                                put("mood", d.mood)
                                put("checkins", d.checkins)
                            },
                        )
                    }
                },
            )
        },
    )

    // --- Stress in ---

    /**
     * Reads HealthDashboard's file. Days with none of the numbers, unreadable dates and numbers
     * out of any likely range are left out. Null when it isn't that file at all.
     */
    fun parseStress(text: String): List<HealthDay>? {
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val days = o["days"] as? JsonArray ?: return null
        return days.asSequence().mapNotNull { it as? JsonObject }.mapNotNull { d ->
            val day = (d["date"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() } ?: return@mapNotNull null
            fun num(key: String, range: IntRange): Int? =
                (d[key] as? JsonPrimitive)?.let { runCatching { it.doubleOrNull }.getOrNull() }?.roundToInt()?.takeIf { it in range }
            HealthDay(
                day = day,
                stressMin = num("stressHighMin", 0..1_440),
                recoveryMin = num("recoveryHighMin", 0..1_440),
                hrv = num("hrv", 1..300),
                restingHr = num("restingHr", 20..200),
                readiness = num("readiness", 0..100),
            ).takeUnless { it.empty }
        }.groupBy { it.day }.map { it.value.last() }.sortedBy { it.day }.takeLast(MAX_DAYS).toList()
    }

    /** Adds or replaces days; a day that is already the same is left alone, so nothing needs syncing. */
    fun merge(state: JournalState, days: List<HealthDay>): JournalState {
        val have = state.healthDays.associateBy { it.day }
        val changed = days.filter { have[it.day] != it }.associateBy { it.day }
        if (changed.isEmpty()) return state
        return state.copy(healthDays = (have + changed).values.sortedBy { it.day }.takeLast(MAX_DAYS))
    }

    fun forget(state: JournalState) = state.copy(healthDays = emptyList())

    fun on(state: JournalState, day: Long): HealthDay? = state.healthDays.firstOrNull { it.day == day }

    /** Fewest minutes of high stress that count as a high day, whatever the person's usual. */
    const val HIGH_FLOOR = 60

    /**
     * Minutes of high stress over which a day is high for this person: the top quarter of their
     * last eight weeks, and never under [HIGH_FLOOR].
     */
    fun highStress(state: JournalState, today: Long): Int {
        val xs = state.healthDays.filter { it.day in (today - 56)..today }.mapNotNull { it.stressMin }.sorted()
        if (xs.size < 7) return maxOf(HIGH_FLOOR, 120)
        return maxOf(HIGH_FLOOR, xs[(xs.size * 3) / 4])
    }

    /** The day in words: "High stress 1 h 35, recovery 40 min, HRV 38 ms, resting heart rate 54, readiness 71." */
    fun words(d: HealthDay): String? {
        val parts = listOfNotNull(
            d.stressMin?.let { "high stress ${TimeSpent.hours(it)}" },
            d.recoveryMin?.let { "recovery ${TimeSpent.hours(it)}" },
            d.hrv?.let { "HRV $it ms" },
            d.restingHr?.let { "resting heart rate $it" },
            d.readiness?.let { "readiness $it" },
        )
        if (parts.isEmpty()) return null
        return parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
    }

    /**
     * What the ring said about yesterday and last night, against the person's own last eight weeks,
     * each with the reason shown beside a prompt. Empty when the readings haven't come in.
     */
    fun shapes(state: JournalState, today: Long): Map<DayShape, String> {
        val out = linkedMapOf<DayShape, String>()
        val byDay = state.healthDays.associateBy { it.day }
        val before = state.healthDays.filter { it.day in (today - 56)..(today - 2) }
        byDay[today - 1]?.stressMin?.let { m ->
            if (m >= highStress(state, today)) out[DayShape.BODY_STRESS] = "your ring counted ${TimeSpent.hours(m)} of high stress yesterday"
        }
        gap(state, today - 1, highStress(state, today), quietStress(state, today))?.let { g ->
            out[if (g.bodyMore) DayShape.BODY_UNNOTICED else DayShape.FELT_NOT_BODY] =
                if (g.bodyMore) "your ring saw ${TimeSpent.hours(g.stressMin)} of high stress yesterday, but you said it felt calm"
                else "yesterday felt stressful, but your ring stayed quiet"
        }
        // Last night is today's reading once it has come in, else yesterday's.
        val night = byDay[today] ?: byDay[today - 1]
        if (night != null && before.size >= 14) {
            fun lowQuarter(xs: List<Int>) = xs.sorted().takeIf { it.size >= 14 }?.let { it[it.size / 4] }
            val readiness = night.readiness?.takeIf { r -> lowQuarter(before.mapNotNull { it.readiness })?.let { r <= it } == true }
            val hrv = night.hrv?.takeIf { h -> lowQuarter(before.mapNotNull { it.hrv })?.let { h <= it } == true }
            when {
                readiness != null -> out[DayShape.RUN_DOWN] = "your ring's readiness is $readiness, low for you"
                hrv != null -> out[DayShape.RUN_DOWN] = "your HRV was $hrv ms last night, low for you"
            }
        }
        return out
    }

    /** A day's readings for the timeline, with a word when its high stress was more than usual for the person. */
    fun dayLine(state: JournalState, day: Long, high: Int): String? {
        val d = on(state, day) ?: return null
        val words = words(d) ?: return null
        val more = d.stressMin?.let { it >= high } == true
        return if (more) "$words More high stress than most of your days." else words
    }

    // --- The ring's week ---

    /**
     * One line for the weekly review, such as "Your body this week: 3 high-stress days, HRV 38 ms
     * (down 4 on last week), readiness 72, and 1 day it felt calmer than your ring saw." Null when no
     * readings came in for the seven days ending [end]. Readings can lag a day, so while [end] has
     * none the week ends the day before.
     */
    fun week(state: JournalState, end: Long): String? {
        val weekEnd = if (state.healthDays.none { it.day == end }) end - 1 else end
        val now = state.healthDays.filter { it.day in (weekEnd - 6)..weekEnd }
        if (now.isEmpty()) return null
        val before = state.healthDays.filter { it.day in (weekEnd - 13)..(weekEnd - 7) }
        val high = highStress(state, weekEnd)
        val parts = mutableListOf<String>()
        now.mapNotNull { it.stressMin }.takeIf { it.isNotEmpty() }?.let { xs ->
            val n = xs.count { it >= high }
            parts += when (n) { 0 -> "no high-stress days"; 1 -> "1 high-stress day"; else -> "$n high-stress days" }
        }
        fun avg(ds: List<HealthDay>, get: (HealthDay) -> Int?) = ds.mapNotNull(get).takeIf { it.size >= 4 }?.average()?.roundToInt()
        avg(now, { it.hrv })?.let { h ->
            val was = avg(before, { it.hrv })
            val moved = was?.let { h - it }?.takeIf { abs(it) >= 3 }?.let { d -> " (${if (d > 0) "up" else "down"} ${abs(d)} on last week)" } ?: ""
            parts += "HRV $h ms$moved"
        }
        avg(now, { it.readiness })?.let { parts += "readiness $it" }
        val quiet = quietStress(state, weekEnd)
        val gaps = (weekEnd - 6..weekEnd).mapNotNull { gap(state, it, high, quiet) }
        gaps.count { it.bodyMore }.takeIf { it > 0 }?.let { parts += "${if (it == 1) "1 day" else "$it days"} it felt calmer than your ring saw" }
        if (parts.isEmpty()) return null
        val covered = if (now.size >= 7) "" else " (${now.size} day${if (now.size == 1) "" else "s"})"
        val joined = if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        return "Your body this week$covered: $joined."
    }

    // --- When the body and the feelings disagree ---

    /** Minutes of high stress at or under which a day was quiet for this person: the middle of their last eight weeks. */
    fun quietStress(state: JournalState, today: Long): Int {
        val xs = state.healthDays.filter { it.day in (today - 56)..today }.mapNotNull { it.stressMin }.sorted()
        return if (xs.size < 7) 30 else xs[(xs.size - 1) / 2]
    }

    /** A day when the ring and the person's own check-ins told different stories. */
    data class Gap(
        val day: Long,
        /** True when the ring saw more stress than was felt; false when more was felt than the ring saw. */
        val bodyMore: Boolean,
        val stressMin: Int,
        /** The day's felt stress, 1 to 5. */
        val felt: Double,
    )

    private const val CALM = 2.0
    private const val TENSE = 4.0

    fun gap(state: JournalState, day: Long, high: Int, quiet: Int): Gap? {
        val m = on(state, day)?.stressMin ?: return null
        val felt = Feelings.dayStress(state, day) ?: return null
        return when {
            m >= high && felt <= CALM -> Gap(day, true, m, felt)
            m <= quiet && felt >= TENSE -> Gap(day, false, m, felt)
            else -> null
        }
    }

    /** Gaps over the last [days] days, newest first. */
    fun gaps(state: JournalState, today: Long, days: Int = 28): List<Gap> {
        val high = highStress(state, today)
        val quiet = quietStress(state, today)
        return (today downTo today - days + 1).mapNotNull { gap(state, it, high, quiet) }
    }

    /** What the gaps add up to, gently, one line for each way they went. */
    fun gapLines(gaps: List<Gap>, days: Int = 28): List<String> = listOfNotNull(
        gaps.count { it.bodyMore }.takeIf { it > 0 }?.let { n ->
            "On ${times(n)} in the last $days days your ring saw a lot of stress on a day you said felt calm. " +
                "Sometimes that's a body pushing through something the mind has filed as fine."
        },
        gaps.count { !it.bodyMore }.takeIf { it > 0 }?.let { n ->
            "On ${times(n)} you felt very stressed while your ring stayed quiet. " +
                "That kind of stress often lives in thoughts or between people rather than in a busy body."
        },
    )

    private fun times(n: Int) = if (n == 1) "one day" else "$n days"

    // --- Body stress and how you felt ---

    /** One of the body's signs, and which way is the harder day. */
    enum class Sign(val title: String, val unit: String, val hardIsHigh: Boolean, val get: (HealthDay) -> Int?) {
        STRESS("Days with more high stress", "min", true, { it.stressMin }),
        RECOVERY("Days with less recovery", "min", false, { it.recoveryMin }),
        HRV("After nights with lower HRV", "ms", false, { it.hrv }),
        RESTING_HR("After nights with a higher resting heart rate", "bpm", true, { it.restingHr }),
        READINESS("Days with lower readiness", "", false, { it.readiness }),
    }

    data class Factor(
        val sign: Sign,
        /** The person's own middle value: harder days are past it, or at it when [orAt]. */
        val middle: Int,
        val orAt: Boolean,
        val hardAverage: Double,
        val easyAverage: Double,
        val compare: FactorPatterns.Factor,
    ) {
        val helps get() = compare.helps
        val early get() = compare.early

        fun headline(): String = compare.headline()

        fun detail(): String {
            val side = when {
                orAt -> if (sign.hardIsHigh) "of ${value(middle)} or more" else "of ${value(middle)} or less"
                else -> if (sign.hardIsHigh) "over ${value(middle)}" else "under ${value(middle)}"
            }
            return "${compare.measure.axis} · days $side against the rest · ${compare.daysWith} days with, ${compare.daysWithout} without"
        }

        fun amounts(): String = "On average ${value(hardAverage.roundToInt())} against ${value(easyAverage.roundToInt())}"

        private fun value(v: Int) = when (sign) {
            Sign.STRESS, Sign.RECOVERY -> TimeSpent.hours(v)
            Sign.READINESS -> "$v"
            else -> "$v ${sign.unit}"
        }
    }

    private data class Day(val h: HealthDay, val mood: Double?, val stress: Double?)

    /** Harder body days against the rest, for felt stress, mood and next-day mood, over the last six weeks. */
    fun find(state: JournalState, today: Long): List<Factor> {
        val from = today - FactorPatterns.WINDOW_DAYS
        val days = state.healthDays.filter { it.day > from && it.day <= today }.mapNotNull { h ->
            val mood = Feelings.dayMood(state, h.day)
            val stress = Feelings.dayStress(state, h.day)
            if (mood == null && stress == null) null else Day(h, mood, stress)
        }
        if (days.size < 2 * FactorPatterns.MIN_DAYS) return emptyList()
        return Sign.entries.mapNotNull { sign ->
            val withSign = days.filter { sign.get(it.h) != null }
            if (withSign.size < 2 * FactorPatterns.MIN_DAYS) return@mapNotNull null
            val values = withSign.map { sign.get(it.h)!! }.sorted()
            val middle = values[(values.size - 1) / 2]
            // Harder is past the middle; when most days sit on the harder end, the middle counts as harder too.
            fun past(d: Day, orAt: Boolean) = sign.get(d.h)!!.let { v -> (if (sign.hardIsHigh) v > middle else v < middle) || (orAt && v == middle) }
            val orAt = withSign.count { past(it, false) } < FactorPatterns.MIN_DAYS
            val hard = withSign.filter { past(it, orAt) }
            val easy = withSign.filterNot { past(it, orAt) }
            if (hard.size < FactorPatterns.MIN_DAYS || easy.size < FactorPatterns.MIN_DAYS) return@mapNotNull null
            val best = listOfNotNull(
                FactorPatterns.compare(sign.title, FactorPatterns.Measure.STRESS, hard.mapNotNull { it.stress }, easy.mapNotNull { it.stress }, lowerIsBetter = true),
                FactorPatterns.compare(sign.title, FactorPatterns.Measure.MOOD, hard.mapNotNull { it.mood }, easy.mapNotNull { it.mood }, lowerIsBetter = false),
                FactorPatterns.compare(
                    sign.title, FactorPatterns.Measure.NEXT_DAY_MOOD,
                    hard.mapNotNull { Feelings.dayMood(state, it.h.day + 1) },
                    easy.mapNotNull { Feelings.dayMood(state, it.h.day + 1) },
                    lowerIsBetter = false,
                ),
            ).maxByOrNull { abs(it.with - it.without) } ?: return@mapNotNull null
            Factor(sign, middle, orAt, hard.map { sign.get(it.h)!! }.average(), easy.map { sign.get(it.h)!! }.average(), best)
        }.sortedWith(compareBy<Factor> { it.early }.thenByDescending { abs(it.compare.with - it.compare.without) })
    }
}
