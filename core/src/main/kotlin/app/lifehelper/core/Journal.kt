package app.lifehelper.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the tagger (model or rules) pulled out of one entry. */
@Serializable
data class EntryTags(
    val people: List<String> = emptyList(),
    val emotions: List<String> = emptyList(),
    val themes: List<String> = emptyList(),
    val traps: List<String> = emptyList(),
    val tone: Tone? = null,
    val byModel: Boolean = false,
    /** True once the person has looked at and accepted or edited the tags. */
    val confirmed: Boolean = false,
)

/** One answered prompt, with the check-in it came with. */
@Serializable
data class Entry(
    val id: String,
    val day: Long,
    val createdAt: Long,
    val promptId: String,
    val mood: Int,
    val stress: Int,
    val personRole: PersonRole? = null,
    val personName: String? = null,
    val choice: String? = null,
    val text: String = "",
    val reflection: String? = null,
    val landed: Boolean? = null,
    val tags: EntryTags? = null,
    /** Which wording was shown: 0 is the main text, then the variants in order. */
    val variant: Int = 0,
    /** Set when this answers a follow-up on an earlier entry. */
    val followUpOf: String? = null,
    /** False when nothing was checked in before answering, so [mood] or [stress] is only a stand-in. */
    val moodKnown: Boolean = true,
    val stressKnown: Boolean = true,
)

@Serializable
data class PracticeLog(
    val practiceId: String,
    val day: Long,
    val createdAt: Long,
    /** 1 to 5, how much it helped; null if not rated. */
    val helped: Int? = null,
)

/** Everything the app stores. Saved as one encrypted JSON document. */
@Serializable
data class JournalState(
    val version: Int = 1,
    val entries: List<Entry> = emptyList(),
    val practiceLogs: List<PracticeLog> = emptyList(),
    /** Library item id to the last day it was shown. */
    val shown: Map<String, Long> = emptyMap(),
    val profile: Profile = Profile(),
    val settings: Settings = Settings(),
    val weeklyNotes: List<WeeklyNote> = emptyList(),
    /** One-tap mood logs from widgets and notifications. */
    val moodLogs: List<MoodLog> = emptyList(),
    /** Check-ins on the feeling grid, as many a day as wanted. */
    val feelings: List<FeelingCheck> = emptyList(),
    val panics: List<PanicLog> = emptyList(),
    /** Urges to eat looked at with the Urge to eat tool. */
    val eatUrges: List<EatUrge> = emptyList(),
    val thoughtRecords: List<ThoughtRecord> = emptyList(),
    val unpacks: List<Unpack> = emptyList(),
    /** Conversation cards starred with "Save to my list", as deck:index. */
    val savedCards: List<String> = emptyList(),
    /** Questions sent to a partner, with their answers once typed in. */
    val partnerQuestions: List<PartnerQuestion> = emptyList(),
    /** Worry map ratings and the reasons behind its gaps. */
    val worry: WorryState = WorryState(),
    /** Links from the person's own journal notes, read on the PC. */
    val journalLinks: List<JournalLink> = emptyList(),
    /** What each journal note on the PC is about, whether or not it mentions anyone. */
    val noteReadings: List<NoteReading> = emptyList(),
    /** Minutes by group for each finished day, from the person's location app, read on the PC. */
    val timeDays: List<TimeDay> = emptyList(),
    /** The body's stress signs by day, from the person's health dashboard, read on the PC. */
    val healthDays: List<HealthDay> = emptyList(),
)

@Serializable
data class MoodLog(val day: Long, val createdAt: Long, val mood: Int, val source: String = "widget") {
    init { require(mood in 1..5) }
}

@Serializable
data class Settings(
    /** Use Gemini Nano on the phone for tags, reflections and a second safety check. */
    val useOnDeviceModel: Boolean = true,
    /** Widgets hide prompts and numbers. */
    val widgetPrivate: Boolean = false,
    val reminders: ReminderSettings = ReminderSettings(),
    /** An answer in one profile also leaves a lighter clue in the profiles related to it. */
    val answersTravel: Boolean = true,
    /** Tools pinned to the top of the Tools tab and kept within reach on the PC's Today screen, in the order pinned. */
    val pinnedTools: List<String> = emptyList(),
    /** Tools opened most recently, newest first, for "Recently used". */
    val recentTools: List<String> = emptyList(),
)

