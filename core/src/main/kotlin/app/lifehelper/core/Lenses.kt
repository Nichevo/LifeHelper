package app.lifehelper.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Ways of looking at yourself. Each one is a set of spectrums ([Dim]) that fill in slowly from
 * "clues": quick-question answers, tapped prompt answers and simple patterns in check-ins.
 * Nothing here is a test score or a diagnosis.
 */
@Serializable
enum class Lens(val title: String, val blurb: String, val note: String? = null) {
    @SerialName("type") TYPE(
        "Myers-Briggs style",
        "Four everyday preferences: where your energy goes, what you notice, how you decide, and how you like your days.",
        "A popular lens with weaker research behind it than the Big Five. A way of looking, not a label.",
    ),
    @SerialName("big_five") BIG_FIVE(
        "Big Five",
        "The five broad traits that personality research has found most often.",
        "The best-researched personality lens.",
    ),
    @SerialName("attachment") ATTACHMENT(
        "Attachment",
        "How safe closeness feels: how much you worry about the bond, and how much space you want. It can differ for each kind of relationship.",
    ),
    @SerialName("disc") DISC(
        "DISC style",
        "Two everyday leanings: how bold or steady your pace is, and whether you lean towards tasks or people. Together they point to one of four styles.",
        "A popular workplace lens with modest research behind it. A way of looking, not a label.",
    ),
    @SerialName("conflict") CONFLICT("In conflict", "What you tend to do when you disagree with someone."),
    @SerialName("love") LOVE(
        "Love languages",
        "How you like to receive care, and how you tend to give it. The two often differ.",
        "A popular idea rather than a research finding. Useful for talking about what feels like care.",
    ),
    @SerialName("feelings") FEELINGS("How you handle feelings", "Whether feelings show, and whether you can look at a hard moment another way."),
    @SerialName("self_kindness") SELF_KINDNESS("Self-compassion", "How you treat yourself when things go wrong."),
    @SerialName("values") VALUES("Values", "What matters most to you, from ten values found across many cultures."),
    @SerialName("strengths") STRENGTHS(
        "Strengths",
        "34 talent themes in four groups, from your StrengthsFinder ranking. They start where your report put them and shift as you answer.",
        "Our own questions, not the official test. Themes rank against each other; a low theme isn't a weakness.",
    ),
    @SerialName("hogan_hpi") HOGAN_HPI(
        "Hogan: everyday you",
        "Seven scales on how you come across day to day. They start from your Hogan HPI report and shift as you answer.",
        "Our own questions, not the official inventory.",
    ),
    @SerialName("hogan_hds") HOGAN_HDS(
        "Hogan: under pressure",
        "Eleven tendencies that can show when you're tired or stressed. They start from your Hogan HDS report and shift as you answer.",
        "Further right means more likely to show under strain. Most are strengths turned up too far.",
    ),
    @SerialName("hogan_mvpi") HOGAN_MVPI(
        "Hogan: what drives you",
        "Ten motives and values. They start from your Hogan MVPI report and shift as you answer.",
        "Our own questions, not the official inventory.",
    ),
    @SerialName("sensory") SENSORY("Sensory sensitivity", "How much noise, crowds and busy days take out of you."),
    @SerialName("communication") COMMUNICATION(
        "How you communicate",
        "How plainly you say things, how much detail you like, and how you like to talk things over.",
        "Everyday habits rather than a type. They often shift with who you are talking to.",
    ),
    @SerialName("learning") LEARNING(
        "How you like to learn",
        "How you like to take new things in.",
        "These are preferences. Research finds people don't learn better when taught in their favourite style, so use this to know yourself, not as a rule.",
    ),
}

/** One spectrum in a lens. Values run 0 (left) to 100 (right). */
data class Dim(
    val id: String,
    val lens: Lens,
    val left: String,
    val right: String,
    /** Short name for bar-style lenses (Big Five, values, love languages). */
    val name: String? = null,
    /** Myers-Briggs letters for the left and right ends. */
    val letters: Pair<Char, Char>? = null,
    val role: PersonRole? = null,
    /** Love languages: true for how you give care, false for how you like to receive it. */
    val giving: Boolean = false,
    /**
     * For a reading with one group of people (partner, family, friends or work): the overall
     * spectrum it belongs to. Questions about that group feed both.
     */
    val base: String? = null,
) {
    val label: String get() = when {
        base != null && role != null -> "$left or $right, ${Wording.midSentence(Lenses.withWhom(role))}"
        else -> name ?: "$left or $right"
    }
}

