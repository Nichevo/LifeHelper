package app.lifehelper.core

import java.time.LocalDate
import kotlin.math.abs

/**
 * "You with them": what the profiles say about how you are with one person or group, set against
 * how you are with everyone else. Answers are about a group (a partner, family, friends or work), so
 * two people in the same group share these lines; the topics and months are their own.
 */
object WithThem {
    /** [early] while it rests on a single answer. */
    data class Line(val title: String, val text: String, val early: Boolean = false)

    data class View(
        val title: String,
        val role: PersonRole?,
        val lines: List<Line>,
        /** What comes up most with them, and what helped around then. */
        val topic: String?,
        val helped: String?,
        val worries: List<String>,
        /** The first day of each of the last months, oldest first, with how moments with them felt. */
        val months: List<Pair<Long, Tone?>>,
        /** A question about this group that would fill in the least-known part. */
        val next: LibraryItem?,
    ) {
        val isEmpty: Boolean get() = lines.isEmpty() && topic == null && worries.isEmpty() && months.all { it.second == null }
    }

    private const val DIFFERENT = 15
    private const val MONTHS = 4

    /** A spectrum in words: how you differ with this group, and what finishes "You tend to …" when you don't. */
    private data class Words(val dim: String, val moreLeft: String, val moreRight: String, val left: String, val right: String)

    private val sections = listOf(
        "Pace and focus" to listOf(
            Words("disc.pace", "steadier and more reserved", "bolder and faster", "take it steady", "be bold and fast"),
            Words("disc.focus", "more focused on getting things done", "more focused on people", "focus on getting things done", "focus on people"),
        ),
        "How you talk" to listOf(
            Words("comm.direct", "more likely to hint", "more direct", "hint", "say it plainly"),
            Words("comm.listen", "quicker to listen and comfort", "quicker to offer a fix", "listen and comfort", "offer a fix"),
        ),
        "When you disagree" to listOf(
            Words("conf.timing", "more likely to step back first", "quicker to sort it out", "step back first", "sort it out quickly"),
            Words("conf.aim", "keener to be understood", "keener to find a fix", "want to be understood", "want a fix"),
        ),
    )