object Journal {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun encode(state: JournalState): String = json.encodeToString(JournalState.serializer(), state)
    fun decode(text: String): JournalState = json.decodeFromString(JournalState.serializer(), text)

    fun addEntry(state: JournalState, entry: Entry): JournalState =
        state.copy(entries = state.entries + entry, shown = state.shown + (entry.promptId to entry.day))

    fun updateEntry(state: JournalState, id: String, change: (Entry) -> Entry): JournalState =
        state.copy(entries = state.entries.map { if (it.id == id) change(it) else it })

    fun logMood(state: JournalState, log: MoodLog): JournalState =
        state.copy(moodLogs = state.moodLogs + log)

    /** Latest mood for a day from feeling check-ins, entries or one-tap logs. */
    fun moodToday(state: JournalState, today: Long): Int? =
        listOfNotNull(
            state.entries.filter { it.day == today && it.moodKnown }.maxByOrNull { it.createdAt }?.let { it.createdAt to it.mood },
            state.moodLogs.filter { it.day == today }.maxByOrNull { it.createdAt }?.let { it.createdAt to it.mood },
            state.feelings.filter { it.day == today }.maxByOrNull { it.createdAt }?.let { it.createdAt to it.mood },
        ).maxByOrNull { it.first }?.second

    /** Saves or replaces the note for that week. */
    fun saveWeeklyNote(state: JournalState, note: WeeklyNote): JournalState =
        state.copy(weeklyNotes = state.weeklyNotes.filterNot { it.weekEnd == note.weekEnd } + note)

    /** The intention from the most recent note in the last 14 days, if any. */
    fun currentIntention(state: JournalState, today: Long): String? =
        state.weeklyNotes.filter { it.weekEnd > today - 14 && !it.intention.isNullOrBlank() }
            .maxByOrNull { it.weekEnd }?.intention

    fun deleteEntry(state: JournalState, id: String): JournalState =
        state.copy(entries = state.entries.filterNot { it.id == id })

    fun logPractice(state: JournalState, log: PracticeLog): JournalState =
        state.copy(practiceLogs = state.practiceLogs + log)

    /** Takes back one just logged by mistake. */
    fun unlogPractice(state: JournalState, log: PracticeLog): JournalState =
        state.copy(practiceLogs = state.practiceLogs - log)

    fun markShown(state: JournalState, itemId: String, day: Long): JournalState =
        state.copy(shown = state.shown + (itemId to day))

    fun entriesForDay(state: JournalState, day: Long): List<Entry> = state.entries.filter { it.day == day }

    /** Newest first. */
    fun history(state: JournalState): List<Entry> = state.entries.sortedByDescending { it.createdAt }

    /** Whether a daily prompt was answered that day. A follow-up on an older answer doesn't count. */
    fun promptAnswered(state: JournalState, day: Long): Boolean =
        state.entries.any { it.day == day && it.followUpOf == null }

    /** The day of every quick question and worry map answer: the ones that need no writing. */
    private fun quickAnswerDays(state: JournalState): List<Long> =
        state.profile.answers.map { it.day } + state.profile.answerHistory.map { it.day } +
            state.worry.ratings.map { it.day } + state.worry.whys.map { it.day }

    fun quickAnswers(state: JournalState, days: LongRange): Int = quickAnswerDays(state).count { it in days }

    /** Whether any of the day's questions was answered: written, quick, worry map or follow-up. */
    fun anythingAnswered(state: JournalState, day: Long): Boolean =
        state.entries.any { it.day == day } || quickAnswers(state, day..day) > 0

    /** Days in the range with a feeling check-in or any answer. */
    fun daysActive(state: JournalState, days: LongRange): Int =
        (state.entries.map { it.day } + state.feelings.map { it.day } + quickAnswerDays(state)).filter { it in days }.toSet().size