/** Where a clue came from. */
@Serializable
enum class ClueSource(val label: String) {
    QUESTION("Quick question"),
    PROMPT("Daily prompt"),
    CHECK_IN("Feeling check-ins"),
    JOURNAL("Journal answers"),
    TOOL("Tools you used"),
    ASSESSMENT("Hogan results"),
    STRENGTHS_REPORT("StrengthsFinder"),
    YOU("You set it"),
}

/** One piece of evidence for where you sit on a spectrum. */
data class Clue(
    val id: String,
    val dim: String,
    val value: Int,
    val day: Long,
    val source: ClueSource,
    val text: String,
    val weight: Double = 1.0,
    /** What it came from (one answer, one month of check-ins), shared by every clue that came from the same thing. */
    val origin: String = id,
    /** Set when the clue was passed on from a related profile, not given to this one directly. */
    val borrowedFrom: Lens? = null,
) {
    /** Passed on by [Connections]. The links a report brings with it are part of that report's result, so they don't count here. */
    val travelled: Boolean get() = borrowedFrom != null && source != ClueSource.ASSESSMENT && source != ClueSource.STRENGTHS_REPORT
}

/** A link from a library question to a spectrum, saved in the library JSON. */
@Serializable
data class LensLink(
    val dim: String,
    /** Grids: "x" (across) or "y" (up). */
    val axis: String = "x",
    /** Spectrums and grids: flip the answer, when the question's left pole is the spectrum's right. */
    val reverse: Boolean = false,
    /** Choice questions: the position each choice stands for. */
    val values: Map<String, Int> = emptyMap(),
    /** Choice questions: the position when the question was answered but none of [values] was picked. */
    val others: Int? = null,
    val weight: Double = 1.0,
)

/** The person's own changes to a spectrum: where they put the dot, or that it sounds right. */
@Serializable
data class LensEdit(val dim: String, val day: Long, val usual: Int? = null, val confirmed: Boolean = false)

enum class Sureness(val label: String) { EARLY("Early guess"), SHAPING("Taking shape"), FIRM("Firm") }

/** The current reading of one spectrum. */
data class Estimate(
    val dim: Dim,
    val usual: Int,
    val low: Int,
    val high: Int,
    /** Clues of its own. Ones passed on from related profiles are in [borrowed]. */
    val clues: Int,
    val sure: Sureness,
    /** The last few clues, oldest first: true if each agrees with the dot. */
    val recent: List<Boolean>,
    val setByYou: Boolean,
    val borrowed: Int = 0,
) {
    val agreeing: Int get() = recent.count { it }

    /** Words for where the dot sits. */
    fun phrase(): String = ProfileLogic.spectrumPhrase(dim.left, dim.right, usual)
}

object Lenses {
    const val HALF_LIFE_DAYS = 120.0
    const val AGREE_WITHIN = 25
    const val RECENT = 10
    private const val YOU_WEIGHT = 5.0

    /** The middle of a spectrum: where a note puts someone when they say a line from their profile didn't fit it. */
    const val NO_LEAN = 50

    private fun d(id: String, lens: Lens, left: String, right: String, name: String? = null, letters: Pair<Char, Char>? = null, role: PersonRole? = null, giving: Boolean = false) =
        Dim(id, lens, left, right, name, letters, role, giving)

    private val roles = listOf(PersonRole.PARTNER to "partner", PersonRole.FAMILY to "family", PersonRole.FRIEND to "friend")

    /** Lenses that can read differently with a partner, family, friends or at work. */
    val splitLenses = setOf(Lens.DISC, Lens.COMMUNICATION, Lens.CONFLICT)

    /** The groups a split lens can differ by. */
    val groups = listOf(PersonRole.PARTNER, PersonRole.FAMILY, PersonRole.FRIEND, PersonRole.WORK)

    /** A group's own dot shows once it has this many clues of its own. */
    const val GROUP_MIN_CLUES = 2

    fun withWhom(role: PersonRole): String = when (role) {
        PersonRole.PARTNER -> "With a partner"
        PersonRole.FAMILY -> "With family"
        PersonRole.FRIEND -> "With friends"
        PersonRole.WORK -> "At work"
        PersonRole.SELF -> "On your own"
    }

    fun groupKey(role: PersonRole): String = role.name.lowercase()

    /** An overall spectrum plus one per group. Questions link to "$id" or "$id.partner", "$id.work" and so on. */
    private fun MutableList<Dim>.split(id: String, lens: Lens, left: String, right: String, name: String? = null) {
        add(Dim(id, lens, left, right, name))
        for (r in groups) add(Dim("$id.${groupKey(r)}", lens, left, right, withWhom(r), role = r, base = id))
    }

    /** The strongest themes right now, highest first. */
    fun topStrengths(estimates: Map<String, Estimate>, n: Int = 3): List<Estimate> =
        dimsOf(Lens.STRENGTHS).mapNotNull { estimates[it.id] }
            .sortedByDescending { it.usual }.take(n)

