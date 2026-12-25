package app.lifehelper.core

/**
 * A ranking of the 34 CliftonStrengths (StrengthsFinder) themes that the person entered from
 * their own report. A real result, shown apart from the app's own Strengths estimate. The theme
 * names label the person's result; the descriptions are our own words.
 */
object StrengthsFinder {
    data class Theme(val key: String, val name: String, val domain: String, val line: String, val links: List<String> = emptyList(), val traits: List<String> = emptyList())

    val domains = listOf("Executing", "Influencing", "Relationship Building", "Strategic Thinking")

    private fun t(name: String, domain: String, line: String, vararg links: String, traits: List<String>) =
        Theme(name.lowercase().replace(' ', '-'), name, domain, line, links.toList(), traits)

    val themes: List<Theme> = listOf(
        t("Achiever", "Executing", "Needs to get a lot done, every day.", traits = listOf("Restless on a day with nothing done", "Has a lot of stamina", "Can find it hard to rest")),
        t("Arranger", "Executing", "Juggles people and pieces to find the best setup.", traits = listOf("Good in a busy, changing situation", "Shuffles roles to get the best fit", "Flexible about how, firm about the result")),
        t("Belief", "Executing", "Guided by a few deep, lasting values.", traits = listOf("Steady because of core values", "Wants work to mean something", "Can be inflexible when values are at stake")),
        t("Consistency", "Executing", "Wants the same rules and fair treatment for everyone.", "val.fairness", traits = listOf("Treats people the same", "Likes clear rules", "Dislikes favouritism")),
        t("Deliberative", "Executing", "Careful and thorough; spots the risks before deciding.", traits = listOf("Thinks before acting", "Anticipates obstacles", "Slow to trust and to decide, but careful")),
        t("Discipline", "Executing", "Likes routine, order and structure.", traits = listOf("Creates structure", "Likes predictable routines", "Thrown by sudden changes")),
        t("Focus", "Executing", "Sets a direction and keeps on track.", traits = listOf("Prioritises well", "Gets impatient with detours", "Keeps a group on course")),
        t("Responsibility", "Executing", "Owns what they say they'll do.", traits = listOf("Keeps commitments", "Feels bad about letting people down", "Can take on too much")),
        t("Restorative", "Executing", "Drawn to fixing what's broken.", traits = listOf("Enjoys troubleshooting", "Energised by a problem", "Can focus on what's wrong over what's right")),
        t("Activator", "Influencing", "Turns talk into action and gets things started.", traits = listOf("Impatient to begin", "Learns by doing", "Can jump in too soon")),
        t("Command", "Influencing", "Takes charge and is comfortable with tension.", traits = listOf("Says what others won't", "Steady in a crisis", "Can seem forceful")),
        t("Communication", "Influencing", "Puts thoughts into words easily.", traits = listOf("Good storyteller", "Finds the right words", "Enjoys explaining and presenting")),
        t("Competition", "Influencing", "Measures progress against others and wants to win.", "val.achievement", traits = listOf("Driven by comparison", "Loves to win", "Can take losing hard")),
        t("Maximizer", "Influencing", "Turns good into great.", traits = listOf("Focuses on strengths, not fixing weaknesses", "Has high standards", "Bored by the average")),
        t("Self-Assurance", "Influencing", "Trusts their own judgement.", traits = listOf("Confident in their own decisions", "Steady under uncertainty", "Can seem not to need others' views")),
        t("Significance", "Influencing", "Wants to make a mark and be recognised.", "val.status", traits = listOf("Wants to be seen as capable", "Aims high", "Sensitive to being overlooked")),
        t("Woo", "Influencing", "Loves meeting new people and winning them over.", traits = listOf("Starts conversations easily", "Builds a wide network", "Enjoys breaking the ice")),
        t("Adaptability", "Relationship Building", "Goes with the flow and takes things as they come.", "type.jp", traits = listOf("Lives in the moment", "Calm when plans change", "Can dislike long-term planning")),
        t("Connectedness", "Relationship Building", "Sees links between people and events.", traits = listOf("Believes things happen for a reason", "Sees how people link together", "Builds bridges")),
        t("Developer", "Relationship Building", "Sees and nurtures growth in others.", traits = listOf("Spots small improvements", "Patient with people learning", "Enjoys coaching")),
        t("Empathy", "Relationship Building", "Senses what others feel.", traits = listOf("Picks up on unspoken feelings", "Helps people put feelings into words", "Can absorb others' moods")),
        t("Harmony", "Relationship Building", "Looks for agreement and common ground.", traits = listOf("Avoids needless conflict", "Looks for practical agreement", "May hold back their own view")),
        t("Includer", "Relationship Building", "Makes sure no one's left out.", traits = listOf("Notices who's on the outside", "Widens the circle", "Accepting of others")),
        t("Individualization", "Relationship Building", "Notices what makes each person unique.", traits = listOf("Tailors how they treat each person", "Good at matching people to roles", "Dislikes generalising about people")),
        t("Positivity", "Relationship Building", "Brings energy and good spirits.", traits = listOf("Lifts the mood", "Generous with praise", "Can find gloom hard to be around")),
        t("Relator", "Relationship Building", "Prefers deep bonds with a few people.", traits = listOf("Values close, trusted friends", "Shares themselves once trust is there", "Slow to open up to new people")),
        t("Analytical", "Strategic Thinking", "Looks for causes and evidence.", traits = listOf("Asks for proof", "Spots patterns in data", "Can seem sceptical")),
        t("Context", "Strategic Thinking", "Looks to the past to understand the present.", traits = listOf("Studies history to understand now", "Learns from what has worked", "Needs background before deciding")),
        t("Futuristic", "Strategic Thinking", "Inspired by what could be.", traits = listOf("Paints a picture of what could be", "Energises others with a vision", "Can be impatient with the present")),
        t("Ideation", "Strategic Thinking", "Fascinated by ideas and new connections.", traits = listOf("Loves a fresh idea", "Connects things that seem unrelated", "Bored by routine")),
        t("Input", "Strategic Thinking", "Collects information and things of interest.", "val.learning", traits = listOf("Curious about many things", "Collects facts, books or objects", "Keeps things that might be useful")),
        t("Intellection", "Strategic Thinking", "Enjoys thinking for its own sake.", traits = listOf("Enjoys time alone to think", "Likes deep conversations", "Can seem lost in thought")),
        t("Learner", "Strategic Thinking", "Loves the process of learning.", "val.learning", traits = listOf("Enjoys the process of getting better", "Picks up new things quickly", "Excited by a new subject")),
        t("Strategic", "Strategic Thinking", "Sees the paths ahead and picks the best one.", traits = listOf("Sees patterns where others see a mess", "Plays out 'what if' quickly", "Finds a way around obstacles")),
    )

