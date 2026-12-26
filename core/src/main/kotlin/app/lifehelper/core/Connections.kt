package app.lifehelper.core

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Your answer to "these two profiles disagree, which fits?". One per topic, so [id] is the topic's.
 * [fits] and [against] are reading keys; both null means it depends who you're with.
 */
@Serializable
data class SettledTopic(
    val id: String,
    val day: Long,
    val fits: String? = null,
    val against: String? = null,
    /** Where the one that fits sat, on the topic's own scale. */
    val value: Int? = null,
) {
    val depends: Boolean get() = fits == null
}

/**
 * What ties the profiles together. Several profiles look at the same thing under different names
 * (Big Five extraversion, Myers-Briggs I or E, Hogan sociability), so each [Topic] lines those up on
 * one scale: where they agree, where they pull apart, and what they say together.
 *
 * Not to be confused with [ConnectionWeb], which is about the people in your life.
 */
object Connections {
    /**
     * A spectrum that belongs to a topic. [reverse] when the spectrum's right end is the topic's left.
     * [related] ones only touch the topic: they show and count a little, but never make a disagreement
     * or pass clues on.
     */
    data class Member(val dim: String, val reverse: Boolean = false, val related: Boolean = false)

    /** [leanLeft] and [leanRight] finish the sentence "Most lean towards …". */
    data class Topic(
        val id: String,
        val title: String,
        val left: String,
        val right: String,
        val leanLeft: String,
        val leanRight: String,
        val members: List<Member>,
    ) {
        val core: List<Member> = members.filterNot { it.related }
        fun lean(value: Int): String = if (value < 50) leanLeft else leanRight

        /** The end of the line a value is nearest, as a short answer: "Step back first". */
        fun end(value: Int): String = if (value < 50) left else right

        /** Topics that run from "matters less" to "matters a lot" need their own sentences. */
        private val matters: Boolean get() = left == "Matters less"

        fun split(): String =
            if (matters) "Your profiles don't agree yet on how much $leanRight matter to you."
            else "Your profiles are split between $leanLeft and $leanRight."

        fun itDepends(): String =
            if (matters) "How much $leanRight matter depends who you're with."
            else "It depends who you're with: sometimes $leanLeft, sometimes $leanRight."

        fun youSaid(value: Int): String =
            if (matters) "You said this ${if (value < 50) "matters less" else "matters a lot"} to you."
            else "You said ${lean(value)} is more like you."
    }

    private fun m(dim: String) = Member(dim)
    private fun rev(dim: String) = Member(dim, reverse = true)
    private fun near(dim: String, reverse: Boolean = false) = Member(dim, reverse, related = true)