    private val loveKinds = listOf("time" to "Time together", "words" to "Kind words", "acts" to "Help and small acts", "touch" to "Touch", "gifts" to "Little gifts")

    val dims: List<Dim> = buildList {
        add(d("type.ie", Lens.TYPE, "Inward (I)", "Outward (E)", letters = 'I' to 'E'))
        add(d("type.sn", Lens.TYPE, "Details (S)", "Big picture (N)", letters = 'S' to 'N'))
        add(d("type.tf", Lens.TYPE, "Head (T)", "Heart (F)", letters = 'T' to 'F'))
        add(d("type.jp", Lens.TYPE, "Planned (J)", "Go with it (P)", letters = 'J' to 'P'))
        add(d("b5.open", Lens.BIG_FIVE, "Likes the familiar", "Likes the new", "Openness"))
        add(d("b5.consc", Lens.BIG_FIVE, "Go with the flow", "Organised and steady", "Conscientiousness"))
        add(d("b5.extra", Lens.BIG_FIVE, "Quiet and reserved", "Outgoing", "Extraversion"))
        add(d("b5.agree", Lens.BIG_FIVE, "Direct and challenging", "Warm and easy-going", "Agreeableness"))
        add(d("b5.sens", Lens.BIG_FIVE, "Even and steady", "Feels things strongly", "Emotional sensitivity"))
        for ((role, key) in roles) {
            val who = ProfileLogic.roleCategory(role)
            add(d("att.worry.$key", Lens.ATTACHMENT, "Rarely worry about the bond", "Often worry about the bond", "$who: worry", role = role))
            add(d("att.distance.$key", Lens.ATTACHMENT, "Easy with closeness", "Wants space", "$who: space", role = role))
        }
        split("disc.pace", Lens.DISC, "Steady and reserved", "Bold and fast")
        split("disc.focus", Lens.DISC, "Tasks and results", "People and feelings")
        split("conf.timing", Lens.CONFLICT, "Step back first", "Sort it out now")
        split("conf.aim", Lens.CONFLICT, "Be understood", "Find a fix")
        for ((key, name) in loveKinds) add(d("love.$key", Lens.LOVE, "Matters a little", "Matters a lot", name))
        for ((key, name) in loveKinds) add(d("love.give.$key", Lens.LOVE, "Rarely", "Often", name, giving = true))
        add(d("feel.express", Lens.FEELINGS, "Hold it in", "Let it show"))
        add(d("feel.reappraise", Lens.FEELINGS, "Stuck on it", "Rethink it"))
        add(d("kind.kind", Lens.SELF_KINDNESS, "Harsh with yourself", "Kind to yourself"))
        add(d("kind.common", Lens.SELF_KINDNESS, "\"It's just me\"", "\"Everyone goes through this\""))
        add(d("kind.mindful", Lens.SELF_KINDNESS, "Swept up in it", "Notice it"))
        add(d("val.care", Lens.VALUES, "Less important", "More important", "Caring for close ones"))
        add(d("val.independence", Lens.VALUES, "Less important", "More important", "Independence"))
        add(d("val.fairness", Lens.VALUES, "Less important", "More important", "Fairness for all"))
        add(d("val.learning", Lens.VALUES, "Less important", "More important", "Learning new things"))
        add(d("val.security", Lens.VALUES, "Less important", "More important", "Safety and stability"))
        add(d("val.fitting", Lens.VALUES, "Less important", "More important", "Fitting in"))
        add(d("val.tradition", Lens.VALUES, "Less important", "More important", "Tradition"))
        add(d("val.achievement", Lens.VALUES, "Less important", "More important", "Achievement"))
        add(d("val.enjoyment", Lens.VALUES, "Less important", "More important", "Enjoyment"))
        add(d("val.status", Lens.VALUES, "Less important", "More important", "Status and control"))
        for (t in StrengthsFinder.themes) add(d(StrengthsFinder.dimId(t.key), Lens.STRENGTHS, "Less like me", "Very like me", t.name))
        for (sc in Hogan.scales) add(d(Hogan.dimId(sc.key), sc.inventory.lens, sc.left, sc.right, sc.name))
        add(d("sens.level", Lens.SENSORY, "Barely notice", "Feel it strongly"))
        split("comm.direct", Lens.COMMUNICATION, "Hint and soften", "Say it plainly")
        add(d("comm.detail", Lens.COMMUNICATION, "Short version", "Whole story"))
        add(d("comm.reading", Lens.COMMUNICATION, "Read between the lines", "Like it spelled out"))
        add(d("comm.think", Lens.COMMUNICATION, "Think first, then talk", "Think out loud"))
        split("comm.listen", Lens.COMMUNICATION, "Listen and comfort", "Help fix it")
        add(d("comm.channel", Lens.COMMUNICATION, "By message", "Face to face or a call"))
        add(d("learn.doing", Lens.LEARNING, "Read or watch first", "Jump in and try"))
        add(d("learn.input", Lens.LEARNING, "Words", "Pictures and diagrams"))
        add(d("learn.structure", Lens.LEARNING, "Step by step", "Big picture first"))
        add(d("learn.social", Lens.LEARNING, "On my own", "With other people"))
        add(d("learn.mistakes", Lens.LEARNING, "Get it right in private", "Fine to get it wrong"))
    }

