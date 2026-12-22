package app.lifehelper.core

/**
 * The small questions on the Today screen, shown one at a time in a single card so the
 * main question stays the only big one: a follow-up on an older answer, one question about
 * you, and one just for fun. Once those are done, more can follow one after another.
 */
object QuickStack {
    sealed interface Slot {
        val item: LibraryItem

        /** A check-back on an answer from a few days ago. */
        data class FollowUp(val original: Entry, override val item: LibraryItem) : Slot

        /** A quick question that fills in a profile lens. */
        data class AboutYou(override val item: LibraryItem) : Slot

        /** A casual lifestyle question. */
        data class JustForFun(override val item: LibraryItem) : Slot
    }

    data class Today(
        /** The slot to show now, or null once the day's set is done. */
        val current: Slot?,
        /** 1-based place of [current] in the day's set. */
        val position: Int,
        /** How many quick questions the day's set holds: done plus still waiting. */
        val total: Int,
        val upNext: List<Slot>,
        /** The next extra question once the day's set is done, or null if nothing is left. */
        val more: Slot?,
        /** Quick answers given today, follow-ups included, extras too. */
        val answeredToday: Int,
        val paused: Boolean,
    )

    private const val PAUSED = "quick-paused:"
    private const val REFLECT_SKIPPED = "reflect-skipped:"

    fun build(state: JournalState, library: List<LibraryItem>, byId: Map<String, LibraryItem>, today: Long): Today {
        val followUp = Variety.dueFollowUp(state, byId, today)?.let { (e, item) -> Slot.FollowUp(e, item) }
        val aboutYou = ProfileLogic.nextQuickQuestion(state, library, today)?.let { Slot.AboutYou(it) }
        val forFun = ProfileLogic.nextQuickQuestion(state, library, today, lifestyle = true)?.let { Slot.JustForFun(it) }
        val waiting = listOfNotNull(followUp, aboutYou, forFun)

        val done = listOf(
            Variety.followUpDoneToday(state, today),
            ProfileLogic.quickQuestionDoneToday(state, today),
            ProfileLogic.quickQuestionDoneToday(state, today, lifestyle = true),
        ).count { it }
        val answeredToday = state.profile.answers.count { it.day == today } +
            state.entries.count { it.day == today && it.followUpOf != null }

        return Today(
            current = waiting.firstOrNull(),
            position = done + 1,
            total = done + waiting.size,
            upNext = waiting.drop(1),
            more = if (waiting.isEmpty()) more(state, library, today, answeredToday) else null,
            answeredToday = answeredToday,
            paused = (PAUSED + today) in state.shown,
        )
    }

    /** Extras alternate between about-you and just-for-fun, falling back to whichever is left. */
    private fun more(state: JournalState, library: List<LibraryItem>, today: Long, answeredToday: Int): Slot? {
        val about = { ProfileLogic.nextQuickQuestion(state, library, today, more = true)?.let { Slot.AboutYou(it) } }
        val fun_ = { ProfileLogic.nextQuickQuestion(state, library, today, lifestyle = true, more = true)?.let { Slot.JustForFun(it) } }
        return if (answeredToday % 2 == 0) about() ?: fun_() else fun_() ?: about()
    }

    fun skip(state: JournalState, slot: Slot, today: Long): JournalState = when (slot) {
        is Slot.FollowUp -> Variety.skipFollowUp(state, slot.original.id, today)
        else -> ProfileLogic.skipQuickQuestion(state, slot.item, today)
    }

    /** "Done for now": the card folds to one line for the rest of the day. */
    fun pause(state: JournalState, today: Long): JournalState = Journal.markShown(state, PAUSED + today, today)

    fun resume(state: JournalState, today: Long): JournalState = state.copy(shown = state.shown - (PAUSED + today))

    /** Skipping the written question moves the card on to the quick ones for the rest of the day. */
    fun skipReflect(state: JournalState, today: Long): JournalState = Journal.markShown(state, REFLECT_SKIPPED + today, today)

    fun reflectSkipped(state: JournalState, today: Long): Boolean = (REFLECT_SKIPPED + today) in state.shown

    fun unskipReflect(state: JournalState, today: Long): JournalState = state.copy(shown = state.shown - (REFLECT_SKIPPED + today))
}
