package app.lifehelper.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Turns what the profile says (lens spectrums and quick-question facts) into prompt themes,
 * each with the plain reason shown as "why this one".
 */
object ProfileThemes {
    fun from(state: JournalState, library: Map<String, LibraryItem>, today: Long): Map<String, String> {
        val est = Lenses.estimates(state, library, today).filterValues { it.sure != Sureness.EARLY || it.setByYou }
        fun at(id: String) = est[id]?.usual
        val out = linkedMapOf<String, String>()
        fun add(theme: String, reason: String) { out.putIfAbsent(theme, reason) }
        at("conf.timing")?.let { if (it < 40) add("conflict", "you said that in conflict you usually step back first") else if (it > 60) add("conflict", "you said you like to sort disagreements out quickly") }
        at("kind.kind")?.let { if (it < 40) add("self-criticism", "you can be hard on yourself") }
        at("sens.level")?.let { if (it > 62) { add("sensory", "noise and busy places take a lot out of you"); add("energy", "noise and busy places take a lot out of you") } }
        at("feel.express")?.let { if (it < 40) { add("needs", "you tend to keep feelings in"); add("communication", "you tend to keep feelings in") } }
        at("comm.reading")?.let { if (it > 65) add("communication", "you like things said plainly rather than hinted") }
        at("comm.think")?.let { if (it < 35) add("communication", "you like time to think before you talk") }
        at("att.worry.partner")?.let { if (it > 60) add("connection", "slow replies can bring some worry") }
        at("val.care")?.let { if (it > 65) add("connection", "caring for people close to you matters a lot to you") }
        val inward = listOfNotNull(at("type.ie"), at("b5.extra")).takeIf { it.isNotEmpty() }?.average()
        if (inward != null && inward < 40) add("energy", "you recharge best on your own")
        at("val.learning")?.let { if (it > 65) add("values", "learning is part of who you are") }
        // Quick-question facts the person kept.
        val facts = state.profile.activeFacts().filter { it.source == FactSource.QUICK_QUESTION }
        facts.firstOrNull { it.area == ProfileArea.STRESS_SIGNALS }?.let { add("body", "you told the app how stress shows up for you") }
        facts.firstOrNull { it.area == ProfileArea.CARE }?.let { add("connection", "of what helps you feel cared for") }
        return out
    }
}

/** Earlier moments the app can point back to: what helped last time something similar came up. */
object Memory {
    const val LOOK_BACK_DAYS = 90L

    /**
     * One line about an earlier answer on the same theme that was followed by something that helped:
     * a practice rated 4 or 5 within two days, or a follow-up saying it went better. Null if none.
     */
    fun recall(state: JournalState, library: Map<String, LibraryItem>, item: LibraryItem, today: Long, excludeId: String? = null): String? {
        val themes = item.themes.toSet()
        if (themes.isEmpty()) return null
        val followUps = state.entries.filter { it.followUpOf != null }.associateBy { it.followUpOf }
        val earlier = state.entries
            .filter { it.id != excludeId && it.followUpOf == null && it.day < today && it.day >= today - LOOK_BACK_DAYS }
            .filter { e -> ((library[e.promptId]?.themes.orEmpty()) + e.tags?.themes.orEmpty()).any { it in themes } }
            .sortedByDescending { it.createdAt }
        for (e in earlier) {
            val theme = ((library[e.promptId]?.themes.orEmpty()) + e.tags?.themes.orEmpty()).first { it in themes }
            val label = Tagger.themeLabels[theme] ?: theme
            val date = LocalDate.ofEpochDay(e.day).format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))
            val helped = state.practiceLogs
                .filter { it.day in e.day..(e.day + 2) && (it.helped ?: 0) >= 4 }
                .firstNotNullOfOrNull { library[it.practiceId]?.title }
            if (helped != null) return "Last time $label came up ($date), $helped helped."
            if (followUps[e.id]?.choice == "Better") return "Last time $label came up ($date), you said things went better afterwards."
        }
        return null
    }

    /** Facts most related to a prompt, for the on-device model's reflection. Falls back to the newest confirmed ones. */
    fun relevantFacts(state: JournalState, item: LibraryItem, limit: Int = 5): List<String> {
        val areas = item.themes.flatMap { themeAreas[it].orEmpty() }.toSet()
        val confirmed = state.profile.facts.filter { it.status == FactStatus.CONFIRMED }
        val related = confirmed.filter { it.area in areas }
        return (related + confirmed.sortedByDescending { it.day }).map { it.text }.distinct().take(limit)
    }

    private val themeAreas = mapOf(
        "conflict" to listOf(ProfileArea.CONFLICT, ProfileArea.FAMILY),
        "connection" to listOf(ProfileArea.CARE, ProfileArea.SOCIAL),
        "after-work" to listOf(ProfileArea.RECHARGE, ProfileArea.ROUTINES),
        "work-stress" to listOf(ProfileArea.STRESS_SIGNALS, ProfileArea.RECHARGE),
        "body" to listOf(ProfileArea.STRESS_SIGNALS),
        "energy" to listOf(ProfileArea.RECHARGE, ProfileArea.ENERGY_TIMES, ProfileArea.SLEEP),
        "sensory" to listOf(ProfileArea.SENSORY),
        "values" to listOf(ProfileArea.VALUES),
        "needs" to listOf(ProfileArea.CARE, ProfileArea.COMMUNICATION),
        "communication" to listOf(ProfileArea.COMMUNICATION, ProfileArea.CONFLICT),
        "feeling-unheard" to listOf(ProfileArea.COMMUNICATION, ProfileArea.CARE),
        "self-criticism" to listOf(ProfileArea.VALUES, ProfileArea.FAMILY),
    )
}