    val topics: List<Topic> = listOf(
        Topic(
            "recharge", "Recharging and company", "On your own", "With people", "recharging on your own", "getting energy from people",
            listOf(m("type.ie"), m("b5.extra"), m("hogan.sociability"), near("hogan.affiliation"), near("sf.woo"), near("disc.pace"), near("comm.think"), near("learn.social")),
        ),
        Topic(
            "stress", "How stress lands", "Stay steady", "Feel it strongly", "staying steady", "feeling it strongly",
            listOf(m("b5.sens"), rev("hogan.adjustment"), m("hogan.excitable"), near("sens.level"), near("feel.reappraise", reverse = true), near("kind.mindful", reverse = true)),
        ),
        Topic(
            "retreat", "When things get hard with someone", "Sort it out now", "Step back first", "sorting it out now", "stepping back first",
            listOf(rev("conf.timing"), m("hogan.reserved"), near("att.distance.partner"), near("feel.express", reverse = true), near("hogan.leisurely")),
        ),
        Topic(
            "speaking", "Saying what you need", "Hint or keep quiet", "Say it plainly", "keeping quiet or hinting", "saying it plainly",
            listOf(m("comm.direct"), rev("hogan.dutiful"), near("feel.express"), near("sf.command"), near("hogan.leisurely", reverse = true)),
        ),
        Topic(
            "closeness", "Closeness", "Want space", "Want closeness", "wanting space", "wanting closeness",
            listOf(rev("att.distance.partner"), m("val.care"), m("sf.relator"), near("love.time"), near("love.touch"), near("val.independence", reverse = true)),
        ),
        Topic(
            "heart", "Head or heart", "Head and results", "Heart and people", "facts and results", "people and feelings",
            listOf(m("type.tf"), m("b5.agree"), m("disc.focus"), m("hogan.sensitivity"), near("sf.empathy"), near("sf.harmony"), near("comm.listen", reverse = true)),
        ),
        Topic(
            "lead", "Taking the lead", "Hang back", "Step forward", "letting others lead", "stepping forward",
            listOf(m("disc.pace"), m("hogan.ambition"), m("sf.command"), near("sf.activator"), near("sf.self-assurance"), near("hogan.bold")),
        ),
        Topic(
            "order", "Plans and order", "Go with it", "Planned and organised", "going with the flow", "planning and order",
            listOf(rev("type.jp"), m("b5.consc"), m("hogan.prudence"), m("sf.discipline"), near("sf.adaptability", reverse = true), near("hogan.diligent")),
        ),
        Topic(
            "ideas", "New ideas", "Tried and tested", "New and big-picture", "the tried and tested", "new ideas and the big picture",
            listOf(m("type.sn"), m("b5.open"), m("hogan.inquisitive"), m("sf.ideation"), near("learn.structure"), near("sf.futuristic"), near("hogan.tradition", reverse = true)),
        ),
        Topic(
            "drive", "Getting ahead", "Content as things are", "Driven to achieve", "being content as things are", "getting ahead",
            listOf(m("val.achievement"), m("hogan.power"), m("sf.achiever"), m("sf.competition"), near("hogan.ambition"), near("val.status"), near("hogan.recognition"), near("hogan.commerce")),
        ),
        Topic(
            "safety", "Safety and certainty", "Fine with risk", "Like certainty", "being fine with risk", "safety and certainty",
            listOf(m("val.security"), m("hogan.security"), m("hogan.cautious"), m("sf.deliberative"), near("hogan.mischievous", reverse = true)),
        ),
        Topic(
            "helping", "Helping and fairness", "Matters less", "Matters a lot", "this mattering less", "helping people and fairness",
            listOf(m("val.fairness"), m("hogan.altruistic"), near("val.care"), near("sf.developer"), near("sf.includer"), near("sf.consistency")),
        ),
        Topic(
            "learning", "Learning and understanding", "Matters less", "Matters a lot", "this mattering less", "learning and understanding things",
            listOf(m("val.learning"), m("hogan.learning"), m("hogan.science"), m("sf.learner"), near("sf.input"), near("sf.intellection"), near("sf.analytical")),
        ),
        Topic(
            "fun", "Fun and enjoyment", "Matters less", "Matters a lot", "this mattering less", "fun and enjoyment",
            listOf(m("val.enjoyment"), m("hogan.hedonism"), near("sf.positivity")),
        ),
    )

    val byId: Map<String, Topic> = topics.associateBy { it.id }

    private val byCoreDim: Map<String, List<Pair<Topic, Member>>> =
        topics.flatMap { t -> t.core.map { it.dim to (t to it) } }.groupBy({ it.first }, { it.second })

    /** The short name of a profile, with the three Hogan reports as one. */
    fun family(lens: Lens): String = when (lens) {
        Lens.TYPE -> "Myers-Briggs"
        Lens.DISC -> "DISC"
        Lens.HOGAN_HPI, Lens.HOGAN_HDS, Lens.HOGAN_MVPI -> "Hogan"
        Lens.CONFLICT -> "Conflict style"
        Lens.FEELINGS -> "Handling feelings"
        Lens.COMMUNICATION -> "Communication"
        Lens.LEARNING -> "Learning style"
        else -> lens.title
    }