    fun of(state: JournalState, library: Map<String, LibraryItem>, node: ConnectionWeb.Node, today: Long): View? {
        if (node.kind != ConnectionWeb.Kind.PERSON) return null
        val signals = ConnectionWeb.signals(state, library).filter { it.day <= today }
        val mine = signals.filter { it.who?.id == node.id && it.source.moment }
        val role = state.profile.people.firstOrNull { ConnectionWeb.personId(it.name) == node.id }?.role
            ?: PersonRole.entries.firstOrNull { node.id == "role:${it.name.lowercase()}" }
            ?: mine.firstNotNullOfOrNull { it.who?.role }
        val clues = Lenses.ownClues(state, library).filter { it.day <= today }
        val lines = if (role == null) emptyList() else groupLines(role, clues, state, today)
        val lately = mine.filter { it.day > today - 60 }
        val top = lately.flatMap { it.themes }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 2 }
        return View(
            title = "You " + ConnectionWeb.place(node),
            role = role,
            lines = lines,
            topic = top?.let { (t, n) -> "${(Tagger.themeLabels[t] ?: t).replaceFirstChar { it.uppercase() }}, $n times in two months" },
            helped = top?.let { (t, _) -> helpedAround(state, library, lately.filter { t in it.themes }.map { it.day }) },
            worries = if (role == null) emptyList() else WorryMap.points(state)
                .filter { ConnectionWeb.roleOf(it.risk) == role && it.rating.worry >= 5 }.sortedByDescending { it.rating.worry }.take(2).map { it.risk.text },
            months = months(mine, today),
            next = role?.let { nextQuestion(state, library, it, clues, today) },
        )
    }

    private fun groupLines(role: PersonRole, clues: List<Clue>, state: JournalState, today: Long): List<Line> {
        val key = Lenses.groupKey(role)
        val edits = state.profile.lensEdits
        val off = state.profile.lensesOff
        fun known(id: String): Estimate? = Lenses.byId[id]?.takeIf { it.lens !in off }?.let { Lenses.estimate(it, clues, edits, today) }

        val out = mutableListOf<Line>()
        for ((title, words) in sections) {
            val differs = mutableListOf<String>()
            val same = mutableListOf<String>()
            var answers = 0
            for (w in words) {
                val here = known("${w.dim}.$key") ?: continue
                answers = maxOf(answers, here.clues)
                val theirs = clues.filter { it.dim == "${w.dim}.$key" }.map { it.origin }.toSet()
                val elsewhere = Lenses.estimate(Lenses.byId.getValue(w.dim), clues.filter { it.origin !in theirs }, edits, today)
                val diff = elsewhere?.let { here.usual - it.usual }
                when {
                    diff != null && abs(diff) >= DIFFERENT -> differs += if (diff < 0) w.moreLeft else w.moreRight
                    here.usual < 42 -> same += w.left
                    here.usual > 58 -> same += w.right
                }
            }
            if (answers == 0) continue
            val text = when {
                differs.isNotEmpty() -> "${Wording.join(differs).replaceFirstChar { it.uppercase() }} than you are elsewhere."
                same.isNotEmpty() -> "You tend to ${same.joinToString(", and to ")}."
                else -> "In between, with no strong lean."
            }
            out += Line(title, text, early = answers < 2)
        }

        val worry = known("att.worry.$key")
        val space = known("att.distance.$key")
        if (worry != null || space != null) {
            val worried = worry?.usual?.let { it > 58 } == true
            val spacious = space?.usual?.let { it > 58 } == true
            val text = when {
                worried && spacious -> "You can worry about the bond and still want space."
                worried -> "You can worry about the bond here."
                spacious -> "You like your own space here."
                worry != null && space != null && worry.usual < 42 && space.usual < 42 -> "Closeness feels easy and safe."
                space == null && worry!!.usual < 42 -> "You don't tend to worry about the bond here."
                worry == null && space!!.usual < 42 -> "You're comfortable being close here."
                else -> "Somewhere in the middle on worry and space."
            }
            out += Line("Closeness", text, early = (worry?.clues ?: 0) + (space?.clues ?: 0) < 2)
        }
        if (role == PersonRole.PARTNER) {
            Lenses.dimsOf(Lens.LOVE).filter { !it.giving }.mapNotNull { known(it.id) }.filter { it.usual >= 60 && it.clues >= 2 }
                .sortedByDescending { it.usual }.take(2).takeIf { it.isNotEmpty() }?.let { top ->
                    val kinds = top.map { it.dim }
                    out += Line("Feeling cared for", "${Connections.careWords(kinds).replaceFirstChar { it.uppercase() }} ${if (Connections.careIsPlural(kinds)) "matter" else "matters"} most to you.")
                }
        }
        return out
    }

    /** A practice that helped within two days of one of these days. */
    private fun helpedAround(state: JournalState, library: Map<String, LibraryItem>, days: List<Long>): String? =
        state.practiceLogs.filter { log -> (log.helped ?: 0) >= 4 && days.any { log.day in it..(it + 2) } }
            .groupingBy { it.practiceId }.eachCount().maxByOrNull { it.value }?.key?.let { library[it]?.title }

    private fun months(mine: List<ConnectionWeb.Signal>, today: Long): List<Pair<Long, Tone?>> {
        val start = LocalDate.ofEpochDay(today).withDayOfMonth(1)
        return (MONTHS - 1 downTo 0).map { back ->
            val from = start.minusMonths(back.toLong())
            val until = from.plusMonths(1).toEpochDay()
            from.toEpochDay() to ConnectionWeb.toneOf(mine.filter { it.day >= from.toEpochDay() && it.day < until }.mapNotNull { it.tone })
        }
    }

    /** An unanswered question about this group, starting with the spectrum that has the fewest clues. */
    private fun nextQuestion(state: JournalState, library: Map<String, LibraryItem>, role: PersonRole, clues: List<Clue>, today: Long): LibraryItem? {
        val answered = state.profile.answers.map { it.questionId }.toSet()
        val counts = clues.groupingBy { it.dim }.eachCount()
        return library.values.filter { item ->
            item.type == ItemType.QUICK_QUESTION && ConnectionWeb.roleOf(item) == role && item.id !in answered && state.shown[item.id] != today &&
                item.area !in state.profile.areasOff && item.lenses.any { Lenses.byId[it.dim]?.lens !in state.profile.lensesOff }
        }.minWithOrNull(compareBy({ item -> item.lenses.minOf { counts[it.dim] ?: 0 } }, { it.id }))
    }
}
