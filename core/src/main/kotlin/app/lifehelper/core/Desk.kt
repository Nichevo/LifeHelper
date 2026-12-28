package app.lifehelper.core

import kotlin.math.abs

/**
 * What the PC's Today screen (the desk) shows beside the day's question: who has been on your
 * mind, one pattern in words, and the line of your mood over eight weeks. Computed fresh from
 * saved data; nothing here needs the model.
 */
object Desk {
    // ---- On your mind ----

    /** Someone who has come up lately, or who used to and hasn't. [tone] is null when there's no clear one. */
    data class Mind(val id: String, val label: String, val text: String, val tone: Tone?, val quiet: Boolean = false)

    /** Someone saved counts as gone quiet after this many days without a moment. */
    private const val QUIET_DAYS = 21
    private const val LOOK_BACK_DAYS = 180

    /**
     * Up to [max] people: whoever came up most in the last seven days, then one saved person who
     * has gone quiet, then whoever came up most recently before that. Links hidden on the
     * connection web stay hidden here.
     */
    fun onYourMind(state: JournalState, library: Map<String, LibraryItem>, today: Long, max: Int = 3): List<Mind> {
        val edits = state.profile.linkEdits.filter { it.from == ConnectionWeb.ME }.associateBy { it.to }
        val saved = state.profile.people.map { ConnectionWeb.personId(it.name) }.toSet()
        val byWho = ConnectionWeb.signals(state, library)
            .filter { it.who != null && it.source.moment && it.day <= today && it.day > today - LOOK_BACK_DAYS }
            .filter { edits[it.who!!.id]?.hidden != true }
            .groupBy { it.who!!.id }
            .mapValues { (_, ss) -> ss.distinctBy { it.id } }

        val week = byWho.mapNotNull { (id, ss) ->
            val now = ss.filter { it.day > today - 7 }
            if (now.isEmpty()) null else Triple(id, now, ss.first().who!!.label)
        }.sortedWith(compareByDescending<Triple<String, List<ConnectionWeb.Signal>, String>> { it.second.size }.thenByDescending { t -> t.second.maxOf { it.day } })
            .map { (id, now, label) ->
                // Where the person set the tone themselves, the app's own reading of it stays out.
                val own = edits[id]?.tone
                Mind(id, label, thisWeek(now.map { it.tone }, own != null), own ?: ConnectionWeb.toneOf(now.mapNotNull { it.tone }))
            }
        val earlier = byWho.filter { (_, ss) -> ss.none { it.day > today - 7 } }
            .map { (id, ss) -> Triple(id, ss, today - ss.maxOf { it.day }) }
        val quiet = earlier.filter { (id, _, ago) -> id in saved && ago >= QUIET_DAYS }
            .sortedByDescending { it.second.size }
            .map { (id, ss, ago) -> Mind(id, ss.first().who!!.label, "Hasn't come up for ${weeks(ago)}", null, quiet = true) }
        val before = earlier.filter { it.third < QUIET_DAYS }.sortedBy { it.third }
            .map { (id, ss, ago) -> Mind(id, ss.first().who!!.label, "Last came up $ago days ago", edits[id]?.tone ?: ConnectionWeb.toneOf(ss.mapNotNull { it.tone })) }
        val first = week.take(if (quiet.isEmpty()) max else max - 1)
        return (first + quiet.take(1) + week.drop(first.size) + before + quiet.drop(1)).distinctBy { it.id }.take(max)
    }

    private fun thisWeek(tones: List<Tone?>, toneSet: Boolean): String {
        val n = tones.size
        val often = when (n) {
            1 -> "Once this week"
            2 -> "Twice this week"
            else -> "$n times this week"
        }
        val known = tones.filterNotNull()
        if (toneSet || known.isEmpty()) return often
        val tone = ConnectionWeb.toneOf(known)!!
        val word = when (tone) { Tone.WARM -> "warm"; Tone.TENSE -> "tense"; Tone.MIXED -> "mixed" }
        return often + ", " + when {
            tone == Tone.MIXED -> if (n == 1) "a bit of both" else "warm and tense"
            n == 1 -> word
            known.size == n && known.all { it == tone } -> (if (n == 2) "both " else "all ") + word
            else -> "mostly $word"
        }
    }

    private val numbers = listOf("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")

    private fun weeks(days: Long): String {
        val w = (days / 7).toInt()
        return if (w <= 10) "${numbers[w]} weeks" else "${days / 30} months"
    }

    // ---- One pattern ----

