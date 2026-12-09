package app.lifehelper.core

import kotlinx.serialization.Serializable

/** The person's own weekly note: what went well, what was hard, and one intention. */
@Serializable
data class WeeklyNote(
    /** Epoch day the reviewed week ends on. */
    val weekEnd: Long,
    val createdAt: Long,
    val wentWell: String = "",
    val wasHard: String = "",
    val intention: String? = null,
    val summary: String = "",
)

/**
 * A look back over the last seven days, built from saved data with rules only.
 * The on-device model may reword [summary], but every number comes from here.
 */
data class Review(
    val weekEnd: Long,
    val daysAnswered: Int,
    val entries: Int,
    val avgMood: Double?,
    val avgStress: Double?,
    /** Average stress this week minus the week before; null if either week is empty. */
    val stressChange: Double?,
    val topThemes: List<String>,
    val topEmotions: List<String>,
    val traps: List<String>,
    val practicesDone: Int,
    val bestPractice: String?,
    val landed: Int,
    val missed: Int,
    val newFacts: List<String>,
    val suggestions: List<Suggestion>,
    val summary: String,
)

data class Suggestion(val text: String, val practiceId: String?)

object WeeklyReview {
    private val themePractice = mapOf(
        "work-stress" to "control-circle",
        "body" to "slow-breathing",
        "energy" to "sensory-break",
        "sensory" to "sensory-break",
        "after-work" to "arrival-pause",
        "conflict" to "soft-startup",
        "feeling-unheard" to "clear-meaning",
        "communication" to "clear-meaning",
        "needs" to "dear-man",
        "self-criticism" to "self-compassion-break",
        "values" to "values-action",
        "connection" to "arrival-pause",
    )

    private val trapPractice = mapOf(
        "mind-reading" to "thought-check",
        "catastrophising" to "thought-check",
        "all-or-nothing" to "thought-check",
        "should-statements" to "self-compassion-break",
        "self-blame" to "self-compassion-break",
    )

    fun build(state: JournalState, library: Map<String, LibraryItem>, weekEnd: Long): Review {
        val week = state.entries.filter { it.day in (weekEnd - 6)..weekEnd }
        val before = state.entries.filter { it.day in (weekEnd - 13)..(weekEnd - 7) }
        val avgMood = week.map { it.mood }.averageOrNull()
        val avgStress = week.map { it.stress }.averageOrNull()
        val prevStress = before.map { it.stress }.averageOrNull()

        val themes = week.flatMap { e -> e.tags?.themes ?: library[e.promptId]?.themes ?: emptyList() }
        val topThemes = top(themes, 3)
        val topEmotions = top(week.flatMap { it.tags?.emotions ?: emptyList() }, 3)
        val traps = top(week.flatMap { it.tags?.traps ?: emptyList() }, 2)

        val logs = state.practiceLogs.filter { it.day in (weekEnd - 6)..weekEnd }
        val best = logs.filter { it.helped != null }.groupBy { it.practiceId }
            .maxByOrNull { (_, l) -> l.mapNotNull { it.helped }.average() }
            ?.takeIf { (_, l) -> l.mapNotNull { it.helped }.average() >= 3.5 }
            ?.key?.let { library[it]?.title }

        val newFacts = state.profile.facts
            .filter { it.day in (weekEnd - 6)..weekEnd && it.status != FactStatus.REMOVED }
            .map { it.text }

        val stressThemes = week.filter { it.stress >= 4 }.flatMap { it.tags?.themes ?: emptyList() }
        val suggestions = suggest(top(stressThemes, 2) + topThemes, traps, state, library)

        val partial = Review(
            weekEnd, week.map { it.day }.toSet().size, week.size, avgMood, avgStress,
            if (avgStress != null && prevStress != null) avgStress - prevStress else null,
            topThemes, topEmotions, traps, logs.size, best,
            week.count { it.landed == true }, week.count { it.landed == false },
            newFacts, suggestions, summary = "",
        )
        return partial.copy(summary = summary(partial))
    }

    private fun suggest(themes: List<String>, traps: List<String>, state: JournalState, library: Map<String, LibraryItem>): List<Suggestion> {
        val unhelpful = state.practiceLogs.groupBy { it.practiceId }
            .filter { (_, l) -> l.mapNotNull { it.helped }.let { h -> h.size >= 2 && h.average() <= 2.0 } }.keys
        val ids = (themes.mapNotNull { themePractice[it] } + traps.mapNotNull { trapPractice[it] } + "slow-breathing")
            .distinct().filter { it !in unhelpful && library[it] != null }
        return ids.take(3).map { id ->
            val p = library.getValue(id)
            Suggestion("Try \"${p.title}\" when it gets hard (${p.minutes ?: 2} min).", id)
        } + Suggestion("Notice one moment each day that went a bit better than expected.", null)
    }

    private fun summary(r: Review): String {
        if (r.entries == 0) return "No entries this week. That's fine. One short check-in is enough to start again."
        val parts = mutableListOf<String>()
        parts += "You checked in on ${r.daysAnswered} of 7 days."
        r.avgStress?.let { s ->
            val change = r.stressChange
            parts += when {
                change == null -> "Average stress was ${fmt(s)} out of 5."
                change <= -0.5 -> "Average stress was ${fmt(s)}, lower than the week before."
                change >= 0.5 -> "Average stress was ${fmt(s)}, higher than the week before."
                else -> "Average stress was ${fmt(s)}, about the same as the week before."
            }
        }
        if (r.topThemes.isNotEmpty()) parts += "Main topics: ${r.topThemes.joinToString(", ") { Tagger.themeLabels[it] ?: it }}."
        r.bestPractice?.let { parts += "$it helped most." }
        if (r.traps.isNotEmpty()) parts += "A thinking habit that came up: ${Tagger.trapLabels[r.traps.first()] ?: r.traps.first()}."
        return parts.joinToString(" ")
    }

    /** Aggregates only: no entry text goes into this prompt. */
    fun summaryPrompt(r: Review): String =
        "Rewrite these weekly facts as a short, kind summary for the person, 2 to 4 sentences, at most 70 words. " +
            "Use plain, literal language, no idioms, no diagnosis, no advice to leave anyone. Do not add facts. " +
            "Do not ask any questions.\nFacts: ${r.summary}\nSummary:"

    fun checkSummary(raw: String?, r: Review): String? {
        val s = raw?.trim()?.removePrefix("Summary:")?.trim()?.trim('"')?.replace(Regex("\\s+"), " ") ?: return null
        val words = s.split(' ').size
        if (words < 10 || words > 90 || '?' in s || s.contains('*') || s.contains('#')) return null
        // Every number in the model's text must appear in the rule summary.
        val allowed = Regex("\\d+(\\.\\d+)?").findAll(r.summary).map { it.value }.toSet()
        if (Regex("\\d+(\\.\\d+)?").findAll(s).any { it.value !in allowed }) return null
        val lower = s.lowercase()
        if (listOf("diagnos", "disorder", "toxic", "narcissis", "you should leave").any { it in lower }) return null
        return s
    }

    private fun top(xs: List<String>, n: Int): List<String> =
        xs.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(n).map { it.key }

    private fun List<Int>.averageOrNull(): Double? = if (isEmpty()) null else average()
    private fun fmt(d: Double) = "%.1f".format(java.util.Locale.ROOT, d)
}