    private val shortNames = mapOf(
        "type.ie" to "I or E", "type.sn" to "S or N", "type.tf" to "T or F", "type.jp" to "J or P",
        "disc.pace" to "pace", "disc.focus" to "focus", "conf.timing" to "timing",
        "comm.direct" to "plain speaking", "comm.think" to "thinking out loud", "comm.listen" to "listening",
        "feel.express" to "showing feelings", "feel.reappraise" to "rethinking", "kind.mindful" to "noticing",
        "learn.social" to "company", "learn.structure" to "big picture",
        "att.distance.partner" to "space with a partner",
    )

    fun label(dim: Dim): String {
        val part = shortNames[dim.id] ?: dim.name?.let { Wording.midSentence(it) } ?: return family(dim.lens)
        return "${family(dim.lens)}: $part"
    }

    // ---- Readings -------------------------------------------------------------------------

    /** The key of the reading made from check-ins, writing and tools instead of answers. */
    const val LOGGED = "logged"

    /** Where one profile sits on a topic, from 0 (left) to 100 (right). */
    data class Reading(
        /** The spectrum's id, or [LOGGED]. */
        val key: String,
        val label: String,
        val family: String,
        val value: Int,
        val sure: Sureness,
        val clues: Int,
        /** Enough behind it to say it disagrees with another profile. */
        val solid: Boolean,
        val related: Boolean,
    ) {
        val plural: Boolean get() = key == LOGGED
    }

    data class Gap(val topic: Topic, val a: Reading, val b: Reading) {
        val size: Int get() = abs(a.value - b.value)

        /** "Hogan: sociability points towards getting energy from people. Your check-ins point towards …" */
        fun text(): String = listOf(a, b).joinToString(" ") { r ->
            "${r.label} ${if (r.plural) "point" else "points"} towards ${topic.lean(r.value)}."
        }
    }

    enum class Together(val label: String) {
        AGREE("Agreeing"), APART("Pulling apart"), SETTLED("Settled by you"), OPEN("Still taking shape")
    }

    data class View(
        val topic: Topic,
        val readings: List<Reading>,
        /** Where they sit together, 0 to 100. */
        val lean: Int,
        val together: Together,
        val gap: Gap?,
        val settled: SettledTopic?,
        val line: String,
    ) {
        val families: List<String> get() = readings.map { it.family }.distinct()
        val clues: Int get() = readings.sumOf { it.clues }

        /** How it stands, in a word or two. "Mostly" when one or more of them sit elsewhere. */
        val status: String get() = if (together == Together.AGREE && !readings.all { if (lean < 50) it.value < LEFT else it.value > RIGHT }) "Mostly agreeing" else together.label
    }

    private val behaviour = setOf(ClueSource.CHECK_IN, ClueSource.JOURNAL, ClueSource.TOOL)

    private const val LEFT = 42
    private const val RIGHT = 58
    /** Two readings this far apart, on opposite sides of the middle, disagree. */
    const val APART = 35
    /** A settled disagreement comes back after this long if the two still disagree. */
    const val SETTLE_DAYS = 120
    private const val OUTLIER = 25