    val byKey: Map<String, Theme> = themes.associateBy { it.key }

    fun dimId(key: String): String = "sf.$key"

    fun themeOf(dimId: String): Theme? = byKey[dimId.removePrefix("sf.")]

    /** How strongly the report counts as a starting point, against about 1 for each answer. */
    const val REPORT_WEIGHT = 4.0

    /** Where a rank sits on a theme's spectrum: number 1 near the top, the last near the bottom. */
    fun rankValue(rank: Int, of: Int): Int = if (of <= 1) 90 else (92 - (rank - 1) * 84.0 / (of - 1)).toInt()

    /** The rank the report gave a theme, if entered. */
    fun reportRank(state: JournalState, dimId: String): Int? =
        state.profile.themeRanks.indexOf(dimId.removePrefix("sf.")).takeIf { it >= 0 }?.plus(1)

    /** Themes in the person's order, strongest first. */
    fun ranked(state: JournalState): List<Theme> = state.profile.themeRanks.mapNotNull { byKey[it] }

    /** Adds a theme as the next rank, or takes it out (later ones move up). */
    fun toggle(state: JournalState, key: String, today: Long): JournalState {
        val p = state.profile
        val next = if (key in p.themeRanks) p.themeRanks - key else p.themeRanks + key
        return state.copy(profile = p.copy(themeRanks = next, themesDay = if (next.isEmpty()) null else p.themesDay ?: today))
    }

