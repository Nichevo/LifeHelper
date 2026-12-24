package app.lifehelper.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Parts of life the worry map covers, so the list isn't only the risks that already worry you. */
@Serializable
enum class RiskArea(val label: String) {
    @SerialName("health") HEALTH("Health"),
    @SerialName("money") MONEY("Money"),
    @SerialName("work") WORK("Work"),
    @SerialName("family") FAMILY("Family"),
    @SerialName("relationships") RELATIONSHIPS("Relationships"),
    @SerialName("home") HOME("Home and safety"),
    @SerialName("self") SELF("Yourself"),
}

/** One thing that could go wrong. Built-in ones live in [WorryMap.builtIn]; you can add your own. */
@Serializable
data class Risk(
    val id: String,
    val text: String,
    val area: RiskArea,
    /** Builds up over years, so "how likely in the next year" would always make it look small. */
    val slow: Boolean = false,
)

/** One rating of a risk, each 0 to 10. Kept every time, so the map can show change. */
@Serializable
data class WorryRating(
    val riskId: String,
    val day: Long,
    /** How much it worries you. */
    val worry: Int,
    /** How likely it is: in the next year or so, or over the coming years for a slow risk. */
    val likelihood: Int,
    /** How bad it would be if it happened. */
    val impact: Int,
) {
    init {
        require(worry in 0..10 && likelihood in 0..10 && impact in 0..10) { "ratings are 0 to 10" }
    }
}

/** Why a gap might be there: reasons picked, and where following the worry down led. */
@Serializable
data class WorryWhy(
    val riskId: String,
    val day: Long,
    /** The kind of gap when this was answered: "over" or "blind". */
    val kind: String,
    val reasons: List<String> = emptyList(),
    /** "If it happened, what would it mean about you or us?" in your own words. */
    val meaning: String = "",
)

@Serializable
data class WorryState(
    val ratings: List<WorryRating> = emptyList(),
    val whys: List<WorryWhy> = emptyList(),
    val custom: List<Risk> = emptyList(),
    /** Risks that don't apply to you. */
    val off: Set<String> = emptySet(),
)

/**
 * The worry map: rate how much each risk worries you, and separately how likely and how bad it
 * would be. Worry often follows how a risk feels more than how big it is, so the gaps show where
 * you may worry more than the risk calls for, and where a big risk gets little thought.
 * Ratings come one at a time in the day's questions, and come back every so often to see change.
 */
object WorryMap {
    val builtIn: List<Risk> = listOf(
        Risk("health-serious", "A serious health problem of your own", RiskArea.HEALTH),
        Risk("money-short", "Money running short", RiskArea.MONEY),
        Risk("work-job", "Losing your job or income", RiskArea.WORK),
        Risk("rel-distant", "Growing distant from your partner", RiskArea.RELATIONSHIPS),
        Risk("family-ill", "A parent or relative becoming ill", RiskArea.FAMILY),
        Risk("home-road", "An accident on the road", RiskArea.HOME),
        Risk("self-letdown", "Letting people down", RiskArea.SELF),
        Risk("health-slow", "Too little sleep or movement adding up over years", RiskArea.HEALTH, slow = true),
        Risk("money-later", "Not having enough put aside for later in life", RiskArea.MONEY, slow = true),
        Risk("work-burnout", "Burning out", RiskArea.WORK),
        Risk("rel-repair", "A falling-out that never gets repaired", RiskArea.RELATIONSHIPS),
        Risk("family-rift", "Drifting apart from family", RiskArea.FAMILY),
        Risk("home-scam", "Being scammed or hacked online", RiskArea.HOME),
        Risk("self-habits", "Drinking, screens or another habit creeping up", RiskArea.SELF),
        Risk("rel-friends", "Friendships fading", RiskArea.RELATIONSHIPS),
        Risk("home-fire", "A fire, flood or break-in at home", RiskArea.HOME),
    )

    /** Ratings come back after this many days, to see how they've moved. */
    const val RERATE_DAYS = 60

    /** A gap this big (on 0 to 10) counts as worrying more, or less, than the risk. */
    const val GAP = 3.0

    /** A "why" question isn't asked again about the same risk for this long. */
    const val WHY_REST_DAYS = 45

