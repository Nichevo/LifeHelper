package app.lifehelper.core

import kotlin.random.Random

/**
 * What the home-screen widgets show. Never includes anything the person wrote,
 * except the weekly intention they chose, and that is hidden in private mode.
 */
data class WidgetSummary(
    val private: Boolean,
    val checkedIn: Boolean,
    /** Days in the last 7 with a feeling check-in or an answered prompt. */
    val daysThisWeek: Int,
    val checkInsToday: Int,
    val checkInsWeek: Int,
    /** Today's suggested prompt id and text from the library. Null once answered. */
    val promptId: String?,
    val promptText: String?,
    val moodToday: Int?,
    /** Where the latest feeling check-in today sits on the grid. */
    val quadrantToday: Quadrant?,
    /** Today's check-ins on the grid in time order, as (energy, pleasant) from -100 to 100. Spots only, no words or notes. */
    val pathToday: List<Pair<Int, Int>> = emptyList(),
    /** Feeling check-ins in the last 7 days in each area of the grid, in the order of [Quadrant]. */
    val quadrantsWeek: List<Int> = List(Quadrant.entries.size) { 0 },
    /** Average stress for each of the last 7 days, oldest first. Null where nothing was logged. */
    val weekStress: List<Double?>,
    val avgMood: Double?,
    val avgStress: Double?,
    val intention: String?,
) {
    companion object {
        /**
         * Seeded by the day so the widget and the app agree. [hour] keeps end-of-day
         * prompts out of the morning; null ignores the time of day.
         */
        fun todaysPrompt(state: JournalState, library: List<LibraryItem>, today: Long, hour: Int? = null): LibraryItem? {
            val answered = Journal.entriesForDay(state, today).filter { it.followUpOf == null }.map { it.promptId }.toSet()
            return Matcher(Random(today))
                .rank(library, Journal.matchContext(state, library, today, stress = null, personRole = null, hour = hour))
                .firstOrNull { it.item.id !in answered }?.item
        }

        fun build(state: JournalState, library: List<LibraryItem>, today: Long, hour: Int? = null): WidgetSummary {
            val private = state.settings.widgetPrivate
            val checkedIn = Journal.promptAnswered(state, today)
            val prompt = if (checkedIn) null else todaysPrompt(state, library, today, hour)
            val weekStress = (today - 6..today).map { d -> Feelings.dayStress(state, d) }
            val weekFeelings = state.feelings.filter { it.day in (today - 6)..today }
            // Averaged by day, as on the Week tab, so both show the same numbers.
            val moods = (today - 6..today).mapNotNull { d -> Feelings.dayMood(state, d) }
            val stresses = weekStress.filterNotNull()
            return WidgetSummary(
                private = private,
                checkedIn = checkedIn,
                daysThisWeek = Journal.daysCheckedInThisWeek(state, today),
                checkInsToday = weekFeelings.count { it.day == today },
                checkInsWeek = weekFeelings.size,
                promptId = prompt?.id,
                // The same wording the app will open with.
                promptText = prompt?.let { Variety.text(it, Variety.wordingIndex(state, it)) },
                moodToday = Journal.moodToday(state, today),
                quadrantToday = Feelings.latestToday(state, today)?.quadrant,
                pathToday = Feelings.dayPath(state, today).map { it.energy to it.pleasant },
                quadrantsWeek = Quadrant.entries.map { q -> weekFeelings.count { it.quadrant == q } },
                weekStress = weekStress,
                avgMood = moods.takeIf { it.isNotEmpty() }?.average(),
                avgStress = stresses.takeIf { it.isNotEmpty() }?.average(),
                intention = Journal.currentIntention(state, today),
            )
        }
    }
}
