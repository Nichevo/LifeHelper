package app.lifehelper.core

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

/**
 * "What affects you": compares days with a context tag (from feeling check-ins) against days without it.
 * Plain averages over the last six weeks. Patterns, not proof.
 */
object FactorPatterns {
    const val WINDOW_DAYS = 42
    internal const val MIN_DAYS = 3
    private const val SOLID_DAYS = 5
    private const val MIN_DIFF = 0.4

    enum class Measure(val label: String, val axis: String) {
        STRESS("Stress", "average stress, 1 to 5"),
        MOOD("Mood", "average mood, 1 to 5"),
        NEXT_DAY_MOOD("Next-day mood", "next-day mood, 1 to 5"),
    }

    data class Factor(
        val tag: String,
        val measure: Measure,
        val with: Double,
        val without: Double,
        val daysWith: Int,
        val daysWithout: Int,
        /** Days with the tag that were better than the average without it. */
        val betterDays: Int,
        /** Too few days to lean on yet. */
        val early: Boolean,
    ) {
        /** True if the tag goes with feeling better (lower stress or higher mood). */
        val helps: Boolean get() = if (measure == Measure.STRESS) with < without else with > without

        fun headline(): String {
            val direction = when (measure) {
                Measure.STRESS -> if (with < without) "lower" else "higher"
                else -> if (with > without) "higher" else "lower"
            }
            val what = when (measure) {
                Measure.STRESS -> "Stress"
                Measure.MOOD -> "Mood"
                Measure.NEXT_DAY_MOOD -> "Next-day mood"
            }
            val strength = if (abs(with - without) < 0.6) " a little" else ""
            return when {
                early -> "$what$strength $direction"
                helps && measure != Measure.NEXT_DAY_MOOD -> "$what $direction on $betterDays of $daysWith days"
                measure == Measure.NEXT_DAY_MOOD -> "$what$strength $direction"
                else -> "$what $direction the same day"
            }
        }

        fun detail(): String = "${measure.axis} · $daysWith days with" + if (early) "" else ", $daysWithout without"
    }

    private data class Day(val day: Long, val mood: Double?, val stress: Double?, val tags: Set<String>)

    private fun days(state: JournalState, today: Long): List<Day> {
        val from = today - WINDOW_DAYS
        val checkDays = state.feelings.filter { it.day > from }.groupBy { it.day }
        return checkDays.keys.sorted().map { d ->
            Day(d, Feelings.dayMood(state, d), Feelings.dayStress(state, d), checkDays[d].orEmpty().flatMap { it.tags }.toSet())
        }
    }

    fun find(state: JournalState, today: Long): List<Factor> {
        val all = days(state, today)
        val byDay = all.associateBy { it.day }
        val tags = all.flatMap { it.tags }.toSet()
        return tags.mapNotNull { tag ->
            val with = all.filter { tag in it.tags }
            val without = all.filter { tag !in it.tags }
            if (with.size < MIN_DAYS || without.size < MIN_DAYS) return@mapNotNull null
            val candidates = listOfNotNull(
                compare(tag, Measure.STRESS, with.mapNotNull { it.stress }, without.mapNotNull { it.stress }, lowerIsBetter = true),
                compare(tag, Measure.MOOD, with.mapNotNull { it.mood }, without.mapNotNull { it.mood }, lowerIsBetter = false),
                compare(
                    tag, Measure.NEXT_DAY_MOOD,
                    with.mapNotNull { byDay[it.day + 1]?.mood },
                    without.mapNotNull { byDay[it.day + 1]?.mood },
                    lowerIsBetter = false,
                ),
            )
            candidates.maxByOrNull { abs(it.with - it.without) }
        }.sortedWith(compareBy<Factor> { it.early }.thenByDescending { abs(it.with - it.without) })
    }

    internal fun compare(tag: String, m: Measure, with: List<Double>, without: List<Double>, lowerIsBetter: Boolean): Factor? {
        if (with.size < MIN_DAYS || without.size < MIN_DAYS) return null
        val w = with.average()
        val wo = without.average()
        if (abs(w - wo) < MIN_DIFF) return null
        val better = with.count { if (lowerIsBetter) it < wo else it > wo }
        return Factor(tag, m, w, wo, with.size, without.size, better, early = with.size < SOLID_DAYS)
    }
}

