package app.lifehelper.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scene questions and the app's quiet guesses.
 *
 * For every two-way question (this or that, or a spectrum) the app works out what it expected you
 * to pick, using only what it knew the day before you answered. The guess is never shown in the
 * choices; it is revealed once you've answered. Wrong guesses steer the next questions towards the
 * same thing, and the same kind of choice asked in different settings shows where your answer
 * depends on the moment.
 */
object Scenes {
    /** On a spectrum, a guess this close to the answer counts as right, and up to [CLOSE_WITHIN] as half right. */
    const val RIGHT_WITHIN = 20
    const val CLOSE_WITHIN = 40
    /** A wrong guess steers the next questions for this long, or until a question on the same thing is answered. */
    const val MISS_DAYS = 21L
    /** A lens reading needs this many clues before the app guesses from it. */
    private const val MIN_CLUES = 2
    /** A setting needs this many answers on an axis before it can be compared with another. */
    const val SPLIT_MIN_EACH = 2
    /** How far apart two settings must sit, out of 100, to say the answer depends on the setting. */
    const val SPLIT_GAP = 40

    /** Imagined scenes rest while one was among this many recent casual answers. */
    const val IMAGINED_EVERY = 4

    /** Answers to a this-or-that that sit between the two choices. */
    private val between = setOf("Depends", "Both", ProfileLogic.IN_BETWEEN)

    enum class Outcome { RIGHT, CLOSE, WRONG }

    data class Guess(
        val questionId: String,
        val day: Long,
        /** Where the app expected the answer, 0 (first choice) to 100 (second). */
        val guessed: Int,
        val answered: Int,
        val outcome: Outcome,
    )

    /** Where an answer sits, from 0 (first choice) to 100 (second). Null for questions with more than two ways to go. */
    fun position(item: LibraryItem, a: ProfileAnswer): Int? = when {
        item.format == Format.SPECTRUM -> a.usual
        item.format == Format.THIS_OR_THAT && item.choices.size == 2 -> when (val c = a.choices.firstOrNull()) {
            item.choices[0] -> 0
            item.choices[1] -> 100
            in between -> 50
            else -> null
        }
        else -> null
    }

    /** What a question tells the app about: its axis, and the overall lens spectrums it gives clues for. */
    fun targets(item: LibraryItem): Set<String> =
        (listOfNotNull(item.axis?.let { "axis:" + it.name }) + item.lenses.map { Lenses.byId[it.dim]?.base ?: it.dim }).toSet()

    /** Every answer the app could have guessed, oldest first. */
    fun guesses(state: JournalState, library: Map<String, LibraryItem>): List<Guess> {
        val answers = (state.profile.answerHistory + state.profile.answers).sortedBy { it.day }
        val clues by lazy { Lenses.clues(state, library) }
        return answers.mapNotNull { a ->
            val item = library[a.questionId] ?: return@mapNotNull null
            val answered = position(item, a) ?: return@mapNotNull null
            val guessed = expect(item, answers, library, { clues }, state.profile.lensEdits, a.day) ?: return@mapNotNull null
            Guess(item.id, a.day, guessed, answered, judge(item, guessed, answered))
        }
    }

    /**
     * What the app would have expected for [item] on [day], from answers and clues before that day.
     * Null when it doesn't know enough to guess.
     */
    fun expect(
        item: LibraryItem,
        answers: List<ProfileAnswer>,
        library: Map<String, LibraryItem>,
        clues: () -> List<Clue>,
        edits: List<LensEdit>,
        day: Long,
    ): Int? {
        val raw = item.axis?.let { axisGuess(item, it, answers, library, day) } ?: lensGuess(item, clues, edits, day) ?: return null
        if (item.format != Format.THIS_OR_THAT) return raw
        // A this-or-that guess is one choice or the other; dead centre is no guess at all.
        return when {
            raw < 50 -> 0
            raw > 50 -> 100
            else -> null
        }
    }

    private fun axisGuess(item: LibraryItem, axis: Axis, answers: List<ProfileAnswer>, library: Map<String, LibraryItem>, day: Long): Int? {
        // Answers in the same kind of moment count double: that is the point of asking in different settings.
        val earlier = answers.filter { it.day < day }.mapNotNull { a ->
            val other = library[a.questionId]?.takeIf { it.axis == axis } ?: return@mapNotNull null
            val p = position(other, a) ?: return@mapNotNull null
            p to if (item.setting != null && other.setting == item.setting) 2.0 else 1.0
        }
        if (earlier.isEmpty()) return null
        return (earlier.sumOf { (p, w) -> p * w } / earlier.sumOf { it.second }).roundToInt()
    }

    private fun lensGuess(item: LibraryItem, clues: () -> List<Clue>, edits: List<LensEdit>, day: Long): Int? {
        if (item.lenses.isEmpty()) return null
        val all = clues()
        for (link in item.lenses) {
            // The group reading if there is one, otherwise the overall spectrum it belongs to.
            val est = Lenses.targets(link.dim).firstNotNullOfOrNull { id ->
                val dim = Lenses.byId[id] ?: return@firstNotNullOfOrNull null
                Lenses.estimate(dim, all, edits, day - 1)?.takeIf { it.clues >= MIN_CLUES }
            } ?: continue
            when (item.format) {
                Format.SPECTRUM -> return if (link.reverse) 100 - est.usual else est.usual
                Format.THIS_OR_THAT -> {
                    if (item.choices.size != 2) return null
                    val a = link.values[item.choices[0]]
                    val b = link.values[item.choices[1]]
                    if (a == null || b == null || a == b) continue
                    val closerToFirst = abs(est.usual - a) < abs(est.usual - b)
                    return if (abs(abs(est.usual - a) - abs(est.usual - b)) < 4) 50 else if (closerToFirst) 0 else 100
                }
                else -> return null
            }
        }
        return null
    }