    /** Distinct days with a feeling check-in or any answer in the 7 days ending today. */
    fun daysCheckedInThisWeek(state: JournalState, today: Long): Int = daysActive(state, (today - 6)..today)

    /** Approaches the person marked as landing more often than not, and ones that mostly missed. */
    fun approachFeedback(state: JournalState, library: Map<String, LibraryItem>): Pair<Set<String>, Set<String>> {
        val byApproach = state.entries.filter { it.landed != null }
            .groupBy { library[it.promptId]?.approach }
            .filterKeys { it != null }
        val landed = byApproach.filter { (_, es) -> es.count { it.landed == true } > es.count { it.landed == false } }.keys
        val missed = byApproach.filter { (_, es) ->
            val no = es.count { it.landed == false }
            no >= 2 && no > es.count { it.landed == true }
        }.keys
        return landed.filterNotNull().toSet() to missed.filterNotNull().toSet()
    }

    /**
     * Themes from the prompts answered, the tags found, and feeling check-ins (their context tags,
     * words and "what's underneath") in the last [days] days.
     */
    fun recentThemes(state: JournalState, library: Map<String, LibraryItem>, today: Long, days: Int = 14): Set<String> =
        (
            state.entries.filter { it.day > today - days }
                .flatMap { (library[it.promptId]?.themes ?: emptyList()) + (it.tags?.themes ?: emptyList()) } +
                state.feelings.filter { it.day > today - days }.flatMap(::checkThemes) +
                JournalNotes.readingsIn(state, (today - days + 1)..today).flatMap { it.tags.themes }
            ).toSet()

    /** Themes a feeling check-in points to. */
    fun checkThemes(c: FeelingCheck): List<String> =
        c.tags.mapNotNull { tagThemes[it] } +
            listOfNotNull(c.underneath?.let { underneathThemes[it] }, c.word?.let { wordThemes[it] }) +
            (if (c.body.isNotEmpty() && c.pleasant < 0) listOf("body") else emptyList())

    private val tagThemes = mapOf(
        "Work stress" to "work-stress", "Busy day" to "energy", "Noise or crowds" to "sensory",
        "Slept badly" to "energy", "Social time" to "connection", "Unwell or sore" to "body",
    )
    private val underneathThemes = mapOf(
        "Not mattering" to "feeling-unheard", "Unheard" to "feeling-unheard", "Unappreciated" to "needs",
        "Lonely" to "connection", "Alone with it" to "connection", "Rejected" to "connection",
        "Tired" to "energy", "Overloaded" to "energy", "Not enough" to "self-criticism", "Hurt" to "needs",
    )
    private val wordThemes = mapOf(
        "Angry" to "conflict", "Frustrated" to "conflict", "Irritated" to "conflict", "Resentful" to "conflict",
        "Overwhelmed" to "energy", "Drained" to "energy", "Lonely" to "connection", "Hurt" to "needs",
        "Ashamed" to "self-criticism", "Guilty" to "self-criticism",
    )

    /** Builds what the matcher needs from saved data plus today's check-in. */
    fun matchContext(
        state: JournalState,
        library: List<LibraryItem>,
        today: Long,
        stress: Int?,
        personRole: PersonRole?,
        hour: Int? = null,
    ): MatchContext {
        val byId = library.associateBy { it.id }
        val (landed, missed) = approachFeedback(state, byId)
        return MatchContext(
            profileThemes = ProfileThemes.from(state, byId, today),
            focusThemes = state.profile.focusThemes(),
            recentThemes = recentThemes(state, byId, today, days = 7),
            landedApproaches = landed,
            notForMeApproaches = missed,
            lastShownDay = state.shown,
            today = today,
            stress = stress,
            personRole = personRole,
            maxDepth = Variety.maxDepth(state, byId),
            hour = hour,
            dayShapes = TimeSpent.shapes(state, today) + Health.shapes(state, today),
        )
    }
}