/** "How you've changed": the long view, from the first saved day to now. */
object Changes {
    data class Moved(val questionId: String, val title: String, val left: String, val right: String, val then: Int, val now: Int, val thenDay: Long, val nowDay: Long)

    /** Spectrum answers given more than once that moved by 10 or more, biggest move first. */
    fun answersMoved(state: JournalState, library: Map<String, LibraryItem>): List<Moved> {
        val all = (state.profile.answerHistory + state.profile.answers).filter { it.usual != null && it.y == null }
        return all.groupBy { it.questionId }.mapNotNull { (id, answers) ->
            val item = library[id]?.takeIf { it.format == Format.SPECTRUM && it.choices.size == 2 } ?: return@mapNotNull null
            val first = answers.minBy { it.day }
            val last = answers.maxBy { it.day }
            if (first.day == last.day || abs(last.usual!! - first.usual!!) < 10) return@mapNotNull null
            Moved(id, item.title ?: item.text.trimEnd('…', '.', ' '), item.choices[0], item.choices[1], first.usual, last.usual, first.day, last.day)
        }.sortedByDescending { abs(it.now - it.then) }
    }

    /** Share of feeling check-ins in each quadrant, by month, oldest first. Months with fewer than 3 check-ins are left out. */
    fun quadrantShareByMonth(state: JournalState, months: Int = 6, today: Long): List<Pair<Long, Map<Quadrant, Double>>> {
        val start = LocalDate.ofEpochDay(today).withDayOfMonth(1)
        return (months - 1 downTo 0).mapNotNull { back ->
            val m = start.minusMonths(back.toLong())
            val from = m.toEpochDay()
            val to = m.plusMonths(1).toEpochDay()
            val checks = state.feelings.filter { it.day in from until to }
            if (checks.size < 3) return@mapNotNull null
            from to Quadrant.entries.associateWith { q -> checks.count { it.quadrant == q }.toDouble() / checks.size }
        }
    }

    /** Feeling words used in the first 30 days of check-ins, and in the last 30 days. */
    fun feelingWords(state: JournalState, today: Long): Pair<Set<String>, Set<String>>? {
        val withWords = state.feelings.filter { it.word != null }
        if (withWords.isEmpty()) return null
        val first = withWords.minOf { it.day }
        if (today - first < 45) return null
        val early = withWords.filter { it.day < first + 30 }.mapNotNull { it.word }.toSet()
        val recent = withWords.filter { it.day > today - 30 }.mapNotNull { it.word }.toSet()
        return early to recent
    }

    /** Lens spectrums that moved in the last three months, with their line. */
    fun lensShifts(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Pair<Dim, String>> {
        val clues = Lenses.clues(state, library)
        return Lenses.dims.filter { it.lens !in state.profile.lensesOff && it.base == null }
            .mapNotNull { d -> Lenses.shift(d, clues, state.profile.lensEdits, today)?.let { d to it } }
    }

    fun monthLabel(day: Long): String = LocalDate.ofEpochDay(day).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
}
