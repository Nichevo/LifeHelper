package app.lifehelper.core

import kotlinx.serialization.Serializable

/**
 * A question sent to a partner (copied into a message), and their answer once it's typed in.
 * Only the library's question text ever leaves the phone, and only when the person shares it.
 */
@Serializable
data class PartnerQuestion(
    val questionId: String,
    /** Day it was added to the list to send. */
    val day: Long,
    /** Day it was shared, or null if still waiting to be sent. */
    val sentDay: Long? = null,
    /** Their answer: the choice picked (this-or-that, pick one, pick any). */
    val choices: List<String> = emptyList(),
    /** Spectrum answer, 0 to 100 (left to right). */
    val usual: Int? = null,
    val answeredDay: Long? = null,
)

object PartnerQuestions {
    /** Formats that work well in a plain text message. */
    val shareable = setOf(Format.THIS_OR_THAT, Format.PICK_ONE, Format.SPECTRUM)

    fun canShare(item: LibraryItem): Boolean =
        item.type == ItemType.QUICK_QUESTION && item.format in shareable && item.choices.size >= 2

    /** Up to [n] questions not yet sent, mixing formats: mostly this-or-that, with spectrums and pick-ones. */
    fun suggest(state: JournalState, library: List<LibraryItem>, n: Int = 4, seed: Long = 0): List<LibraryItem> {
        val used = state.partnerQuestions.map { it.questionId }.toSet()
        val pool = library.filter { canShare(it) && it.id !in used }
            .shuffled(kotlin.random.Random(seed))
        val byFormat = pool.groupBy { it.format }
        val order = listOf(Format.THIS_OR_THAT, Format.SPECTRUM, Format.THIS_OR_THAT, Format.PICK_ONE, Format.THIS_OR_THAT, Format.SPECTRUM)
        val taken = mutableListOf<LibraryItem>()
        val next = byFormat.mapValues { it.value.iterator() }
        var i = 0
        while (taken.size < n && i < order.size * 3) {
            val it = next[order[i % order.size]]
            if (it != null && it.hasNext()) taken += it.next()
            i++
        }
        if (taken.size < n) taken += pool.filter { it !in taken }.take(n - taken.size)
        return taken
    }

    fun add(state: JournalState, items: List<LibraryItem>, today: Long): JournalState {
        val have = state.partnerQuestions.map { it.questionId }.toSet()
        val added = items.filter { it.id !in have }.map { PartnerQuestion(it.id, today) }
        return state.copy(partnerQuestions = state.partnerQuestions + added)
    }

    fun remove(state: JournalState, questionId: String): JournalState =
        state.copy(partnerQuestions = state.partnerQuestions.filterNot { it.questionId == questionId })

    fun markSent(state: JournalState, ids: Collection<String>, today: Long): JournalState =
        state.copy(partnerQuestions = state.partnerQuestions.map { if (it.questionId in ids && it.sentDay == null) it.copy(sentDay = today) else it })

    /** Puts an unanswered question back on the list to send, for when sharing was cancelled. */
    fun unsend(state: JournalState, questionId: String): JournalState =
        state.copy(partnerQuestions = state.partnerQuestions.map { if (it.questionId == questionId && it.answeredDay == null) it.copy(sentDay = null) else it })

    fun answer(state: JournalState, questionId: String, choices: List<String>, usual: Int?, today: Long): JournalState =
        state.copy(
            partnerQuestions = state.partnerQuestions.map {
                if (it.questionId == questionId) it.copy(choices = choices, usual = usual, answeredDay = today, sentDay = it.sentDay ?: today) else it
            },
        )

    /** The message to paste: a short intro and numbered questions with their options. */
    fun message(items: List<LibraryItem>, name: String?): String {
        val hi = if (name.isNullOrBlank()) "Hi!" else "Hi $name!"
        val lines = items.mapIndexed { i, item ->
            val n = i + 1
            when (item.format) {
                Format.SPECTRUM ->
                    "$n. ${item.text}\n   1 = ${item.choices[0]}, 5 = ${item.choices[1]}. Pick 1 to 5."
                Format.THIS_OR_THAT ->
                    "$n. ${item.text}\n   ${item.choices.joinToString(" or ")}?"
                else ->
                    "$n. ${item.text}\n" + item.choices.mapIndexed { j, c -> "   ${'a' + j}) $c" }.joinToString("\n")
            }
        }
        return "$hi A few quick questions for fun. No right answers, just reply with your picks.\n\n" +
            lines.joinToString("\n\n")
    }

    /** 1 to 5 from a typed reply, as 0 to 100. */
    fun fromFive(n: Int): Int = ((n.coerceIn(1, 5) - 1) * 25)

    /** How the two answers compare, or null if either is missing. */
    fun compare(state: JournalState, q: PartnerQuestion, item: LibraryItem): String? {
        val mine = state.profile.answers.firstOrNull { it.questionId == q.questionId } ?: return null
        if (q.answeredDay == null) return null
        return if (item.format == Format.SPECTRUM) {
            val a = mine.usual ?: return null
            val b = q.usual ?: return null
            when {
                kotlin.math.abs(a - b) <= 15 -> "Close together"
                kotlin.math.abs(a - b) >= 50 -> "Far apart: a good one to talk about"
                else -> "A bit different"
            }
        } else {
            if (mine.choices.toSet() == q.choices.toSet()) "Same answer" else "Different answers: worth a chat"
        }
    }
}