    /** Reasons a risk can feel bigger than it is. */
    val overReasons = listOf(
        "It feels out of my control",
        "It's vivid, I can picture it",
        "It's happened to me before",
        "It's happened to someone I know",
        "It's in the news a lot",
        "It would bring shame or blame",
        "It would hurt people I love",
        "It's new or uncertain",
    )

    /** Reasons a big risk can stay quiet. */
    val blindReasons = listOf(
        "It feels far off",
        "It feels in my control",
        "I haven't really thought about it",
        "It's too big to think about",
        "Someone else has it covered",
        "It's never happened to me",
        "It creeps up slowly",
        "Everyone around me does the same",
    )

    const val MEANING_QUESTION = "If it happened, what would it mean about you or us?"

    enum class Kind { OVER, BLIND, MATCHED }

    /** How a kind of gap is saved in [WorryWhy.kind]. */
    private fun kindKey(kind: Kind): String = if (kind == Kind.BLIND) "blind" else "over"

    fun likelihoodQuestion(risk: Risk): String =
        if (risk.slow) "How likely over the coming years" else "How likely in the next year or so"

    /** Where one risk sits on the map, from its latest rating. */
    data class Point(
        val risk: Risk,
        val rating: WorryRating,
        /** Likelihood and impact together, 0 to 10. */
        val size: Double,
        /** Worry minus size: above 0 worries you more than its size. */
        val gap: Double,
        val kind: Kind,
        /** The first rating, if it has been rated more than once. */
        val first: WorryRating?,
    )

    fun risks(state: JournalState): List<Risk> =
        (builtIn + state.worry.custom).filter { it.id !in state.worry.off }

    fun riskById(state: JournalState, id: String): Risk? = (builtIn + state.worry.custom).firstOrNull { it.id == id }

    fun latest(state: JournalState, riskId: String): WorryRating? =
        state.worry.ratings.filter { it.riskId == riskId }.maxByOrNull { it.day }

    /** Likelihood and impact together on 0 to 10. The geometric mean, so either near 0 keeps it small. */
    fun size(r: WorryRating): Double = sqrt((r.likelihood * r.impact).toDouble())

    fun kindOf(gap: Double): Kind = when {
        gap >= GAP -> Kind.OVER
        gap <= -GAP -> Kind.BLIND
        else -> Kind.MATCHED
    }

    /** Every rated risk, biggest gap first. */
    fun points(state: JournalState): List<Point> = risks(state).mapNotNull { risk ->
        val all = state.worry.ratings.filter { it.riskId == risk.id }.sortedBy { it.day }
        val last = all.lastOrNull() ?: return@mapNotNull null
        val s = size(last)
        val gap = last.worry - s
        Point(risk, last, s, gap, kindOf(gap), all.first().takeIf { all.size > 1 })
    }.sortedByDescending { abs(it.gap) }

    fun unrated(state: JournalState): List<Risk> =
        risks(state).filter { r -> state.worry.ratings.none { it.riskId == r.id } }

    // ---------------- Daily questions ----------------

    private const val RATE_PREFIX = "worry:"
    private const val WHY_PREFIX = "worry-why:"

    /** The question to show today: a gap to look into, or a risk to rate. */
    sealed interface Question {
        val risk: Risk
        data class Rate(override val risk: Risk, val last: WorryRating?) : Question
        data class Why(override val risk: Risk, val point: Point) : Question
    }

    fun doneToday(state: JournalState, today: Long): Boolean =
        state.worry.ratings.any { it.day == today } || state.worry.whys.any { it.day == today } ||
            state.shown.any { (id, day) -> day == today && (id.startsWith(RATE_PREFIX) || id.startsWith(WHY_PREFIX)) }

