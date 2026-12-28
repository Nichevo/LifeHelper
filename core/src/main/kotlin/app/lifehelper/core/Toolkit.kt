package app.lifehelper.core

/**
 * How each tool has gone for the person, which one suits how they feel now, and what goes well
 * after it. All of it is rules over what's already saved.
 */
object Toolkit {
    const val UNPACK = "tool:unpack"
    const val THOUGHT = "tool:thought"
    const val WORRY = "tool:worry"
    const val CARDS = "tool:cards"
    const val PARTNER = "tool:partner"
    const val EAT = "tool:eat"

    /** One time a tool was used. [helped] is 1 (not at all) to 5 (a lot), or null if they didn't say. */
    data class Time(val day: Long, val at: Long, val helped: Int?)

    /** Every time one tool was used, newest first, and never empty. */
    data class Record(val times: List<Time>) {
        val last: Time get() = times.first()

        /** How much it helps on average, 1 to 5, or null while nobody has said. */
        val helped: Double? = average(times)
    }

    private fun average(times: List<Time>): Double? = times.mapNotNull { it.helped }.takeIf { it.isNotEmpty() }?.average()

    /** At or below this, a tool isn't helping them, so nothing offers it. */
    private const val UNHELPFUL = 2.0

    /** What's known about each tool that has been used, by its id. */
    fun records(state: JournalState): Map<String, Record> {
        val skills = state.practiceLogs.map { it.practiceId to Time(it.day, it.createdAt, it.helped) }
        val unpacks = state.unpacks.map { UNPACK to Time(it.day, it.createdAt, wentAs(it.howItWent)) }
        val thoughts = state.thoughtRecords.map { THOUGHT to Time(it.day, it.createdAt, eased(it.before, it.after)) }
        val urges = state.eatUrges.filter { it.outcome != null }.map { EAT to Time(it.day, it.createdAt, EatingUrges.helped(it)) }
        return (skills + unpacks + thoughts + urges).groupBy({ it.first }, { it.second }).mapValues { (_, t) -> Record(t.sortedByDescending { it.at }) }
    }

    private fun wentAs(how: String?): Int? = when (how) { "better" -> 5; "same" -> 2; "harder" -> 1; else -> null }

    /** A thought record helped as much as the feeling came down: by 4 or more of 10 is a lot. */
    private fun eased(before: Int?, after: Int?): Int? = if (before == null || after == null) null else (1 + before - after).coerceIn(1, 5)

    fun verdict(helped: Int): String = when {
        helped >= 5 -> "It helped a lot."
        helped == 4 -> "It helped."
        helped == 3 -> "It helped a bit."
        else -> "It didn't help much."
    }

    // ---- For how you feel now ----

    enum class Basis {
        /** Went best of the tools tried on days that felt like this. */
        BEST,

        /** The only one tried on days like this, and it helped. */
        HELPED,

        /** Nothing to go on yet, but it's made for this feeling. */
        MADE_FOR,
    }

    /** One tool to try now, because of today's latest check-in. */
    data class Offer(val id: String, val check: FeelingCheck, val basis: Basis)

    /**
     * A tool for how today's latest check-in felt. Ones that helped on other days with a check-in in
     * the same part of the grid go first, then one made for that feeling. Null without a check-in
     * today, and for a good feeling with nothing to do about it.
     */
    fun offer(state: JournalState, library: Map<String, LibraryItem>, today: Long): Offer? {
        val check = Feelings.latestToday(state, today) ?: return null
        val records = records(state)
        val alike = state.feelings.filter { it.day < today && it.quadrant == check.quadrant }.map { it.day }.toSet()
        // One they've just used has had its turn.
        fun free(id: String) = (id in library || id == UNPACK) && (records[id]?.last?.at ?: 0L) < check.createdAt
        val tried = records.mapNotNull { (id, r) ->
            val then = r.times.filter { it.day in alike && it.helped != null }
            if (then.size < 2) null else Triple(id, average(then)!!, then.size)
        }.sortedWith(compareByDescending<Triple<String, Double, Int>> { it.second }.thenByDescending { it.third })
        tried.firstOrNull { (id, helped, _) -> helped >= 3.5 && free(id) }?.let { (id, helped, _) ->
            return Offer(id, check, if (tried.size > 1 && tried.first().first == id && tried[1].second < helped) Basis.BEST else Basis.HELPED)
        }
        val word = Feelings.find(check.word)
        val made = when {
            word != null -> JournalPage.feelingSkill[JournalPage.tagOf(word)]
            check.quadrant == Quadrant.WOUND_UP -> "slow-breathing"
            check.quadrant == Quadrant.LOW -> "one-small-thing"
            else -> null
        }
        return listOfNotNull(made, UNPACK.takeIf { check.pleasant < 0 })
            .firstOrNull { free(it) && (records[it]?.helped ?: 5.0) > UNHELPFUL }?.let { Offer(it, check, Basis.MADE_FOR) }
    }

    // ---- What goes well after ----

    private val next = mapOf(
        "arrival-pause" to listOf("appreciation-note", CARDS),
        "slow-breathing" to listOf(UNPACK, "one-small-thing"),
        "sensory-break" to listOf("clear-meaning", "control-circle"),
        "time-out" to listOf("repair-script", UNPACK),
        "tipp" to listOf("five-senses", UNPACK),
        "five-senses" to listOf("slow-breathing", UNPACK),
        "wind-down" to listOf("leaves-on-stream", "worry-window"),
        UNPACK to listOf("clear-meaning", "slow-breathing"),
        THOUGHT to listOf("self-compassion-break", "clear-meaning"),
        WORRY to listOf("control-circle", "plan-b"),
        "control-circle" to listOf("plan-b", "one-small-thing"),
        "thought-check" to listOf("clear-meaning", "self-compassion-break"),
        "self-compassion-break" to listOf("one-small-thing", "leaves-on-stream"),
        "worry-window" to listOf("control-circle", "leaves-on-stream"),
        "leaves-on-stream" to listOf("thought-check", "values-action"),
        "plan-b" to listOf("slow-breathing", "control-circle"),
        "values-action" to listOf("appreciation-note", "one-small-thing"),
        "one-small-thing" to listOf("values-action", "appreciation-note"),
        "soft-startup" to listOf("clear-meaning", "time-out"),
        "clear-meaning" to listOf("soft-startup", "repair-script"),
        "dear-man" to listOf("broken-record", "soft-startup"),
        "appreciation-note" to listOf(CARDS, "arrival-pause"),
        "repair-script" to listOf("appreciation-note", "clear-meaning"),
        "broken-record" to listOf("dear-man", "self-compassion-break"),
        CARDS to listOf(PARTNER, "appreciation-note"),
        PARTNER to listOf(CARDS, "appreciation-note"),
        EAT to listOf(UNPACK, "self-compassion-break"),
    )

    /** Up to two tools that go well after this one, leaving out any that haven't helped them. An idea leads to skills built on it. */
    fun after(id: String, state: JournalState, library: Map<String, LibraryItem>): List<String> {
        val records = records(state)
        val idea = library[id]?.takeIf { it.type == ItemType.LEARN }
        val ideas = if (idea == null) next[id].orEmpty() else {
            val skills = library.values.filter { it.type == ItemType.PRACTICE }
            (skills.filter { it.approach == idea.approach } + skills.filter { it.track == idea.track }).map { it.id }.distinct()
        }
        return ideas.filter { (it in library || it.startsWith("tool:")) && (records[it]?.helped ?: 5.0) > UNHELPFUL }.take(2)
    }
}