    val byId: Map<String, Dim> = dims.associateBy { it.id }

    /** The spectrums a lens link feeds: itself, and the overall one for a group's spectrum. */
    fun targets(dimId: String): List<String> = listOfNotNull(dimId, byId[dimId]?.base)

    /** The group readings of an overall spectrum. */
    fun groupDims(base: String): List<Dim> = dims.filter { it.base == base }

    /** Group readings that have enough clues of their own to show as a separate dot. */
    fun shownGroups(base: String, estimates: Map<String, Estimate>): List<Estimate> =
        groupDims(base).mapNotNull { estimates[it.id] }.filter { it.clues >= GROUP_MIN_CLUES || it.setByYou }

    fun dimsOf(lens: Lens): List<Dim> = dims.filter { it.lens == lens }

    // ---- Clues ----------------------------------------------------------------------------

    /**
     * Every clue the app has, from answers, prompts, check-ins and tools, plus the lighter ones that
     * answers pass on to related profiles. Rejected clues are left out.
     */
    fun clues(state: JournalState, library: Map<String, LibraryItem>): List<Clue> {
        val own = ownClues(state, library)
        if (!state.settings.answersTravel) return own
        return own + Connections.travelling(own, state).filter { it.id !in state.profile.rejectedClues }
    }

    /** The clues each profile got directly, without the ones passed on from related profiles. */
    fun ownClues(state: JournalState, library: Map<String, LibraryItem>): List<Clue> {
        val rejected = state.profile.rejectedClues
        return (
            questionClues(state, library) + promptClues(state, library) + behaviourClues(state) + Hogan.clues(state) +
                StrengthsFinder.clues(state) + Connections.settledClues(state)
            ).filter { it.id !in rejected && it.dim in byId }
    }

    private fun questionClues(state: JournalState, library: Map<String, LibraryItem>): List<Clue> =
        (state.profile.answerHistory + state.profile.answers).flatMap { a ->
            val item = library[a.questionId] ?: return@flatMap emptyList()
            val label = item.title ?: item.text.trimEnd('…', '.', ' ')
            item.lenses.flatMap { link ->
                answerValues(item, link, a.choices, a.usual, a.y).flatMap { (v, w, picked) -> targets(link.dim).map { dim ->
                    Clue(
                        id = "q:${item.id}:${a.day}:$dim" + (picked?.let { ":$it" } ?: ""),
                        dim = dim,
                        value = v,
                        day = a.day,
                        source = ClueSource.QUESTION,
                        text = describe(item, label, a, picked),
                        weight = w,
                        origin = "q:${item.id}:${a.day}",
                    )
                } }
            }
        }

    private fun describe(item: LibraryItem, label: String, a: ProfileAnswer, picked: String?): String = when {
        item.format == Format.SPECTRUM && a.usual != null && item.choices.size >= 2 ->
            "$label: usually ${ProfileLogic.spectrumPhrase(item.choices[0], item.choices[1], a.usual)}"
        item.format == Format.GRID && a.usual != null && a.y != null && item.choices.size >= 4 ->
            "$label: ${ProfileLogic.spectrumPhrase(item.choices[0], item.choices[1], a.usual)}, and ${ProfileLogic.spectrumPhrase(item.choices[2], item.choices[3], a.y)}"
        picked != null -> "${item.text} You picked \"$picked\"."
        else -> "${item.text} You picked \"${a.choices.joinToString(", ")}\"."
    }

    /** Positions a single answer gives for one link, with weights. The third value is the choice it came from. */
    fun answerValues(item: LibraryItem, link: LensLink, choices: List<String>, usual: Int?, y: Int?): List<Triple<Int, Double, String?>> {
        val raw = when {
            item.format == Format.GRID && link.axis == "y" -> y
            item.format == Format.SPECTRUM || item.format == Format.GRID -> usual
            else -> null
        }
        if (raw != null) return listOf(Triple(if (link.reverse) 100 - raw else raw, link.weight, null))
        val hits = choices.mapNotNull { c -> link.values[c]?.let { Triple(it, link.weight, c) } }
        if (hits.isNotEmpty()) return hits
        if (link.others != null && choices.isNotEmpty()) return listOf(Triple(link.others, link.weight * 0.5, null))
        return emptyList()
    }