    /**
     * The day's worry question, or null if one was done today or nothing is due. A clear gap
     * that hasn't been looked into lately comes first; then risks never rated, in the built-in
     * order that moves across areas; then ratings older than [RERATE_DAYS], oldest first.
     * With [more], the daily limit is lifted but nothing answered or skipped today comes back.
     */
    fun next(state: JournalState, today: Long, more: Boolean = false): Question? {
        if (!more && doneToday(state, today)) return null
        fun touchedToday(prefix: String, id: String) = state.shown[prefix + id] == today ||
            state.worry.ratings.any { it.riskId == id && it.day == today } || state.worry.whys.any { it.riskId == id && it.day == today }

        val why = points(state).firstOrNull { p ->
            p.kind != Kind.MATCHED && !touchedToday(WHY_PREFIX, p.risk.id) &&
                state.worry.whys.none { it.riskId == p.risk.id && it.kind == kindKey(p.kind) && today - it.day < WHY_REST_DAYS } &&
                (state.shown[WHY_PREFIX + p.risk.id]?.let { today - it >= 7 } ?: true)
        }
        if (why != null) return Question.Why(why.risk, why)

        val fresh = unrated(state).filter { !touchedToday(RATE_PREFIX, it.id) }
            .sortedBy { state.shown[RATE_PREFIX + it.id] ?: Long.MIN_VALUE }
        fresh.firstOrNull()?.let { return Question.Rate(it, null) }

        return risks(state).mapNotNull { r -> latest(state, r.id)?.let { r to it } }
            .filter { (r, last) -> today - last.day >= RERATE_DAYS && !touchedToday(RATE_PREFIX, r.id) }
            .minByOrNull { (_, last) -> last.day }
            ?.let { (r, last) -> Question.Rate(r, last) }
    }

    fun rate(state: JournalState, riskId: String, worry: Int, likelihood: Int, impact: Int, today: Long): JournalState {
        val r = WorryRating(riskId, today, worry.coerceIn(0, 10), likelihood.coerceIn(0, 10), impact.coerceIn(0, 10))
        // One rating a day per risk: a second one the same day replaces the first.
        val kept = state.worry.ratings.filterNot { it.riskId == riskId && it.day == today }
        return Journal.markShown(state.copy(worry = state.worry.copy(ratings = kept + r)), RATE_PREFIX + riskId, today)
    }

    fun answerWhy(state: JournalState, riskId: String, kind: Kind, reasons: List<String>, meaning: String, today: Long): JournalState {
        val w = WorryWhy(riskId, today, kindKey(kind), reasons, meaning.trim().take(1000))
        val kept = state.worry.whys.filterNot { it.riskId == riskId && it.day == today }
        return Journal.markShown(state.copy(worry = state.worry.copy(whys = kept + w)), WHY_PREFIX + riskId, today)
    }

    fun skip(state: JournalState, q: Question, today: Long): JournalState =
        Journal.markShown(state, (if (q is Question.Why) WHY_PREFIX else RATE_PREFIX) + q.risk.id, today)

    /** The question's wording, for the Today card. */
    fun whyQuestion(p: Point): String = when (p.kind) {
        Kind.BLIND -> "\"${p.risk.text}\" scores high on likelihood and impact, but low on worry. What keeps it quiet?"
        else -> "\"${p.risk.text}\" worries you more than its likelihood and impact. What makes it feel bigger?"
    }

    fun reasonsFor(kind: Kind): List<String> = if (kind == Kind.BLIND) blindReasons else overReasons

    // ---------------- Your own risks ----------------

    /** Adds a risk of your own. One that's already there isn't doubled: if it was hidden, it comes back. */
    fun addRisk(state: JournalState, text: String, area: RiskArea, id: String, slow: Boolean = false): JournalState {
        val t = text.trim().take(80)
        if (t.isEmpty()) return state
        (builtIn + state.worry.custom).firstOrNull { it.text.equals(t, ignoreCase = true) }?.let { return setOff(state, it.id, false) }
        return state.copy(worry = state.worry.copy(custom = state.worry.custom + Risk("own-$id", t, area, slow)))
    }

    /** Deletes a risk you added, with its ratings and reasons. Built-in ones can only be hidden. */
    fun removeOwn(state: JournalState, riskId: String): JournalState {
        if (state.worry.custom.none { it.id == riskId }) return state
        val w = state.worry
        return state.copy(
            worry = w.copy(
                custom = w.custom.filterNot { it.id == riskId },
                ratings = w.ratings.filterNot { it.riskId == riskId },
                whys = w.whys.filterNot { it.riskId == riskId },
                off = w.off - riskId,
            ),
        )
    }

