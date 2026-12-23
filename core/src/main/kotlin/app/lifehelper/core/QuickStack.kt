package app.lifehelper.core

/**
 * The day's questions on the Today screen, shown one at a time in a single card: one question
 * about you, one just for fun, and a follow-up on an older answer. Once those are done, more
 * can follow one after another. The written question sits apart, in a box you open.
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

        /** A worry map question: rate a risk, or look into a gap between worry and risk. */
        data class Worry(val question: WorryMap.Question) : Slot {
            override val item: LibraryItem = LibraryItem(
                id = "worry:" + question.risk.id,
                type = ItemType.QUICK_QUESTION,
                text = when (question) {
                    is WorryMap.Question.Rate -> question.risk.text
                    is WorryMap.Question.Why -> WorryMap.whyQuestion(question.point)
                },
                track = Track.STRESS,
                approach = "Worry map",
            )
        }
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

    fun build(state: JournalState, library: List<LibraryItem>, byId: Map<String, LibraryItem>, today: Long): Today {
        val followUp = Variety.dueFollowUp(state, byId, today)?.let { (e, item) -> Slot.FollowUp(e, item) }
        val aboutYou = ProfileLogic.nextQuickQuestion(state, library, today)?.let { Slot.AboutYou(it) }
        val forFun = ProfileLogic.nextQuickQuestion(state, library, today, lifestyle = true)?.let { Slot.JustForFun(it) }
        val worry = WorryMap.next(state, today)?.let { Slot.Worry(it) }
        // Profile-building questions first, then the worry map; a follow-up comes last.
        val waiting = listOfNotNull(aboutYou, forFun, worry, followUp)

        val done = listOf(
            Variety.followUpDoneToday(state, today),
            ProfileLogic.quickQuestionDoneToday(state, today),
            ProfileLogic.quickQuestionDoneToday(state, today, lifestyle = true),
            WorryMap.doneToday(state, today),
        ).count { it }
        val answeredToday = state.profile.answers.count { it.day == today } +
            state.entries.count { it.day == today && it.followUpOf != null } +
            state.worry.ratings.count { it.day == today } + state.worry.whys.count { it.day == today }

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

    /** Extras take turns: about you, just for fun, then the worry map, falling back to whichever is left. */
    private fun more(state: JournalState, library: List<LibraryItem>, today: Long, answeredToday: Int): Slot? {
        val about = { ProfileLogic.nextQuickQuestion(state, library, today, more = true)?.let { Slot.AboutYou(it) } }
        val fun_ = { ProfileLogic.nextQuickQuestion(state, library, today, lifestyle = true, more = true)?.let { Slot.JustForFun(it) } }
        val worry = { WorryMap.next(state, today, more = true)?.let { Slot.Worry(it) } }
        val order = listOf(about, fun_, worry)
        val start = answeredToday % order.size
        return (order.drop(start) + order.take(start)).firstNotNullOfOrNull { it() }
    }

    fun skip(state: JournalState, slot: Slot, today: Long): JournalState = when (slot) {
        is Slot.FollowUp -> Variety.skipFollowUp(state, slot.original.id, today)
        is Slot.Worry -> WorryMap.skip(state, slot.question, today)
        else -> ProfileLogic.skipQuickQuestion(state, slot.item, today)
    }

    /** "Done for now": the card folds to one line for the rest of the day. */
    fun pause(state: JournalState, today: Long): JournalState = Journal.markShown(state, PAUSED + today, today)

    fun resume(state: JournalState, today: Long): JournalState = state.copy(shown = state.shown - (PAUSED + today))


}