    /** The topics at least two different profiles have looked at, clearest first. */
    fun views(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<View> {
        // Only what each profile was told directly: clues passed between them would make them agree by themselves.
        val byDim = Lenses.ownClues(state, library).filter { it.borrowedFrom == null && it.day <= today }.groupBy { it.dim }
        val hidden = state.profile.lensesOff
        return topics.mapNotNull { t -> view(t, byDim, state, hidden, today) }
            .sortedWith(compareBy<View> { it.together.ordinal.let { o -> if (o == Together.APART.ordinal) -1 else o } }.thenByDescending { it.families.size }.thenByDescending { it.clues })
    }

    private fun view(t: Topic, byDim: Map<String, List<Clue>>, state: JournalState, hidden: Set<Lens>, today: Long): View? {
        val fromLenses = t.members.mapNotNull { mem ->
            val dim = Lenses.byId.getValue(mem.dim).takeIf { it.lens !in hidden } ?: return@mapNotNull null
            val clues = byDim[mem.dim].orEmpty().filter { it.source !in behaviour }
            val e = Lenses.estimate(dim, clues, state.profile.lensEdits, today) ?: return@mapNotNull null
            // A low-ranked strength only means other themes come first, so it says nothing about the topic.
            if (dim.lens == Lens.STRENGTHS && e.usual < 50) return@mapNotNull null
            val report = clues.any { it.source == ClueSource.ASSESSMENT || it.source == ClueSource.STRENGTHS_REPORT }
            Reading(
                key = dim.id, label = label(dim), family = family(dim.lens), value = flip(e.usual, mem.reverse), sure = e.sure, clues = e.clues,
                solid = !mem.related && (e.clues >= 2 || e.setByYou || report), related = mem.related,
            )
        }
        val readings = (fromLenses + listOfNotNull(logged(t, byDim, today))).sortedBy { it.related }
        if (readings.none { !it.related } || readings.map { it.family }.distinct().size < 2) return null

        val settled = state.profile.settledTopics.firstOrNull { it.id == t.id }
            ?.takeIf { it.depends || today - it.day < SETTLE_DAYS || widest(t, readings) == null }
        val gap = if (settled == null) widest(t, readings) else null
        val weights = readings.map { r ->
            (if (r.related) 0.4 else 1.0) * (if (r.solid) 1.0 else 0.5) *
                (if (settled?.fits == r.key) 2.0 else if (settled != null && settled.against == r.key) 0.3 else 1.0)
        }
        val lean = (readings.indices.sumOf { readings[it].value * weights[it] } / weights.sum()).roundToInt()
        val lefts = readings.filter { it.value < LEFT }
        val rights = readings.filter { it.value > RIGHT }
        val side = if (lean < 50) lefts else rights
        val agree = lean !in LEFT..RIGHT && side.map { it.family }.distinct().size >= 2 && side.size * 3 >= readings.size * 2
        val together = when {
            settled != null -> Together.SETTLED
            gap != null -> Together.APART
            agree -> Together.AGREE
            else -> Together.OPEN
        }
        return View(t, readings, lean, together, gap, settled, line(t, readings, lean, together, gap, settled, side.size))
    }

    private fun flip(v: Int, reverse: Boolean) = if (reverse) 100 - v else v

    /** What check-ins, writing and tools say about a topic, apart from any answer. */
    private fun logged(t: Topic, byDim: Map<String, List<Clue>>, today: Long): Reading? {
        val clues = t.core.flatMap { mem -> byDim[mem.dim].orEmpty().filter { it.source in behaviour }.map { it.copy(value = flip(it.value, mem.reverse)) } }
            .distinctBy { it.origin }
        if (clues.isEmpty()) return null
        val w = clues.map { it.weight * 0.5.pow((today - it.day) / Lenses.HALF_LIFE_DAYS) }
        val value = (clues.indices.sumOf { clues[it].value * w[it] } / w.sum()).roundToInt()
        val name = when (clues.groupingBy { it.source }.eachCount().maxBy { it.value }.key) {
            ClueSource.JOURNAL -> "Your journal answers"
            ClueSource.TOOL -> "The tools you used"
            else -> "Your check-ins"
        }
        // Each of these clues already sums up a month, so one is enough to stand on.
        return Reading(LOGGED, name, name, value, if (clues.size >= 3) Sureness.SHAPING else Sureness.EARLY, clues.size, solid = true, related = false)
    }

    /** The two solid readings from different profiles that sit furthest apart, if that is far enough. */
    private fun widest(t: Topic, readings: List<Reading>): Gap? {
        val solid = readings.filter { it.solid }
        return solid.filter { it.value <= 45 }.flatMap { l -> solid.filter { it.value >= 55 && it.family != l.family }.map { Gap(t, it, l) } }
            .filter { it.size >= APART }.maxByOrNull { it.size }
    }

    private fun line(t: Topic, readings: List<Reading>, lean: Int, together: Together, gap: Gap?, settled: SettledTopic?, onSide: Int): String {
        val n = readings.size
        fun most() = when {
            onSide == n && n == 2 -> "Both lean towards ${t.lean(lean)}."
            onSide == n -> "All ${number(n)} lean towards ${t.lean(lean)}."
            else -> "${number(onSide).replaceFirstChar { it.uppercase() }} of ${number(n)} lean${if (onSide == 1) "s" else ""} towards ${t.lean(lean)}."
        }
        return when (together) {
            Together.APART -> gap!!.text()
            Together.SETTLED -> when {
                settled!!.depends -> "You said it depends who you're with."
                else -> "${t.youSaid(settled.value ?: lean)} Together your profiles lean towards ${t.lean(lean)}."
            }
            Together.AGREE -> most() + (outlier(readings)?.let { (r, right) -> " ${r.label} ${if (r.plural) "sit" else "sits"} further ${if (right) "right" else "left"} than the rest." } ?: "")
            Together.OPEN -> if (lean in LEFT..RIGHT) "Together they sit near the middle." else "Leaning towards ${t.lean(lean)} so far, but it's mixed."
        }
    }

    /** The reading furthest from the average of the others, and whether it sits to their right. */
    private fun outlier(readings: List<Reading>): Pair<Reading, Boolean>? {
        if (readings.size < 3) return null
        val (r, diff) = readings.map { r -> r to r.value - (readings - r).map { it.value }.average() }.maxBy { abs(it.second) }
        return if (abs(diff) >= OUTLIER) r to (diff > 0) else null
    }

    private fun number(n: Int): String = listOf("none", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").getOrElse(n) { "$n" }

    // ---- Settling a disagreement ----------------------------------------------------------

    /** Records which of the two fits. Null [fits] means it depends who you're with. */
    fun settle(state: JournalState, gap: Gap, fits: Reading?, today: Long): JournalState {
        val against = fits?.let { if (it.key == gap.a.key) gap.b else gap.a }
        return put(state, SettledTopic(gap.topic.id, today, fits?.key, against?.key, fits?.value), gap.topic.id)
    }

    fun unsettle(state: JournalState, topicId: String): JournalState = put(state, null, topicId)

    private fun put(state: JournalState, s: SettledTopic?, topicId: String): JournalState =
        state.copy(profile = state.profile.copy(settledTopics = state.profile.settledTopics.filterNot { it.id == topicId } + listOfNotNull(s)))

    /** Saying which profile fits is a clue for the other one. */
    fun settledClues(state: JournalState): List<Clue> = state.profile.settledTopics.mapNotNull { s ->
        val topic = byId[s.id] ?: return@mapNotNull null
        val member = topic.members.firstOrNull { it.dim == s.against } ?: return@mapNotNull null
        val value = s.value ?: return@mapNotNull null
        Clue(
            id = "s:${topic.id}:${member.dim}", dim = member.dim, value = flip(value, member.reverse), day = s.day, source = ClueSource.YOU,
            text = topic.youSaid(value), weight = SETTLED_WEIGHT,
        )
    }

    private const val SETTLED_WEIGHT = 3.0

    // ---- Answers travel -------------------------------------------------------------------

    /** How strong a passed-on clue is next to the answer it came from. */
    const val TRAVEL_SHARE = 1.0 / 3

    /** Strength themes rank against each other and attachment is about one relationship, so neither takes clues from elsewhere. */
    private val noTravel = setOf(Lens.STRENGTHS, Lens.ATTACHMENT)

    /**
     * The lighter clues that answers pass on to profiles looking at the same topic. Each answer gives a
     * profile at most one, and none where it already counts directly. Answers near the middle, reports and
     * your own settings stay where they are, as do topics you said depend on who you're with.
     */
    fun travelling(own: List<Clue>, state: JournalState): List<Clue> {
        val direct = own.mapTo(HashSet()) { it.origin to it.dim }
        val depends = state.profile.settledTopics.filter { it.depends }.map { it.id }.toSet()
        return own.asSequence()
            .filter { it.borrowedFrom == null && it.value !in LEFT..RIGHT && (it.source == ClueSource.QUESTION || it.source == ClueSource.PROMPT || it.source in behaviour) }
            .flatMap { c ->
                val from = Lenses.byId.getValue(c.dim).lens
                byCoreDim[c.dim].orEmpty().asSequence().filter { it.first.id !in depends && from != Lens.ATTACHMENT }.flatMap { (topic, mem) ->
                    topic.core.asSequence()
                        .filter { it.dim != mem.dim && (c.origin to it.dim) !in direct }
                        .filter { to -> Lenses.byId.getValue(to.dim).lens.let { it != from && it !in noTravel } }
                        .map { to ->
                            c.copy(
                                id = "t:${c.id.replace(':', '|')}:${to.dim}", dim = to.dim, value = flip(c.value, mem.reverse != to.reverse),
                                weight = c.weight * TRAVEL_SHARE, borrowedFrom = from,
                            )
                        }
                }
            }
            .sortedByDescending { it.weight }
            .distinctBy { it.origin to it.dim }
            .toList()
    }

    // ---- The next question ----------------------------------------------------------------

    /** The widest disagreement you haven't settled. */
    fun nextGap(state: JournalState, library: Map<String, LibraryItem>, today: Long): Gap? =
        views(state, library, today).mapNotNull { it.gap }.maxByOrNull { it.size }

    /** Whether answering [item] adds to one of the profiles that disagree. */
    fun helps(item: LibraryItem, gap: Gap): Boolean {
        val dims = gap.topic.core.map { it.dim }
        return item.lenses.any { link -> Lenses.targets(link.dim).any { it in dims } }
    }

    /** Why a question is being asked now, when it is there to help settle a disagreement. */
    fun reasonFor(item: LibraryItem, gap: Gap?): String? =
        if (gap == null || !helps(item, gap)) null
        else "Your profiles disagree about ${Wording.midSentence(gap.topic.title)}. This one helps settle it."

    // ---- You, taken together --------------------------------------------------------------

    /** Kinds of care as they read in a sentence: "kind words and practical help". */
    internal fun careWords(kinds: List<Dim>): String =
        Wording.join(kinds.map { if (it.id.endsWith(".acts")) "practical help" else Wording.midSentence(it.name!!) })

    internal fun careIsPlural(kinds: List<Dim>): Boolean = kinds.size > 1 || kinds.any { it.id.endsWith(".words") || it.id.endsWith(".gifts") }

    /** A few plain sentences on one side of you, and the profiles they came from. */
    data class Portrait(val id: String, val title: String, val text: String, val sources: List<String>)

    private class Writer(val est: Map<String, Estimate>, val views: Map<String, View>) {
        val lines = mutableListOf<String>()
        val from = linkedSetOf<String>()

        fun at(id: String): Int? = est[id]?.takeIf { it.sure != Sureness.EARLY || it.setByYou || it.clues >= 2 }?.usual

        fun say(line: String, vararg dims: String) {
            lines += line
            dims.forEach { from += family(Lenses.byId.getValue(it).lens) }
        }

        /** A line picked by where a topic leans. Says nothing where the profiles pull apart, so a guess isn't stated as fact. */
        fun topic(id: String, left: String?, middle: String?, right: String?) {
            val v = views[id] ?: return
            val text = when {
                v.gap != null -> v.topic.split()
                v.settled?.depends == true -> v.topic.itDepends()
                v.lean < LEFT -> left
                v.lean > RIGHT -> right
                else -> middle
            } ?: return
            lines += text
            from += v.readings.filter { !it.related }.map { it.family }
        }

        fun dim(id: String, low: String?, high: String?) {
            val v = at(id) ?: return
            val text = if (v < 40) low else if (v > 60) high else null
            text?.let { say(it, id) }
        }

        fun done(id: String, title: String): Portrait? =
            if (from.size < 2) null else Portrait(id, title, lines.joinToString(" "), from.map { if (it.startsWith("Your ") || it.startsWith("The ")) it.substringAfter(' ').replaceFirstChar { c -> c.uppercase() } else it })
    }

    /** Short portraits that combine profiles. Each needs at least two profiles behind it. */
    fun portraits(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Portrait> =
        portraits(Lenses.estimates(state, library, today).filterValues { it.dim.lens !in state.profile.lensesOff }, views(state, library, today))

    fun portraits(est: Map<String, Estimate>, views: List<View>): List<Portrait> {
        val byTopic = views.associateBy { it.topic.id }
        fun write(id: String, title: String, body: Writer.() -> Unit) = Writer(est, byTopic).apply(body).done(id, title)
        return listOfNotNull(
            write("recharging", "Recharging") {
                topic("recharge", "You recharge best on your own.", "You need a mix of company and time alone.", "Being with people fills you up.")
                dim("sens.level", "Noise and crowds don't wear you down much.", "Noise and busy places take a lot out of you, so quiet counts as rest.")
                dim("comm.think", "You like time to think before you talk.", "You often think best by talking it through.")
            },
            write("pressure", "Under pressure") {
                topic("stress", "You stay fairly steady under stress.", null, "Stress tends to land strongly with you.")
                val aim = at("conf.aim")
                val want = when {
                    aim == null || aim in LEFT..RIGHT -> ""
                    aim < LEFT -> ", and being understood matters more to you than a quick fix"
                    else -> ", and then you look for a fix"
                }
                topic("retreat", "When things get hard with someone, you'd rather sort it out straight away$want.", null, "When things get hard with someone, you tend to step back first$want.")
                if (want.isNotEmpty() && lines.any { want in it }) from += family(Lens.CONFLICT)
                dim("kind.kind", "You can be hard on yourself afterwards.", "You're fairly kind to yourself afterwards.")
                dim("feel.reappraise", null, "Looking at it another way helps you settle.")
            },
            write("closeness", "Closeness") {
                topic("closeness", "Having your own space matters to you, even with people you love.", null, "Being close to your people matters a lot to you.")
                fun top(giving: Boolean) = Lenses.dimsOf(Lens.LOVE).filter { it.giving == giving }
                    .mapNotNull { d -> at(d.id)?.takeIf { it >= 60 }?.let { d to it } }.sortedByDescending { it.second }.take(2).map { it.first }
                top(giving = false).takeIf { it.isNotEmpty() }?.let { t ->
                    say("${careWords(t).replaceFirstChar { it.uppercase() }} ${if (careIsPlural(t)) "help" else "helps"} you feel cared for.", t.first().id)
                }
                top(giving = true).firstOrNull()?.let { say("You often show care through ${careWords(listOf(it))}.", it.id) }
                dim("att.worry.partner", null, "Slow replies or distance can bring some worry.")
                topic("speaking", "Saying what you need plainly may help here.", null, "You tend to say what you need plainly, which helps here.")
            },
            write("drive", "What drives you") {
                val pulls = listOf("drive", "safety", "helping", "learning", "fun").mapNotNull { byTopic[it] }.filter { it.gap == null }
                val strong = pulls.filter { it.lean >= 60 }.sortedByDescending { it.lean }.take(2)
                val weak = pulls.filter { it.lean <= 35 }.minByOrNull { it.lean }
                if (strong.isNotEmpty()) {
                    // "Fun and enjoyment pull you", but "getting ahead pulls you".
                    fun verb(v: View, one: String, many: String) = if (" and " in v.topic.leanRight) many else one
                    val first = strong.first()
                    lines += "${first.topic.leanRight.replaceFirstChar { it.uppercase() }} ${verb(first, "pulls", "pull")} you most" +
                        (strong.getOrNull(1)?.let { ", along with ${it.topic.leanRight}" } ?: "") + "."
                    weak?.let { lines += "${it.topic.leanRight.replaceFirstChar { c -> c.uppercase() }} ${verb(it, "matters", "matter")} less to you." }
                    (strong + listOfNotNull(weak)).forEach { v -> from += v.readings.filter { !it.related }.map { it.family } }
                }
                topic("ideas", "You trust what's tried and tested.", null, "New ideas keep you interested.")
                topic("order", "You'd rather keep plans loose.", null, "You do best with a plan.")
            },
        )
    }
}