    /** How the days with a tag read as the start of a sentence. A name or role that isn't here is a person. */
    private val dayPhrases = mapOf(
        "Slept badly" to "Days after a bad night",
        "Slept well" to "Days after a good night",
        "Work stress" to "Days with work stress",
        "Busy day" to "Busy days",
        "Outdoors" to "Days you get outside",
        "Exercise" to "Days you exercise",
        "Time alone" to "Days with time alone",
        "Social time" to "Social days",
        "Alcohol" to "Days with a drink",
        "Caffeine" to "Days with caffeine",
        "Screens late" to "Days with late screens",
        "Unwell or sore" to "Days you're unwell or sore",
        "Noise or crowds" to "Noisy or crowded days",
        "Partner" to "Days with your partner",
        "Family" to "Days with family",
        "Friend" to "Days with a friend",
        "Work" to "Days with people from work",
    )

    /** "Days you get outside are calmer". */
    fun patternTitle(f: FactorPatterns.Factor): String {
        val days = dayPhrases[f.tag] ?: "Days with ${f.tag}"
        val little = if (abs(f.with - f.without) < 0.6) "a little " else ""
        return when (f.measure) {
            FactorPatterns.Measure.STRESS -> "$days are $little${if (f.with < f.without) "calmer" else "more stressful"}"
            FactorPatterns.Measure.MOOD -> "$days feel $little${if (f.with > f.without) "better" else "harder"}"
            FactorPatterns.Measure.NEXT_DAY_MOOD -> "$days are followed by ${if (little.isEmpty()) "" else "slightly "}${if (f.with > f.without) "better" else "harder"} ones"
        }
    }

    /** "Average stress out of 5, last six weeks". */
    fun patternBasis(f: FactorPatterns.Factor): String = when (f.measure) {
        FactorPatterns.Measure.STRESS -> "Average stress"
        FactorPatterns.Measure.MOOD -> "Average mood"
        FactorPatterns.Measure.NEXT_DAY_MOOD -> "Average mood the next day"
    } + " out of 5, last six weeks"

    /**
     * One pattern with enough days behind it, a different one each day while there are several.
     * Ones that only say the obvious, such as work stress being stressful, are left out.
     */
    fun pattern(state: JournalState, today: Long): FactorPatterns.Factor? {
        val solid = FactorPatterns.find(state, today).filter { !it.early && !(it.tag == "Work stress" && it.measure == FactorPatterns.Measure.STRESS) }.take(5)
        return if (solid.isEmpty()) null else solid[Math.floorMod(today, solid.size.toLong()).toInt()]
    }

    // ---- The mood line ----

    const val LINE_DAYS = 56

    /** One day with a mood. [line] is the mood smoothed over the days around it, which is what's drawn. */
    data class MoodDay(val day: Long, val mood: Double, val line: Double, val area: Quadrant?, val words: List<String>, val tags: List<String>)

    /** Every day with a mood in the last [days] days, oldest first. */
    fun moodLine(state: JournalState, today: Long, days: Int = LINE_DAYS): List<MoodDay> {
        val moods = (today - days + 1..today).mapNotNull { d -> Feelings.dayMood(state, d)?.let { d to it } }
        val checks = state.feelings.groupBy { it.day }
        return moods.map { (d, m) ->
            // The days either side count too, less the further away they are.
            val around = moods.mapNotNull { (other, mood) -> (4 - abs(other - d)).takeIf { it > 0 }?.let { it to mood } }
            val mine = checks[d].orEmpty().sortedBy { it.createdAt }
            MoodDay(
                d, m, around.sumOf { it.first * it.second } / around.sumOf { it.first },
                Feelings.average(mine)?.let { Quadrant.of(it.energy, it.pleasant) },
                mine.mapNotNull { it.word }.distinct(), mine.flatMap { it.tags }.distinct(),
            )
        }
    }

    /** Runs of days close enough together to join with a line. A longer gap than [gap] days is left open. */
    fun runs(line: List<MoodDay>, gap: Int = 7): List<List<MoodDay>> {
        val out = mutableListOf<MutableList<MoodDay>>()
        line.forEach { p ->
            val last = out.lastOrNull()
            if (last == null || p.day - last.last().day > gap) out += mutableListOf(p) else last += p
        }
        return out
    }

    /** The day in each week that stood out most from the usual, to mark on the line. Quiet weeks have none. */
    fun standouts(line: List<MoodDay>, today: Long): List<MoodDay> {
        if (line.size < 3) return line
        val usual = line.map { it.mood }.average()
        return line.groupBy { (today - it.day) / 7 }.values
            .mapNotNull { week -> week.maxByOrNull { abs(it.mood - usual) }?.takeIf { abs(it.mood - usual) >= 0.75 } }
            .sortedBy { it.day }
    }
}