    fun setOff(state: JournalState, riskId: String, off: Boolean): JournalState =
        state.copy(worry = state.worry.copy(off = if (off) state.worry.off + riskId else state.worry.off - riskId))

    // ---------------- Reading the map ----------------

    /**
     * Two risks of about the same size where only one worries you, to compare side by side:
     * what makes one bother you and not the other?
     */
    fun matchedPair(state: JournalState): Pair<Point, Point>? {
        val pts = points(state)
        return pts.filter { it.kind == Kind.OVER }.flatMap { a ->
            pts.filter { b -> b.risk.id != a.risk.id && b.rating.worry <= a.rating.worry - 3 && abs(b.size - a.size) <= 1.5 }
                .map { b -> a to b }
        }.maxByOrNull { (a, b) -> a.rating.worry - b.rating.worry }
    }

    /** How the worry for a risk has moved since it was first rated, in words, or null if unchanged. */
    fun drift(p: Point, monthOf: (Long) -> String): String? {
        val first = p.first ?: return null
        val d = p.rating.worry - first.worry
        if (abs(d) < 2) return null
        return "Worry ${first.worry} in ${monthOf(first.day)}, ${p.rating.worry} now"
    }

    /** The latest reasons that go with the gap as it is now. Older ones, from when it leaned the other way, don't count. */
    fun reasonsNow(state: JournalState, p: Point): List<String> =
        if (p.kind == Kind.MATCHED) emptyList()
        else state.worry.whys.filter { it.riskId == p.risk.id && it.kind == kindKey(p.kind) }.maxByOrNull { it.day }?.reasons.orEmpty()

    /** Reasons picked across all the "why" answers, most common first: your usual worry drivers. */
    fun drivers(state: JournalState): List<Pair<String, Int>> =
        state.worry.whys.flatMap { it.reasons }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

    /** A short summary line for the top of the map. */
    fun summary(state: JournalState): String {
        val pts = points(state)
        val total = risks(state).size
        if (pts.isEmpty()) return "Nothing rated yet. Ratings come one a day in Today's questions, or rate them here."
        val over = pts.count { it.kind == Kind.OVER }
        val blind = pts.count { it.kind == Kind.BLIND }
        val parts = buildList {
            if (over > 0) add("$over worr${if (over == 1) "ies" else "y"} you more than ${if (over == 1) "its" else "their"} risk")
            if (blind > 0) add("$blind may deserve more thought")
        }
        val head = "${pts.size} of $total rated."
        return if (parts.isEmpty()) "$head Your worry fits the risks so far." else "$head " + parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
    }

    /**
     * Moves dots that would cover each other just far enough apart to be [gap] from each other,
     * staying on the 0 to 10 chart. Dots with room around them stay exactly where they are.
     */
    fun spread(at: List<Pair<Double, Double>>, gap: Double): List<Pair<Double, Double>> {
        val x = at.map { it.first }.toDoubleArray()
        val y = at.map { it.second }.toDoubleArray()
        var rounds = 0
        do {
            var moved = false
            for (i in x.indices) for (j in i + 1 until x.size) {
                var dx = x[j] - x[i]
                var dy = y[j] - y[i]
                var d = sqrt(dx * dx + dy * dy)
                if (d >= gap - 0.001) continue
                // The same spot: pick a direction that differs from pair to pair.
                if (d < 0.01) { dx = cos((i + j) * 2.4); dy = sin((i + j) * 2.4); d = 1.0 }
                val push = (gap - sqrt((x[j] - x[i]).pow(2) + (y[j] - y[i]).pow(2))) / 2
                x[i] = (x[i] - dx / d * push).coerceIn(0.0, 10.0)
                y[i] = (y[i] - dy / d * push).coerceIn(0.0, 10.0)
                x[j] = (x[j] + dx / d * push).coerceIn(0.0, 10.0)
                y[j] = (y[j] + dy / d * push).coerceIn(0.0, 10.0)
                moved = true
            }
            rounds++
        } while (moved && rounds < 80)
        return x.indices.map { x[it] to y[it] }
    }

    fun rounded(d: Double): String = ((d * 10).roundToInt() / 10.0).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
}
