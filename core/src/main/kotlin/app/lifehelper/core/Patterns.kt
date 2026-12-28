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
        val recent = state.entries.filter { it.day > today - WINDOW_DAYS && it.day <= today }
        val checks = state.feelings.filter { it.day > today - WINDOW_DAYS && it.day <= today }
        val notes = JournalNotes.readingsIn(state, (today - WINDOW_DAYS + 1)..today)
        val out = mutableListOf<Found>()
        if (recent.size >= MIN_ENTRIES) {
            // Follow-ups copy the day's stress, and some answers have none, so neither says anything here.
            val rated = recent.filter { it.stressKnown && it.followUpOf == null }
            val avgStress = rated.map { it.stress }.average()
            out += themeStress(rated, avgStress)
            out += personTone(recent)
        }
        out += traps(recent, notes)
        out += noteTopics(notes)
        out += noteStress(state, notes)
        out += dayStress(state, today)
        out += underneath(checks)
        out += body(checks)
        out += practices(state, library, today)
        out += approaches(state, library, today)
        out += Scenes.found(state, library)
        return out
    }

    /**
     * Adds newly found patterns as NEW facts. A finding that contradicts an earlier one, such as
     * "mostly tense" after "mostly warm", takes its place, and unedited ones get the current wording.
     */
    fun apply(state: JournalState, library: Map<String, LibraryItem>, today: Long): JournalState {
        val found = find(state, library, today).associateBy { it.id }
        val slots = found.keys.map(::slot).toSet()
        val old = state.profile.facts
        val kept = old.filterNot { it.source == FactSource.PATTERN && it.status != FactStatus.REMOVED && it.id !in found && slot(it.id) in slots }
            .map { f -> found[f.id]?.takeIf { f.source == FactSource.PATTERN }?.let { f.copy(text = it.text) } ?: f }
        val known = old.map { it.id }.toSet()
        val fresh = found.values.filter { it.id !in known }
            .map { ProfileFact(id = it.id, text = it.text, source = FactSource.PATTERN, day = today) }
        val facts = kept + fresh
        return if (facts == old) state else state.copy(profile = state.profile.copy(facts = facts))
    }

    /** Patterns with the same slot can't both be true at once. */
    private fun slot(id: String): String = when {
        id.startsWith("pattern:tone:") -> id.substringBeforeLast(":")
        id.startsWith("pattern:theme-stress-") -> "pattern:theme-stress:" + id.substringAfterLast(":")
        id.startsWith("pattern:note-stress-") -> "pattern:note-stress:" + id.substringAfterLast(":")
        id.startsWith("pattern:practice-") -> "pattern:practice:" + id.substringAfterLast(":")
        // One "depends on the setting" line per axis: a newer split takes the place of an older one.
        id.startsWith("pattern:setting:") -> id.split(":").take(3).joinToString(":")
        else -> id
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
                s >= avg + 0.8 -> Found("pattern:theme-stress-high:$theme", "Stress tends to run higher when the topic is $label.")
                s <= avg - 0.8 -> Found("pattern:theme-stress-low:$theme", "Stress tends to be lower when the topic is $label.")
                else -> null
            }
        }
    }

    /** Weekdays that run more stressed, from every source: check-ins and written answers. */
    private fun dayStress(state: JournalState, today: Long): List<Found> {
        val days = ((today - WINDOW_DAYS + 1)..today).mapNotNull { d -> Feelings.dayStress(state, d)?.let { d to it } }
        if (days.size < MIN_ENTRIES * 2) return emptyList()
        val avg = days.map { it.second }.average()
        return days.groupBy { LocalDate.ofEpochDay(it.first).dayOfWeek }.mapNotNull { (day: DayOfWeek, ds) ->
            if (ds.size < MIN_ENTRIES) return@mapNotNull null
            val s = ds.map { it.second }.average()
            if (s >= avg + 0.8) {
                val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                Found("pattern:day-stress:${day.name.lowercase()}", "${name}s tend to be more stressful than other days.")
            } else null
        }
    }

    /** A softer feeling that keeps turning up under the same hard one. */
    private fun underneath(checks: List<FeelingCheck>): List<Found> =
        checks.filter { it.pleasant < 0 && it.word != null && it.underneath != null && it.underneath != Feelings.NOTHING_UNDERNEATH }
            .groupBy { it.word!! to it.underneath!! }
            .filter { it.value.size >= MIN_ENTRIES }
            .map { (k, _) -> Found("pattern:under:${k.first.lowercase()}:${k.second.lowercase()}", "Under ${k.first.lowercase()}, there is often ${k.second.lowercase()}.") }

    /** A body sensation that often comes with hard moments. */
    private fun body(checks: List<FeelingCheck>): List<Found> =
        checks.filter { it.pleasant < 0 }.flatMap { it.body }.groupingBy { it }.eachCount()
            .filter { it.value >= MIN_ENTRIES + 1 }
            .map { (b, _) -> Found("pattern:body:${b.lowercase()}", "${b} often comes with hard moments.") }

    private fun personTone(recent: List<Entry>): List<Found> =
        recent.filter { it.tags?.tone != null && (it.personName != null || it.personRole != null) }
            .groupBy { it.personName ?: it.personRole!!.name.lowercase() }
            .mapNotNull { (who, es) ->
                if (es.size < MIN_ENTRIES) return@mapNotNull null
                val tones = es.mapNotNull { it.tags?.tone }.groupingBy { it }.eachCount()
                val (tone, n) = tones.maxBy { it.value }
                if (n * 2 <= es.size) return@mapNotNull null
                val word = when (tone) { Tone.WARM -> "warm"; Tone.TENSE -> "tense"; Tone.MIXED -> "mixed" }
                val label = when {
                    es.first().personName != null -> who
                    es.first().personRole == PersonRole.SELF -> "yourself"
                    else -> "your $who"
                }
                Found("pattern:tone:${who.lowercase()}:${tone.name.lowercase()}", "Check-ins about $label are mostly $word lately.")
            }

    /** From written answers and journal notes together. */
    private fun traps(recent: List<Entry>, notes: List<NoteReading>): List<Found> =
        (recent.flatMap { it.tags?.traps ?: emptyList() } + notes.flatMap { it.tags.traps }).groupingBy { it }.eachCount()
            .filter { it.value >= MIN_ENTRIES }
            .map { (trap, _) ->
                Found("pattern:trap:$trap", "A thinking habit that shows up often: ${Tagger.trapLabels[trap] ?: trap}.")
            }

    /**
     * What the person keeps writing about in their own journal, even when no one else is in it:
     * the topics in at least [NOTE_TOPIC_MIN] notes and in at least a third of them, at most two.
     */
    private fun noteTopics(notes: List<NoteReading>): List<Found> {
        if (notes.size < NOTE_TOPIC_MIN) return emptyList()
        return notes.flatMap { it.tags.themes.distinct() }.groupingBy { it }.eachCount()
            .filter { it.value >= NOTE_TOPIC_MIN && it.value * 3 >= notes.size }
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(2)
            .map { (theme, _) -> Found("pattern:note-topic:$theme", "Something you keep writing about in your journal: ${Tagger.themeLabels[theme] ?: theme}.") }
    }

    private const val NOTE_TOPIC_MIN = 3

    /**
     * Topics in the journal that come on days that ran more or less stressed than usual, by the
     * day's check-ins and answers. Notes carry no stress rating of their own.
     */
    private fun noteStress(state: JournalState, notes: List<NoteReading>): List<Found> {
        val stress = notes.map { it.day }.distinct().mapNotNull { d -> Feelings.dayStress(state, d)?.let { d to it } }.toMap()
        if (stress.size < NOTE_TOPIC_MIN * 2) return emptyList()
        val avg = stress.values.average()
        return notes.flatMap { it.tags.themes }.distinct().sorted().mapNotNull { theme ->
            val days = notes.filter { theme in it.tags.themes }.map { it.day }.distinct().filter { it in stress }
            if (days.size < NOTE_TOPIC_MIN || days.size == stress.size) return@mapNotNull null
            val s = days.map { stress.getValue(it) }.average()
            val label = Tagger.themeLabels[theme] ?: theme
            when {
                s >= avg + 0.8 -> Found("pattern:note-stress-high:$theme", "Stress tends to run higher on days you write about $label.")
                s <= avg - 0.8 -> Found("pattern:note-stress-low:$theme", "Stress tends to be lower on days you write about $label.")
                else -> null
            }
        }
    }

    private fun practices(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Found> =
        state.practiceLogs.filter { it.day > today - WINDOW_DAYS * 2 && it.day <= today && it.helped != null }
            .groupBy { it.practiceId }
            .mapNotNull { (id, logs) ->
                if (logs.size < 2) return@mapNotNull null
                val title = library[id]?.title ?: return@mapNotNull null
                val avg = logs.mapNotNull { it.helped }.average()
                when {
                    avg >= 4.0 -> Found("pattern:practice-helps:$id", "\"$title\" tends to help you.")
                    avg <= 2.0 -> Found("pattern:practice-meh:$id", "\"$title\" doesn't seem to help you much.")
                    else -> null
                }
            }

    /** Approaches that landed several times lately. One good prompt isn't a pattern yet. */
    private fun approaches(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Found> {
        val lately = state.entries.filter { it.day > today - WINDOW_DAYS * 2 && it.day <= today && it.landed != null }
        val (landed, _) = Journal.approachFeedback(state.copy(entries = lately), library)
        val often = lately.filter { it.landed == true }.groupingBy { library[it.promptId]?.approach }.eachCount()
        return landed.filter { (often[it] ?: 0) >= MIN_ENTRIES }.map { Found("pattern:approach:$it", "Prompts based on ${approachLabel(it)} tend to land for you.") }
    }

    // ---- Keeping patterns current ----------------------------------------------------------

    enum class Trend(val label: String) { STRONGER("Getting stronger"), STEADY("Steady"), NEW("New lately"), ON_AND_OFF("Comes and goes"), FADING("Fading") }

    /** A pattern fact with whether it held in each of the last [WEEKS] weeks (oldest first). */
    data class Living(val fact: ProfileFact, val weeks: List<Boolean>, val trend: Trend, val askStillTrue: Boolean) {
        val held: Int get() = weeks.count { it }
    }

    const val WEEKS = 8
    private const val KEEP_PREFIX = "keep:"

    /** Rechecks every pattern the person still has, week by week. */
    fun living(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Living> {
        val facts = state.profile.activeFacts().filter { it.source == FactSource.PATTERN }
        if (facts.isEmpty()) return emptyList()
        val byWeek = (WEEKS - 1 downTo 0).map { w -> find(state, library, today - 7L * w).map { it.id }.toSet() }
        return facts.map { f ->
            val weeks = byWeek.map { f.id in it }
            val recent = weeks.takeLast(4).count { it }
            val older = weeks.take(4).count { it }
            val trend = when {
                recent == 0 || (recent <= 1 && older >= 3) -> Trend.FADING
                recent > older && recent >= 3 -> Trend.STRONGER
                recent >= 3 -> Trend.STEADY
                older == 0 -> Trend.NEW
                else -> Trend.ON_AND_OFF
            }
            val kept = state.shown[KEEP_PREFIX + f.id]
            val ask = weeks.takeLast(5).none { it } && today - f.day >= 35 && (kept == null || today - kept > 60)
            Living(f, weeks, trend, ask)
        }.sortedWith(compareBy<Living> { it.trend.ordinal }.thenByDescending { it.held })
    }

    /** The person says a pattern still fits, even though it hasn't shown up lately. */
    fun keep(state: JournalState, factId: String, today: Long): JournalState =
        Journal.markShown(ProfileLogic.setFactStatus(state, factId, FactStatus.CONFIRMED), KEEP_PREFIX + factId, today)

    fun letFade(state: JournalState, factId: String): JournalState = ProfileLogic.setFactStatus(state, factId, FactStatus.REMOVED)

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
        "slow-breathing" to "paced breathing",
    )
}
