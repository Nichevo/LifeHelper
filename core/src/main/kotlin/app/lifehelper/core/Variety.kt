package app.lifehelper.core

/**
 * Keeps prompts feeling new: alternate wordings, deeper prompts that unlock with use,
 * and follow-ups a few days after an answer.
 */
object Variety {
    /** Answers in a track needed before depth 2 and depth 3 prompts appear there. */
    const val DEPTH_2_AFTER = 5
    const val DEPTH_3_AFTER = 15
    const val FOLLOW_UP_MIN_DAYS = 4L
    const val FOLLOW_UP_MAX_DAYS = 14L
    private const val FOLLOW_UP_SKIP = "fu-skip:"

    /** The wording to show next: the main text first, then each variant in turn. */
    fun wordingIndex(state: JournalState, item: LibraryItem): Int {
        val answered = state.entries.count { it.promptId == item.id && it.followUpOf == null }
        return answered % (item.variants.size + 1)
    }

    fun text(item: LibraryItem, variant: Int): String =
        if (variant <= 0) item.text else item.variants.getOrNull(variant - 1) ?: item.text

    /** The deepest prompt level open in each track, based on how much has been answered there. */
    fun maxDepth(state: JournalState, library: Map<String, LibraryItem>): Map<Track, Int> {
        val counts = state.entries.mapNotNull { library[it.promptId]?.track }.groupingBy { it }.eachCount()
        return Track.entries.associateWith { t ->
            val n = counts[t] ?: 0
            when {
                n >= DEPTH_3_AFTER -> 3
                n >= DEPTH_2_AFTER -> 2
                else -> 1
            }
        }
    }

    /** How many more answers until the next level in a track, or null at the top. */
    fun toNextLevel(state: JournalState, library: Map<String, LibraryItem>, track: Track): Int? {
        val n = state.entries.count { library[it.promptId]?.track == track }
        return when {
            n < DEPTH_2_AFTER -> DEPTH_2_AFTER - n
            n < DEPTH_3_AFTER -> DEPTH_3_AFTER - n
            else -> null
        }
    }

    /**
     * An earlier answer that is due a follow-up: 4 to 14 days old, its prompt has a follow-up
     * question, and it hasn't been followed up or skipped. At most one a day; oldest first.
     */
    fun dueFollowUp(state: JournalState, library: Map<String, LibraryItem>, today: Long): Pair<Entry, LibraryItem>? {
        if (followUpDoneToday(state, today)) return null
        val followed = state.entries.mapNotNull { it.followUpOf }.toSet()
        return state.entries
            .filter { it.followUpOf == null && it.id !in followed && (FOLLOW_UP_SKIP + it.id) !in state.shown }
            .filter { today - it.day in FOLLOW_UP_MIN_DAYS..FOLLOW_UP_MAX_DAYS }
            .sortedBy { it.createdAt }
            .firstNotNullOfOrNull { e -> library[e.promptId]?.takeIf { it.followUp != null }?.let { e to it } }
    }

    /** One follow-up a day: true once today's was answered or skipped. */
    fun followUpDoneToday(state: JournalState, today: Long): Boolean =
        state.entries.any { it.day == today && it.followUpOf != null } ||
            state.shown.any { (k, d) -> k.startsWith(FOLLOW_UP_SKIP) && d == today }

    fun skipFollowUp(state: JournalState, entryId: String, today: Long): JournalState =
        Journal.markShown(state, FOLLOW_UP_SKIP + entryId, today)
}