    fun clear(state: JournalState): JournalState =
        state.copy(profile = state.profile.copy(themeRanks = emptyList(), themesDay = null))

    /**
     * Reads a ranking from pasted text: either "1 Harmony" style lines, or theme names one per
     * line in order. Unknown lines are skipped.
     */
    fun parse(text: String): List<String> {
        val names = themes.associateBy { norm(it.name) }
        val numbered = mutableListOf<Pair<Int, String>>()
        val plain = mutableListOf<String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val lead = Regex("^(\\d{1,2})[.):\\s-]+(.+)$").find(line)
            val trail = Regex("^(.+?)[\\s:.-]+(\\d{1,2})$").find(line)
            val m = lead?.let { it.groupValues[1] to it.groupValues[2] } ?: trail?.let { it.groupValues[2] to it.groupValues[1] }
            if (m != null) {
                val theme = names[norm(m.second)] ?: continue
                numbered += m.first.toInt() to theme.key
            } else {
                names[norm(line)]?.let { plain += it.key }
            }
        }
        val ordered = if (numbered.isNotEmpty()) numbered.sortedBy { it.first }.map { it.second } else plain
        return ordered.distinct()
    }

    fun importText(state: JournalState, text: String, today: Long): Pair<JournalState, Int> {
        val found = parse(text)
        if (found.isEmpty()) return state to 0
        return state.copy(profile = state.profile.copy(themeRanks = found, themesDay = state.profile.themesDay ?: today)) to found.size
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetter() }

    /**
     * The ranking as a starting clue on each theme (weighted, so new answers move it gradually),
     * plus lighter clues on other lenses for the top ten and bottom ten.
     */
    fun clues(state: JournalState): List<Clue> {
        val day = state.profile.themesDay ?: return emptyList()
        val ranked = ranked(state)
        val n = ranked.size
        return ranked.flatMapIndexed { i, theme ->
            val rank = i + 1
            val text = "StrengthsFinder report: ${theme.name} is number $rank of $n."
            val own = Clue("sf:${theme.key}:${dimId(theme.key)}", dimId(theme.key), rankValue(rank, maxOf(n, 34)), day, ClueSource.STRENGTHS_REPORT, text, REPORT_WEIGHT)
            val value = when {
                rank <= 5 -> 85
                rank <= 10 -> 75
                n >= 30 && rank > n - 10 -> 25
                else -> null
            }
            listOf(own) + (value?.let { v -> theme.links.map { dim -> Clue("sf:${theme.key}:$dim", dim, v, day, ClueSource.STRENGTHS_REPORT, text, 1.0, borrowedFrom = Lens.STRENGTHS) } } ?: emptyList())
        }
    }

    fun guide(): LensGuide = LensGuide(
        lens = Lens.STRENGTHS,
        intro = "StrengthsFinder (now called CliftonStrengths) ranks 34 talent themes from your strongest to your least strong. The idea is to build on your top themes rather than fix the bottom ones. These short descriptions are our own summary, not the official wording.",
        typesHeading = "The 34 themes in four groups",
        types = themes.map { TypeInfo(dimId(it.key), it.name, it.line, it.traits, it.domain) },
        differences = listOf(
            "Executing themes are about making things happen.",
            "Influencing themes are about taking charge, speaking up and moving others.",
            "Relationship Building themes are about holding people together.",
            "Strategic Thinking themes are about taking in information and thinking through what could be.",
            "Your top five or ten matter most. Low themes aren't weaknesses, just less natural ways for you.",
        ),
        evidence = "A widely used commercial assessment. The ranking you entered stays as a record; the app's reading starts there and moves only as your answers pull it.",
    )
}
