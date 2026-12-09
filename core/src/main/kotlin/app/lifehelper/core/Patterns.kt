package app.lifehelper.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Finds simple, explainable patterns in recent entries and practice logs, and offers them
 * as new profile facts the person can confirm, edit or remove. A pattern is never offered
 * twice: once a fact with its id exists (even removed), it is left alone.
 */
object Patterns {
    const val WINDOW_DAYS = 28
    private const val MIN_ENTRIES = 3

    data class Found(val id: String, val text: String)

    fun find(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Found> {
        val recent = state.entries.filter { it.day > today - WINDOW_DAYS }
        val out = mutableListOf<Found>()
        if (recent.size >= MIN_ENTRIES) {
            val avgStress = recent.map { it.stress }.average()
            out += themeStress(recent, avgStress)
            out += dayStress(recent, avgStress)
            out += personTone(recent)
            out += traps(recent)
        }
        out += practices(state, library, today)
        out += approaches(state, library)
        return out
    }

    /** Adds newly found patterns as NEW facts. */
    fun apply(state: JournalState, library: Map<String, LibraryItem>, today: Long): JournalState {
        val known = state.profile.facts.map { it.id }.toSet()
        val fresh = find(state, library, today).filter { it.id !in known }
        if (fresh.isEmpty()) return state
        val facts = fresh.map { ProfileFact(id = it.id, text = it.text, source = FactSource.PATTERN, day = today) }
        return state.copy(profile = state.profile.copy(facts = state.profile.facts + facts))
    }

    private fun themesOf(e: Entry): List<String> = e.tags?.themes ?: emptyList()

    private fun themeStress(recent: List<Entry>, avg: Double): List<Found> {
        val all = recent.flatMap(::themesOf).toSet()
        return all.mapNotNull { theme ->
            val with = recent.filter { theme in themesOf(it) }
            if (with.size < MIN_ENTRIES || with.size == recent.size) return@mapNotNull null
            val s = with.map { it.stress }.average()
            val label = Tagger.themeLabels[theme] ?: theme
            when {
                s >= avg + 0.8 -> Found("pattern:theme-stress-high:$theme", "Stress tends to run higher when $label comes up.")
                s <= avg - 0.8 -> Found("pattern:theme-stress-low:$theme", "Stress tends to be lower when $label comes up.")
                else -> null
            }
        }
    }

    private fun dayStress(recent: List<Entry>, avg: Double): List<Found> =
        recent.groupBy { LocalDate.ofEpochDay(it.day).dayOfWeek }.mapNotNull { (day: DayOfWeek, es) ->
            if (es.size < MIN_ENTRIES) return@mapNotNull null
            val s = es.map { it.stress }.average()
            if (s >= avg + 1.0) {
                val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                Found("pattern:day-stress:${day.name.lowercase()}", "${name}s tend to be more stressful than other days.")
            } else null
        }

    private fun personTone(recent: List<Entry>): List<Found> =
        recent.filter { it.tags?.tone != null && (it.personName != null || it.personRole != null) }
            .groupBy { it.personName ?: it.personRole!!.name.lowercase() }
            .mapNotNull { (who, es) ->
                if (es.size < MIN_ENTRIES) return@mapNotNull null
                val tones = es.mapNotNull { it.tags?.tone }.groupingBy { it }.eachCount()
                val (tone, n) = tones.maxBy { it.value }
                if (n * 2 <= es.size) return@mapNotNull null
                val word = when (tone) { Tone.WARM -> "warm"; Tone.TENSE -> "tense"; Tone.MIXED -> "mixed" }
                val label = if (es.first().personName != null) who else "your ${who.replace('_', ' ')}"
                Found("pattern:tone:${who.lowercase()}:${tone.name.lowercase()}", "Check-ins about $label are mostly $word lately.")
            }

    private fun traps(recent: List<Entry>): List<Found> =
        recent.flatMap { it.tags?.traps ?: emptyList() }.groupingBy { it }.eachCount()
            .filter { it.value >= MIN_ENTRIES }
            .map { (trap, _) ->
                Found("pattern:trap:$trap", "A thinking habit that shows up often: ${Tagger.trapLabels[trap] ?: trap}.")
            }

    private fun practices(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Found> =
        state.practiceLogs.filter { it.day > today - WINDOW_DAYS * 2 && it.helped != null }
            .groupBy { it.practiceId }
            .mapNotNull { (id, logs) ->
                if (logs.size < 2) return@mapNotNull null
                val title = library[id]?.title ?: return@mapNotNull null
                val avg = logs.mapNotNull { it.helped }.average()
                when {
                    avg >= 4.0 -> Found("pattern:practice-helps:$id", "$title tends to help you.")
                    avg <= 2.0 -> Found("pattern:practice-meh:$id", "$title doesn't seem to help you much.")
                    else -> null
                }
            }

    private fun approaches(state: JournalState, library: Map<String, LibraryItem>): List<Found> {
        val (landed, _) = Journal.approachFeedback(state, library)
        return landed.map { Found("pattern:approach:$it", "Prompts based on ${approachLabel(it)} tend to land for you.") }
    }

    fun approachLabel(approach: String): String = approachNames[approach] ?: approach

    private val approachNames = mapOf(
        "gottman" to "Gottman's research on couples",
        "eft" to "emotionally focused therapy",
        "double-empathy" to "the double empathy idea",
        "nvc" to "nonviolent communication",
        "stress-inoculation" to "stress inoculation",
        "mindfulness" to "mindfulness",
        "problem-solving" to "problem-solving therapy",
        "energy-accounting" to "energy accounting",
        "act" to "acceptance and commitment therapy",
        "cbt" to "CBT",
        "compassion-focused" to "compassion-focused therapy",
        "dbt" to "DBT skills",
        "attachment" to "attachment theory",
        "assertiveness" to "assertiveness skills",
        "behavioural-activation" to "behavioural activation",
        "positive-psychology" to "positive psychology",
        "narrative" to "narrative therapy",
        "solution-focused" to "solution-focused therapy",
        "sensory-awareness" to "sensory awareness",
    )
}