/**
 * The "Reading" on the Me tab: a few plain lines about the person, every one built from their own
 * check-ins and entries by simple rules. The on-device model is not needed.
 */
object Reading {
    const val WINDOW_DAYS = 42

    data class Line(
        val key: String,
        val title: String,
        val text: String,
        /** What it came from, as short lines the person can look through. */
        val sources: List<String>,
        /** What it was built from, in a few words. */
        val basis: String,
    )

    val titles = mapOf(
        "lately" to "Lately",
        "helps" to "What helps you",
        "stuck" to "Where you get stuck",
        "feelings" to "Your feelings",
    )

    fun build(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Line> {
        val edits = state.profile.readingEdits
        return listOfNotNull(lately(state, today), helps(state, library, today), stuck(state, today), feelings(state, today))
            .mapNotNull { line ->
                when (val e = edits[line.key]) {
                    null -> line
                    "" -> null
                    else -> line.copy(text = e)
                }
            }
    }

    private fun timeLabel(c: FeelingCheck): String {
        val h = c.minute / 60
        val m = c.minute % 60
        val ampm = if (h < 12) "am" else "pm"
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(h12, m, ampm)
    }

    private fun checkSource(c: FeelingCheck): String =
        "${LocalDate.ofEpochDay(c.day)} ${timeLabel(c)} · ${c.label()}" +
            (c.intensity?.let { " $it/10" } ?: "") +
            (if (c.tags.isNotEmpty()) " · " + c.tags.joinToString(", ") else "")

    private fun lately(state: JournalState, today: Long): Line? {
        val recent = state.feelings.filter { it.day > today - 28 }
        val hard = recent.filter { it.pleasant < 0 }
        if (hard.size < 3) return null
        val byWord = hard.filter { it.word != null }.groupBy { it.word!! }
        val (word, checks) = byWord.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 3 }?.toPair()
            ?: hard.groupBy { it.quadrant }.maxBy { it.value.size }.let { it.key.label to it.value }
        val (part, inPart) = checks.groupBy { it.part }.maxBy { it.value.size }
        val weekday = checks.count { LocalDate.ofEpochDay(it.day).dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }
        val whenText = when {
            inPart.size * 2 <= checks.size -> null
            weekday * 4 >= checks.size * 3 -> "weekday ${part.label.lowercase()}s"
            weekday * 4 <= checks.size -> "weekend ${part.label.lowercase()}s"
            else -> "${part.label.lowercase()}s"
        }
        val text = if (whenText != null) "$word moments cluster on $whenText." else "$word has come up most often lately (${checks.size} times)."
        return Line("lately", titles.getValue("lately"), text, checks.sortedByDescending { it.createdAt }.map(::checkSource), "From ${checks.size} check-ins")
    }

    private fun helps(state: JournalState, library: Map<String, LibraryItem>, today: Long): Line? {
        val things = mutableListOf<Pair<String, String>>()
        state.practiceLogs.filter { it.day > today - WINDOW_DAYS * 2 && it.helped != null }
            .groupBy { it.practiceId }
            .filter { (_, logs) -> logs.size >= 2 && logs.mapNotNull { it.helped }.average() >= 4.0 }
            .forEach { (id, logs) ->
                val title = library[id]?.title ?: return@forEach
                things += "\"$title\"" to "$title: helped ${"%.1f".format(logs.mapNotNull { it.helped }.average())}/5 over ${logs.size} times"
            }
        FactorPatterns.find(state, today).filter { it.helps && !it.early }.take(3).forEach {
            things += Feelings.tagText(it.tag) to "${it.tag}: ${it.headline().lowercase()}"
        }
        val eased = state.unpacks.filter { it.howItWent == "better" && it.opposite.isNotBlank() }
        if (eased.size >= 2) things += "doing the opposite of the urge" to "Opposite action went better ${eased.size} times"
        val calmer = state.thoughtRecords.filter { r -> r.before != null && r.after != null && r.after < r.before }
        if (calmer.size >= 2) things += "writing out a fairer thought" to "Thought records eased the feeling ${calmer.size} times"
        if (things.isEmpty()) return null
        val names = things.map { it.first }.distinct().take(3)
        return Line("helps", titles.getValue("helps"), Wording.join(names).replaceFirstChar { it.uppercase() } + ".", things.map { it.second }, "From your check-ins, practices and tools")
    }

