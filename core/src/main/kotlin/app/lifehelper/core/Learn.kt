package app.lifehelper.core

/** Picks a learn card that fits what the person is working on and hasn't seen lately. */
object Learn {
    const val REST_DAYS = 30

    fun pick(state: JournalState, library: List<LibraryItem>, today: Long): LibraryItem? {
        val cards = library.filter { it.type == ItemType.LEARN }
        val wanted = state.profile.focusThemes() + Journal.recentThemes(state, library.associateBy { it.id }, today, days = 7)
        return cards.filter { c -> state.shown[c.id]?.let { today - it >= REST_DAYS } ?: true }
            .maxWithOrNull(
                compareBy<LibraryItem> { c -> c.themes.count { it in wanted } }
                    .thenBy { c -> if (state.shown.containsKey(c.id)) 0 else 1 }
                    .thenByDescending { c -> state.shown[c.id] ?: Long.MIN_VALUE }
                    .thenByDescending { it.id },
            )
    }

    fun seenToday(state: JournalState, library: List<LibraryItem>, today: Long): Boolean =
        library.any { it.type == ItemType.LEARN && state.shown[it.id] == today }
}
