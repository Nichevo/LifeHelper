package app.lifehelper.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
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
    /** Feeling-grid check-ins this week. */
    val checkIns: Int = 0,
    /** Lines joined from check-ins: what sat under a feeling, the body, and the time of day. */
    val underneath: String? = null,
    val body: String? = null,
    val hardTime: String? = null,
    /** Quick questions and worry map answers this week. */
    val quickAnswers: Int = 0,
    /** Journal notes from the PC read for this week. */
    val notes: Int = 0,
    /** Where the week's hours went, from the person's location app, if it sent any of these days. */
    val time: String? = null,
    /** The ring's week, from HealthDashboard, if it sent any of these days. */
    val bodyWeek: String? = null,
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

    /**
     * The Sunday a review written on [today] belongs to. Monday and Tuesday count as catching up
     * on the week just gone, so a late review doesn't use up the coming Sunday's.
     */
    fun noteWeekEnd(today: Long): Long {
        val date = LocalDate.ofEpochDay(today)
        val sunday = when (date.dayOfWeek) {
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY -> TemporalAdjusters.previous(DayOfWeek.SUNDAY)
            else -> TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)
        }
        return date.with(sunday).toEpochDay()
    }

    fun build(state: JournalState, library: Map<String, LibraryItem>, weekEnd: Long): Review {
        val range = (weekEnd - 6)..weekEnd
        val week = state.entries.filter { it.day in range }
        val checks = state.feelings.filter { it.day in range }
        val notes = JournalNotes.readingsIn(state, range)
        // Mood and stress come from every source: feeling check-ins and written answers.
        fun avg(days: LongRange, f: (Long) -> Double?) = days.mapNotNull(f).takeIf { it.isNotEmpty() }?.average()
        val avgMood = avg(range) { Feelings.dayMood(state, it) }
        val avgStress = avg(range) { Feelings.dayStress(state, it) }
        val prevStress = avg((weekEnd - 13)..(weekEnd - 7)) { Feelings.dayStress(state, it) }

        val themes = week.flatMap { e -> e.tags?.themes ?: library[e.promptId]?.themes ?: emptyList() } + checks.flatMap(Journal::checkThemes) +
            notes.flatMap { it.tags.themes }
        val topThemes = top(themes, 3)
        val topEmotions = top(week.flatMap { it.tags?.emotions ?: emptyList() } + checks.mapNotNull { it.word?.lowercase() } +
            notes.flatMap { it.tags.emotions }, 3)
        val traps = top(week.flatMap { it.tags?.traps ?: emptyList() } + notes.flatMap { it.tags.traps }, 2)

        val logs = state.practiceLogs.filter { it.day in range }
        val best = logs.filter { it.helped != null }.groupBy { it.practiceId }
            .maxByOrNull { (_, l) -> l.mapNotNull { it.helped }.average() }
            ?.takeIf { (_, l) -> l.mapNotNull { it.helped }.average() >= 3.5 }
            ?.key?.let { library[it]?.title }

        val newFacts = state.profile.facts
            .filter { it.day in range && it.status != FactStatus.REMOVED }
            .map { it.text }

        val stressThemes = week.filter { it.stress >= 4 }.flatMap { it.tags?.themes ?: emptyList() } +
            checks.filter { it.stress >= 4 }.flatMap(Journal::checkThemes)
        val suggestions = suggest(top(stressThemes, 2) + topThemes, traps, state, library)

        val hard = checks.filter { it.pleasant < 0 }
        val underneath = hard.filter { it.underneath != null && it.underneath != Feelings.NOTHING_UNDERNEATH && it.word != null }.groupBy { it.word!! to it.underneath!! }
            .maxByOrNull { it.value.size }?.takeIf { it.value.size >= 2 }?.let { (k, v) -> Triple(k.first, k.second, v.size) }
        val body = hard.flatMap { it.body }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 2 }
        val hardPart = hard.groupBy { it.part }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 3 && it.value.size * 2 > hard.size }

        val partial = Review(
            weekEnd = weekEnd,
            daysAnswered = Journal.daysActive(state, range),
            entries = week.size,
            avgMood = avgMood,
            avgStress = avgStress,
            stressChange = if (avgStress != null && prevStress != null) avgStress - prevStress else null,
            topThemes = topThemes,
            topEmotions = topEmotions,
            traps = traps,
            practicesDone = logs.size,
            bestPractice = best,
            landed = week.count { it.landed == true },
            missed = week.count { it.landed == false },
            newFacts = newFacts,
            suggestions = suggestions,
            summary = "",
            checkIns = checks.size,
            underneath = underneath?.let { "Under ${it.first.lowercase()} you found ${it.second.lowercase()} ${it.third} times." },
            body = body?.let { "${it.key} came with hard moments ${it.value} times." },
            quickAnswers = Journal.quickAnswers(state, range),
            notes = notes.size,
            hardTime = hardPart?.let { "Hard moments came mostly in the ${it.key.label.lowercase()}." },
            time = TimeSpent.week(state, weekEnd)?.line(),
            bodyWeek = Health.week(state, weekEnd),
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
        if (r.entries == 0 && r.checkIns == 0 && r.quickAnswers == 0 && r.notes == 0) return "No entries this week. That's fine. One short check-in is enough to start again."
        val parts = mutableListOf<String>()
        val how = listOfNotNull(
            r.checkIns.takeIf { it > 0 }?.let { "$it feeling check-in${if (it == 1) "" else "s"}" },
            r.entries.takeIf { it > 0 }?.let { "$it written answer${if (it == 1) "" else "s"}" },
            r.quickAnswers.takeIf { it > 0 }?.let { "$it quick answer${if (it == 1) "" else "s"}" },
            r.notes.takeIf { it > 0 }?.let { "$it journal note${if (it == 1) "" else "s"}" },
        ).let { if (it.size < 3) it.joinToString(" and ") else it.dropLast(1).joinToString(", ") + " and " + it.last() }
        parts += if (r.daysAnswered == 0) "You wrote $how this week." else "You checked in on ${r.daysAnswered} of 7 days ($how)."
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
        r.hardTime?.let { parts += it }
        r.underneath?.let { parts += it }
        r.body?.let { parts += it }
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