    private fun stuck(state: JournalState, today: Long): Line? {
        val from = today - WINDOW_DAYS
        val traps = state.thoughtRecords.filter { it.day > from }.flatMap { it.traps } +
            state.entries.filter { it.day > from }.flatMap { it.tags?.traps.orEmpty() } +
            JournalNotes.readingsIn(state, (from + 1)..today).flatMap { it.tags.traps }
        val topTrap = traps.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 2 }
        val urges = state.feelings.filter { it.day > from }.mapNotNull { Feelings.find(it.word) }
            .filter { it.pleasant < 0 }
        val topUrge = urges.groupingBy { it.urge }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 3 }
        if (topTrap == null && topUrge == null) return null
        val parts = listOfNotNull(
            topTrap?.let { "A thinking habit that shows up: ${ThinkingTraps.label(it.key).lowercase()}." },
            topUrge?.let { "The urge that comes up most: ${it.key.replaceFirstChar { c -> c.lowercase() }}." },
        )
        val sources = listOfNotNull(
            topTrap?.let { "${ThinkingTraps.label(it.key)}: ${it.value} times in thought records, answers and journal notes" },
            topUrge?.let { u -> "Urge \"${u.key}\": from ${urges.filter { it.urge == u.key }.map { it.word }.distinct().joinToString(", ")}" },
        )
        return Line("stuck", titles.getValue("stuck"), parts.joinToString(" "), sources, "From your check-ins, answers, journal notes and thought records")
    }

    private fun feelings(state: JournalState, today: Long): Line? {
        val recent = state.feelings.filter { it.day > today - WINDOW_DAYS }
        if (recent.size < 3) return null
        val hardBody = recent.filter { it.pleasant < 0 }.flatMap { it.body }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.filter { it.value >= 2 }.take(2).map { Feelings.bodyPlace(it.key) }
        val words = state.feelings.mapNotNull { it.word }.toSet()
        val older = state.feelings.filter { it.day <= today - 28 }.mapNotNull { it.word }.toSet()
        val parts = mutableListOf<String>()
        if (hardBody.isNotEmpty()) parts += "Stress shows first in your ${hardBody.joinToString(" and ")}."
        if (words.size >= 3) {
            parts += if (older.isNotEmpty() && older.size < words.size) {
                "You now use ${words.size} feeling words, up from ${older.size}."
            } else {
                "You've used ${words.size} different feeling words."
            }
        }
        val panics = state.panics.count { it.day > today - WINDOW_DAYS }
        if (panics >= 2) parts += "Panic help used $panics times in six weeks."
        EatingUrges.pattern(state, today, WINDOW_DAYS)?.let(EatingUrges::describe)?.let { parts += it }
        if (parts.isEmpty()) return null
        val sources = listOf("Feeling words: " + words.sorted().joinToString(", ")) +
            recent.filter { it.body.isNotEmpty() }.sortedByDescending { it.createdAt }.take(12)
                .map { checkSource(it) + " · " + it.body.joinToString(", ") }
        return Line("feelings", titles.getValue("feelings"), parts.joinToString(" "), sources, "From your check-ins")
    }

    /** Replaces a line's text with the person's own words; an empty text hides the line. Null goes back to the rules. */
    fun edit(state: JournalState, key: String, text: String?): JournalState {
        val edits = state.profile.readingEdits.toMutableMap()
        if (text == null) edits.remove(key) else edits[key] = text.trim()
        return state.copy(profile = state.profile.copy(readingEdits = edits))
    }
}