    private fun judge(item: LibraryItem, guessed: Int, answered: Int): Outcome = when {
        item.format == Format.THIS_OR_THAT -> when {
            answered == 50 -> Outcome.CLOSE
            answered == guessed -> Outcome.RIGHT
            else -> Outcome.WRONG
        }
        abs(guessed - answered) <= RIGHT_WITHIN -> Outcome.RIGHT
        abs(guessed - answered) <= CLOSE_WITHIN -> Outcome.CLOSE
        else -> Outcome.WRONG
    }

    /** The guess for the newest answer given today, if the app made one, to show under the next question. */
    fun latestToday(state: JournalState, library: Map<String, LibraryItem>, today: Long): Pair<LibraryItem, Guess>? {
        val last = state.profile.answers.lastOrNull { it.day == today } ?: return null
        val item = library[last.questionId] ?: return null
        val g = guesses(state, library).lastOrNull { it.questionId == item.id && it.day == today } ?: return null
        return item to g
    }

    /** One line about a guess, said after the answer. */
    fun reveal(item: LibraryItem, g: Guess): String {
        val what = when {
            item.choices.size < 2 -> "something else"
            item.format == Format.THIS_OR_THAT -> "\"${item.choices[if (g.guessed < 50) 0 else 1]}\""
            g.guessed < 42 -> "nearer \"${item.choices[0]}\""
            g.guessed > 58 -> "nearer \"${item.choices[1]}\""
            else -> "somewhere in the middle"
        }
        return when (g.outcome) {
            Outcome.RIGHT -> "Last one, I'd guessed $what. Spot on."
            Outcome.CLOSE -> "Last one, I'd guessed $what. Close."
            Outcome.WRONG -> "Last one, I'd guessed $what. You surprised me, so I'll ask more about that."
        }
    }

    data class Tally(val right: Int, val close: Int, val wrong: Int) {
        val total: Int get() = right + close + wrong
    }

    fun tally(guesses: List<Guess>): Tally =
        Tally(guesses.count { it.outcome == Outcome.RIGHT }, guesses.count { it.outcome == Outcome.CLOSE }, guesses.count { it.outcome == Outcome.WRONG })

    /**
     * What recent wrong guesses were about, still waiting for another question. A miss is settled
     * once a later answer feeds the same thing.
     */
    fun openMisses(state: JournalState, library: Map<String, LibraryItem>, today: Long): Set<String> {
        val misses = guesses(state, library).filter { it.outcome == Outcome.WRONG && it.day >= today - MISS_DAYS }
        if (misses.isEmpty()) return emptySet()
        val answers = state.profile.answerHistory + state.profile.answers
        return misses.flatMap { m ->
            val targets = library[m.questionId]?.let(::targets).orEmpty()
            targets.filter { t ->
                answers.none { a -> a.day > m.day && library[a.questionId]?.let { t in targets(it) } == true }
            }
        }.toSet()
    }

    /** An axis whose answers sit at opposite ends in two settings. */
    data class Split(val axis: Axis, val low: Setting, val high: Setting, val lowAt: Int, val highAt: Int) {
        val id: String get() = "pattern:setting:${axis.name.lowercase()}:${low.name.lowercase()}:${high.name.lowercase()}"
        val text: String get() = "You lean towards ${axis.left} ${low.phrase}, and towards ${axis.right} ${high.phrase}."
    }

    /** Where the same kind of choice goes one way in one setting and the other way in another. Biggest gap first. */
    fun splits(state: JournalState, library: Map<String, LibraryItem>): List<Split> =
        Axis.entries.mapNotNull { axis ->
            val bySetting = state.profile.answers.mapNotNull { a ->
                val item = library[a.questionId]?.takeIf { it.axis == axis && it.setting != null } ?: return@mapNotNull null
                position(item, a)?.let { item.setting!! to it }
            }.groupBy({ it.first }, { it.second })
                .filterValues { it.size >= SPLIT_MIN_EACH }
                .mapValues { it.value.average().roundToInt() }
            if (bySetting.size < 2) return@mapNotNull null
            val low = bySetting.minBy { it.value }
            val high = bySetting.maxBy { it.value }
            if (high.value - low.value < SPLIT_GAP || low.value > 40 || high.value < 60) return@mapNotNull null
            Split(axis, low.key, high.key, low.value, high.value)
        }.sortedByDescending { it.highAt - it.lowAt }

    fun found(state: JournalState, library: Map<String, LibraryItem>): List<Patterns.Found> =
        splits(state, library).map { Patterns.Found(it.id, it.text) }

    /** Run after a quick answer is saved, so a new "depends on the setting" line can be offered. */
    fun afterAnswer(state: JournalState, library: Map<String, LibraryItem>, today: Long): JournalState =
        Patterns.apply(state, library, today)
}
