package app.lifehelper.core

import java.time.LocalDate

/**
 * Brings in answers and conclusions from another app, pasted in as plain text on the phone.
 * Nothing is fetched or sent anywhere. One item per line, fields split by "|":
 *
 *     answer | 2026-12-02 | Food | Cook at home or have food delivered | Cook at home
 *     learned | Travel | Likes trips planned ahead, at a calm pace
 *
 * Answers become facts you gave, filed under their area. Conclusions the other app drew become
 * new facts to check ("Does this fit?"), so they never count as settled on their own say-so.
 * Lines starting with # and lines that don't fit are skipped. Bringing the same text in twice
 * adds nothing new.
 */
object AnswerImport {
    data class Result(val answers: Int, val learned: Int, val skipped: Int, val alreadyThere: Int)

    sealed interface Line {
        data class Answer(val day: Long?, val area: ProfileArea?, val areaText: String, val question: String, val answer: String) : Line
        data class Learned(val area: ProfileArea?, val areaText: String, val text: String) : Line
    }

    private val aliases = mapOf(
        "leisure" to ProfileArea.INTERESTS,
        "social style" to ProfileArea.SOCIAL,
        "social" to ProfileArea.SOCIAL,
        "work/life" to ProfileArea.WORK_LIFE,
        "work/life balance" to ProfileArea.WORK_LIFE,
        "work-life balance" to ProfileArea.WORK_LIFE,
        "work and life" to ProfileArea.WORK_LIFE,
    )

    fun areaFor(text: String): ProfileArea? {
        val t = text.trim().lowercase()
        aliases[t]?.let { return it }
        return ProfileArea.entries.firstOrNull { a ->
            a.name.lowercase() == t.replace(' ', '_').replace('/', '_') || ProfileLogic.areaLabel(a).lowercase() == t
        }
    }

    /** The lines that can be brought in, and how many were skipped. */
    fun parse(text: String): Pair<List<Line>, Int> {
        var skipped = 0
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapNotNull { raw ->
            val f = raw.split("|").map { it.trim() }
            val line = when (f.firstOrNull()?.lowercase()) {
                "answer" -> if (f.size == 5 && f[3].isNotEmpty() && f[4].isNotEmpty()) {
                    Line.Answer(dayOf(f[1]), areaFor(f[2]), f[2], f[3], f[4])
                } else null
                "learned" -> if (f.size == 3 && f[2].isNotEmpty()) Line.Learned(areaFor(f[1]), f[1], f[2]) else null
                else -> null
            }
            if (line == null) skipped++
            line
        }
        return lines to skipped
    }

    private fun dayOf(s: String): Long? = runCatching { LocalDate.parse(s).toEpochDay() }.getOrNull()

    fun apply(state: JournalState, text: String, today: Long): Pair<JournalState, Result> {
        val (lines, skipped) = parse(text)
        val known = state.profile.facts.map { it.id }.toSet()
        var answers = 0
        var learned = 0
        var already = 0
        val added = mutableListOf<ProfileFact>()
        for (line in lines) {
            val fact = when (line) {
                is Line.Answer -> ProfileFact(
                    id = "import:answer:" + key(line.question, line.answer),
                    text = "${line.question.trimEnd('?', '.', ' ')}: ${Wording.midSentence(line.answer)}",
                    source = FactSource.IMPORTED,
                    day = line.day?.coerceAtMost(today) ?: today,
                    status = FactStatus.CONFIRMED,
                    area = line.area,
                    value = line.answer,
                )
                // Filed without an area so it shows with the other things to check, not as a lifestyle answer.
                is Line.Learned -> ProfileFact(
                    id = "import:learned:" + key(line.areaText, line.text),
                    text = if (line.areaText.isBlank()) line.text else "${line.areaText.trim()}: ${line.text}",
                    source = FactSource.IMPORTED,
                    day = today,
                    status = FactStatus.NEW,
                )
            }
            if (fact.id in known || added.any { it.id == fact.id }) { already++; continue }
            added += fact
            if (line is Line.Answer) answers++ else learned++
        }
        val next = if (added.isEmpty()) state else state.copy(profile = state.profile.copy(facts = state.profile.facts + added))
        return next to Result(answers, learned, skipped, already)
    }

    private fun key(a: String, b: String): String =
        Integer.toHexString((a.trim().lowercase() + "|" + b.trim().lowercase()).hashCode())
}