    private fun promptClues(state: JournalState, library: Map<String, LibraryItem>): List<Clue> =
        state.entries.filter { it.choice != null }.flatMap { e ->
            val item = library[e.promptId] ?: return@flatMap emptyList()
            item.lenses.flatMap { link ->
                answerValues(item, link, listOf(e.choice!!), null, null).flatMap { (v, w, _) -> targets(link.dim).map { dim ->
                    Clue("p:${e.id}:$dim", dim, v, e.day, ClueSource.PROMPT, "${item.text} You picked \"${e.choice}\".", w, origin = "p:${e.id}")
                } }
            }
        }

    private fun monthKey(day: Long): String = LocalDate.ofEpochDay(day).let { "%d-%02d".format(it.year, it.monthValue) }
    private fun monthName(day: Long): String = LocalDate.ofEpochDay(day).month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)

    /** Simple monthly patterns in check-ins, journal answers and tools. At most one clue per rule each month. */
    private fun behaviourClues(state: JournalState): List<Clue> {
        val out = mutableListOf<Clue>()
        state.feelings.groupBy { monthKey(it.day) }.forEach { (m, checks) ->
            val lastDay = checks.maxOf { it.day }
            val month = monthName(lastDay)
            val alone = checks.filter { "Time alone" in it.tags }
            val social = checks.filter { "Social time" in it.tags }
            if (alone.size >= 2 && social.size >= 2) {
                val diff = social.map { it.pleasant }.average() - alone.map { it.pleasant }.average()
                if (abs(diff) >= 25) {
                    val v = if (diff > 0) 68 else 30
                    val text = if (diff > 0) "In $month, check-ins after social time felt better than after time alone." else "In $month, check-ins after time alone felt better than after social time."
                    out += Clue("b:social:$m:type.ie", "type.ie", v, lastDay, ClueSource.CHECK_IN, text, 0.7, origin = "b:social:$m")
                    out += Clue("b:social:$m:b5.extra", "b5.extra", v, lastDay, ClueSource.CHECK_IN, text, 0.7, origin = "b:social:$m")
                }
            }
            val noisy = checks.filter { "Noise or crowds" in it.tags }
            if (noisy.size >= 2) {
                val hard = noisy.count { it.pleasant < 0 }
                val v = if (hard * 3 >= noisy.size * 2) 78 else if (hard * 3 <= noisy.size) 35 else null
                if (v != null) out += Clue("b:noise:$m:sens.level", "sens.level", v, lastDay, ClueSource.CHECK_IN, "In $month, $hard of ${noisy.size} check-ins tagged noise or crowds felt unpleasant.")
            }
            val rated = checks.mapNotNull { it.intensity }
            if (rated.size >= 5) {
                val avg = rated.average()
                val v = when { avg >= 7 -> 72; avg <= 4 -> 32; else -> null }
                if (v != null) out += Clue("b:intensity:$m:b5.sens", "b5.sens", v, lastDay, ClueSource.CHECK_IN, "In $month, feelings you rated averaged ${"%.1f".format(java.util.Locale.ROOT, avg)} out of 10 in strength.", 0.7)
            }
        }
        state.entries.groupBy { monthKey(it.day) }.forEach { (m, es) ->
            val lastDay = es.maxOf { it.day }
            val month = monthName(lastDay)
            val tagged = es.filter { it.tags != null }
            if (tagged.size >= 3) {
                val harsh = tagged.count { "self-criticism" in it.tags!!.themes || "self-blame" in it.tags.traps }
                val share = harsh.toDouble() / tagged.size
                val v = (60 - share * 80).roundToInt().coerceIn(10, 70)
                out += Clue("b:selftalk:$m:kind.kind", "kind.kind", v, lastDay, ClueSource.JOURNAL, "In $month, $harsh of ${tagged.size} journal answers had harsh self-talk.", 0.6)
            }
            val partner = es.filter { it.personRole == PersonRole.PARTNER && it.tags?.tone != null }
            if (partner.size >= 3) {
                val warm = partner.count { it.tags!!.tone == Tone.WARM }
                val tense = partner.count { it.tags!!.tone == Tone.TENSE }
                if (warm * 2 > partner.size) out += Clue("b:partner:$m:att.worry.partner", "att.worry.partner", 30, lastDay, ClueSource.JOURNAL, "In $month, most answers about your partner were warm.", 0.5)
                else if (tense * 2 > partner.size) out += Clue("b:partner:$m:att.worry.partner", "att.worry.partner", 65, lastDay, ClueSource.JOURNAL, "In $month, most answers about your partner were tense.", 0.5)
            }
        }
        state.noteReadings.filter { !it.off }.groupBy { monthKey(it.day) }.forEach { (m, ns) ->
            if (ns.size < 3) return@forEach
            val lastDay = ns.maxOf { it.day }
            val harsh = ns.count { "self-criticism" in it.tags.themes || "self-blame" in it.tags.traps }
            val v = (60 - harsh.toDouble() / ns.size * 80).roundToInt().coerceIn(10, 70)
            out += Clue("b:notetalk:$m:kind.kind", "kind.kind", v, lastDay, ClueSource.JOURNAL, "In ${monthName(lastDay)}, $harsh of ${ns.size} journal notes had harsh self-talk.", 0.6)
        }
        // Beside a note, the person can say whether a line from a profile fitted what happened.
        state.noteReadings.filter { !it.off }.forEach { r ->
            r.fits.forEach { (dim, value) ->
                val on = LocalDate.ofEpochDay(r.day).let { "${it.dayOfMonth} ${monthName(r.day)}" }
                val text = "You said this ${if (value == NO_LEAN) "didn't fit" else "fitted"} your journal note on $on."
                targets(dim).forEach { out += Clue("n:${r.id}:$it", it, value, r.day, ClueSource.JOURNAL, text, 0.8, origin = "n:${r.id}") }
            }
        }
        state.thoughtRecords.groupBy { monthKey(it.day) }.forEach { (m, rs) ->
            val eased = rs.count { it.before != null && it.after != null && it.after < it.before }
            if (eased >= 2) {
                val lastDay = rs.maxOf { it.day }
                out += Clue("b:rethink:$m:feel.reappraise", "feel.reappraise", 72, lastDay, ClueSource.TOOL, "In ${monthName(lastDay)}, writing a fairer thought eased the feeling $eased times.", 0.8)
            }
        }
        return out
    }

    // ---- Estimates ------------------------------------------------------------------------

    /** The reading of one spectrum, using clues up to [asOf]. Null if there are none yet. */
    fun estimate(dim: Dim, clues: List<Clue>, edits: List<LensEdit>, asOf: Long): Estimate? {
        val mine = clues.filter { it.dim == dim.id && it.day <= asOf }.sortedBy { it.day }
        val myEdits = edits.filter { it.dim == dim.id && it.day <= asOf }
        val set = myEdits.filter { it.usual != null }.maxByOrNull { it.day }
        // Where you put the dot sums up everything before it, so it lands where you put it. Newer clues move it from there.
        val counted = if (set == null) mine else mine.filter { it.day > set.day }
        val points = counted.map { Triple(it.value.toDouble(), it.weight, it.day) } +
            listOfNotNull(set?.let { Triple(it.usual!!.toDouble(), YOU_WEIGHT, it.day) })
        if (points.isEmpty()) return null
        val weights = points.map { (_, w, day) -> w * 0.5.pow((asOf - day) / HALF_LIFE_DAYS) }
        val total = weights.sum()
        val mean = points.indices.sumOf { points[it].first * weights[it] } / total
        // Clues passed on from related profiles nudge the dot, but only a profile's own clues say how sure it is.
        val own = mine.filterNot { it.travelled }
        val borrowed = mine.size - own.size
        val sd = sqrt(points.indices.sumOf { (points[it].first - mean).pow(2) * weights[it] } / total)
        val usual = mean.roundToInt().coerceIn(0, 100)
        val recent = own.takeLast(RECENT).map { abs(it.value - usual) <= AGREE_WITHIN }
        val confirmed = myEdits.filter { it.confirmed || it.usual != null }.maxByOrNull { it.day }
        // A confirmation holds until most of the clues since then pull the other way.
        val since = confirmed?.let { c -> own.filter { it.day > c.day } }.orEmpty()
        val confirmHolds = confirmed != null && !(since.size >= 3 && since.count { abs(it.value - usual) > AGREE_WITHIN } * 4 >= since.size * 3)
        // A report you entered counts as a solid start.
        val fromReport = own.any { it.source == ClueSource.ASSESSMENT || it.source == ClueSource.STRENGTHS_REPORT }
        // Three borrowed clues back a reading up as much as one of its own.
        val backing = own.size + borrowed / 3
        val sure = when {
            confirmHolds -> Sureness.FIRM
            fromReport && own.size < 4 -> Sureness.SHAPING
            own.isEmpty() || backing < 4 -> Sureness.EARLY
            own.size >= 4 && backing >= 6 && recent.count { it } * 10 >= recent.size * 8 -> Sureness.FIRM
            else -> Sureness.SHAPING
        }
        val spread = sd.roundToInt().coerceAtMost(35)
        return Estimate(dim, usual, (usual - spread).coerceAtLeast(0), (usual + spread).coerceAtMost(100), own.size, sure, recent, set != null, borrowed)
    }

    fun estimates(state: JournalState, library: Map<String, LibraryItem>, asOf: Long): Map<String, Estimate> {
        val byDim = clues(state, library).groupBy { it.dim }
        return dims.mapNotNull { d -> estimate(d, byDim[d.id].orEmpty(), state.profile.lensEdits, asOf)?.let { d.id to it } }.toMap()
    }

    /** Myers-Briggs style letters: a letter where the lean is clear enough, "?" where it isn't. */
    fun typeLetters(estimates: Map<String, Estimate>): String =
        dimsOf(Lens.TYPE).joinToString("") { d ->
            val e = estimates[d.id]
            val (l, r) = d.letters!!
            when {
                e == null || e.sure == Sureness.EARLY || abs(e.usual - 50) < 8 -> "?"
                e.usual < 50 -> "$l"
                else -> "$r"
            }
        }

    /** The four DISC styles: where each sits on pace (up = bold) and focus (right = people). */
    enum class DiscStyle(val letter: Char, val title: String, val line: String) {
        D('D', "Dominance", "Bold and focused on results"),
        I('I', "Influence", "Bold and focused on people"),
        S('S', "Steadiness", "Steady and focused on people"),
        C('C', "Conscientiousness", "Steady and focused on getting it right"),
    }

    /**
     * The closest DISC style overall, or for one group of people when [role] is given. Null while
     * either spectrum is an early guess, has too few clues for that group, or sits near the middle.
     */
    fun discStyle(estimates: Map<String, Estimate>, role: PersonRole? = null): DiscStyle? {
        val suffix = role?.let { "." + groupKey(it) } ?: ""
        fun ok(e: Estimate?) = e?.takeIf { if (role == null) it.sure != Sureness.EARLY || it.setByYou else it.clues >= GROUP_MIN_CLUES || it.setByYou }
        val pace = ok(estimates["disc.pace$suffix"]) ?: return null
        val focus = ok(estimates["disc.focus$suffix"]) ?: return null
        if (abs(pace.usual - 50) < 8 || abs(focus.usual - 50) < 8) return null
        val bold = pace.usual > 50
        val people = focus.usual > 50
        return when {
            bold && !people -> DiscStyle.D
            bold && people -> DiscStyle.I
            !bold && people -> DiscStyle.S
            else -> DiscStyle.C
        }
    }

    /** Where a spectrum sat at the end of each of the last [months] months, oldest first. Null where nothing was known yet. */
    fun history(dim: Dim, state: JournalState, library: Map<String, LibraryItem>, today: Long, months: Int = 6): List<Pair<Long, Int?>> =
        history(dim, clues(state, library), state.profile.lensEdits, today, months)

    /** As above, with [clues] already gathered: gathering them again for every spectrum is slow. */
    fun history(dim: Dim, clues: List<Clue>, edits: List<LensEdit>, today: Long, months: Int = 6): List<Pair<Long, Int?>> {
        val start = LocalDate.ofEpochDay(today).withDayOfMonth(1)
        return (months - 1 downTo 0).map { back ->
            val monthStart = start.minusMonths(back.toLong())
            val end = if (back == 0) today else monthStart.plusMonths(1).minusDays(1).toEpochDay()
            end to estimate(dim, clues, edits, end)?.usual
        }
    }

    /** Where a spectrum sat at the end of each of the last [weeks] weeks, oldest first, for profiles too new for months. */
    fun weekly(dim: Dim, clues: List<Clue>, edits: List<LensEdit>, today: Long, weeks: Int = 8): List<Pair<Long, Int?>> =
        (weeks - 1 downTo 0).map { back -> (today - 7L * back).let { it to estimate(dim, clues, edits, it)?.usual } }

    /** How far a spectrum has to move, out of 100, before it counts as having moved. */
    const val MOVE_MIN = 10

    /** A spectrum's dot now against where it sat before. */
    data class Move(val dim: Dim, val then: Int, val now: Int, val since: Long, val fromStart: Boolean) {
        val diff: Int get() = now - then
        val moved: Boolean get() = abs(diff) >= MOVE_MIN

        fun line(): String {
            val toward = Wording.midSentence(if (diff < 0) dim.left else dim.right)
            val date = LocalDate.ofEpochDay(since).let { "${it.dayOfMonth} ${it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}" }
            return if (fromStart) "Further toward $toward than when it first took shape ($date)." else "Further toward $toward than three months ago."
        }
    }

    /**
     * Where a spectrum sat before: three months ago if it was known by then, otherwise its first
     * real reading (once it had three clues of its own), as long as that is at least a week old.
     * New profiles can show movement this way without waiting months.
     */
    fun move(dim: Dim, clues: List<Clue>, edits: List<LensEdit>, today: Long): Move? {
        val now = estimate(dim, clues, edits, today) ?: return null
        val old = estimate(dim, clues, edits, today - 90)
        if (old != null && old.clues >= 3) return Move(dim, old.usual, now.usual, today - 90, fromStart = false)
        val own = clues.filter { it.dim == dim.id && !it.travelled && it.day <= today }.sortedBy { it.day }
        val third = own.getOrNull(2)?.day ?: return null
        if (today - third < 7) return null
        val first = estimate(dim, clues, edits, third) ?: return null
        return Move(dim, first.usual, now.usual, third, fromStart = true)
    }

    /** Spectrums in profiles that are switched on that have moved, biggest move first. */
    fun moves(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Move> {
        val all = clues(state, library)
        val byDim = all.groupBy { it.dim }
        return dims.filter { it.lens !in state.profile.lensesOff && it.base == null }
            .mapNotNull { d -> move(d, byDim[d.id].orEmpty(), state.profile.lensEdits, today)?.takeIf { it.moved } }
            .sortedByDescending { abs(it.diff) }
    }

    /** A plain line if a spectrum has moved since three months ago or since its first reading, else null. */
    fun shift(dim: Dim, state: JournalState, library: Map<String, LibraryItem>, today: Long): String? =
        shift(dim, clues(state, library), state.profile.lensEdits, today)

    fun shift(dim: Dim, clues: List<Clue>, edits: List<LensEdit>, today: Long): String? =
        move(dim, clues, edits, today)?.takeIf { it.moved }?.line()

    /** Clues that came from one question answer, for "this answer added clues". */
    fun cluesFromAnswer(state: JournalState, library: Map<String, LibraryItem>, questionId: String, day: Long): List<Clue> {
        val mine = clues(state, library).filter { it.id.startsWith("q:$questionId:$day:") }
        // A group answer also feeds the overall spectrum; list it once, under the group.
        val groupBases = mine.mapNotNull { byId[it.dim]?.base }.toSet()
        return mine.filterNot { it.dim in groupBases }
    }

    /** The lighter clues one question answer passed on to related profiles. */
    fun passedOnFromAnswer(state: JournalState, library: Map<String, LibraryItem>, questionId: String, day: Long): List<Clue> =
        clues(state, library).filter { it.travelled && it.origin == "q:$questionId:$day" }

    /** Spectrums with the fewest clues first, for choosing the next quick question. */
    fun needScores(state: JournalState, library: Map<String, LibraryItem>): Map<String, Int> {
        val counts = ownClues(state, library).groupingBy { it.dim }.eachCount()
        val hidden = state.profile.lensesOff
        // Group readings are optional extras; questions about them still count towards the overall spectrum.
        return dims.filter { it.lens !in hidden && it.base == null }.associate { it.id to (counts[it.id] ?: 0) }
    }

    // ---- Edits ----------------------------------------------------------------------------

    fun confirm(state: JournalState, dimId: String, today: Long): JournalState =
        edit(state, LensEdit(dimId, today, confirmed = true))

    fun setUsual(state: JournalState, dimId: String, usual: Int, today: Long): JournalState =
        edit(state, LensEdit(dimId, today, usual = usual.coerceIn(0, 100)))

    /** Forgets your own setting and confirmation, so the clues alone decide. */
    fun resetDim(state: JournalState, dimId: String): JournalState =
        state.copy(profile = state.profile.copy(lensEdits = state.profile.lensEdits.filterNot { it.dim == dimId }))

    private fun edit(state: JournalState, e: LensEdit): JournalState =
        state.copy(profile = state.profile.copy(lensEdits = state.profile.lensEdits.filterNot { it.dim == e.dim && it.day == e.day && it.confirmed == e.confirmed } + e))

    fun rejectClue(state: JournalState, clueId: String): JournalState =
        state.copy(profile = state.profile.copy(rejectedClues = state.profile.rejectedClues + clueId))

    fun restoreClue(state: JournalState, clueId: String): JournalState =
        state.copy(profile = state.profile.copy(rejectedClues = state.profile.rejectedClues - clueId))

    fun setLensOff(state: JournalState, lens: Lens, off: Boolean): JournalState =
        state.copy(profile = state.profile.copy(lensesOff = if (off) state.profile.lensesOff + lens else state.profile.lensesOff - lens))
}
