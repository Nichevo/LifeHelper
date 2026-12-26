package app.lifehelper.core

import kotlinx.serialization.Serializable

/** What the person wants to work on. Each focus pulls in prompts with these themes. */
@Serializable
enum class FocusArea(val label: String, val themes: Set<String>) {
    STRESS("Handling stress", setOf("work-stress", "body", "energy")),
    CLOSENESS("Closeness with a partner", setOf("connection", "after-work")),
    NEEDS("Saying what I need", setOf("needs", "feeling-unheard", "communication")),
    CONFLICT("Handling conflict", setOf("conflict")),
    SELF_KINDNESS("Being kinder to myself", setOf("self-criticism")),
    VALUES("Living my values", setOf("values")),
    ENERGY("Energy and sensory load", setOf("energy", "sensory")),
}

@Serializable
data class Person(
    val id: String,
    val name: String,
    val role: PersonRole,
    /** A group of the person's own, such as a club. Null means the role is the group. */
    val category: String? = null,
)

/** Something added to the web by hand: a need, or a topic, optionally tied to a person. */
@Serializable
enum class WebItemKind { NEED, TOPIC }

@Serializable
data class WebItem(val id: String, val kind: WebItemKind, val label: String, val personId: String? = null)

/** A correction to a link in the web: its tone, or hiding it. */
@Serializable
data class LinkEdit(val from: String, val to: String, val tone: Tone? = null, val hidden: Boolean = false)

@Serializable
data class ProfileAnswer(
    val questionId: String,
    val area: ProfileArea,
    val day: Long,
    val choices: List<String>,
    /** Spectrum and grid answers, 0 to 100: where you usually sit (left to right). */
    val usual: Int? = null,
    /** Spectrums: the "it depends" band. Equal to usual when it doesn't depend. */
    val low: Int? = null,
    val high: Int? = null,
    /** Grids: bottom (0) to top (100). */
    val y: Int? = null,
)

@Serializable
enum class FactSource {
    QUICK_QUESTION, PATTERN, YOU,
    /** Pasted in from another app. */
    IMPORTED,
}

@Serializable
enum class FactStatus { NEW, CONFIRMED, REMOVED }

/** One thing the app knows about the person, which they can confirm, edit or remove. */
@Serializable
data class ProfileFact(
    val id: String,
    val text: String,
    val source: FactSource,
    val day: Long,
    val status: FactStatus = FactStatus.NEW,
    /** For quick-question facts: the area and the chosen answer, used to draw the web. */
    val area: ProfileArea? = null,
    val value: String? = null,
    val questionId: String? = null,
)

@Serializable
data class Profile(
    val focus: Set<FocusArea> = setOf(FocusArea.STRESS),
    val people: List<Person> = emptyList(),
    val answers: List<ProfileAnswer> = emptyList(),
    val facts: List<ProfileFact> = emptyList(),
    val areasOff: Set<ProfileArea> = emptySet(),
    val webItems: List<WebItem> = emptyList(),
    val linkEdits: List<LinkEdit> = emptyList(),
    /** Groups made by the person, kept even while empty. */
    val categories: List<String> = emptyList(),
    /** Earlier answers to questions answered again, to show how answers drift. */
    val answerHistory: List<ProfileAnswer> = emptyList(),
    /** The person's own wording for lines of the Reading; an empty text hides a line. */
    val readingEdits: Map<String, String> = emptyMap(),
    /** Your own settings and confirmations on the "How you lean" spectrums. */
    val lensEdits: List<LensEdit> = emptyList(),
    /** Clues you said don't fit. */
    val rejectedClues: Set<String> = emptySet(),
    val lensesOff: Set<Lens> = emptySet(),
    /** Words the tagger misread for this person, as "kind:label:cue". */
    val tagIgnores: Set<String> = emptySet(),
    /** Hogan report results the person entered: scale key to band. */
    val hogan: Map<String, HoganBand> = emptyMap(),
    /** When the Hogan reports were taken, in the person's own words (such as a year). */
    val hoganTaken: String? = null,
    /** The day the Hogan results were entered. */
    val hoganDay: Long? = null,
    /** StrengthsFinder theme keys in the person's order, strongest first. */
    val themeRanks: List<String> = emptyList(),
    /** The day the StrengthsFinder ranking was entered. */
    val themesDay: Long? = null,
    /** Topics where profiles pulled apart and you said which fits, one per topic. */
    val settledTopics: List<SettledTopic> = emptyList(),
) {
    fun focusThemes(): Set<String> = focus.flatMap { it.themes }.toSet()
    fun activeFacts(): List<ProfileFact> = facts.filter { it.status != FactStatus.REMOVED }
}

object ProfileLogic {

    fun areaLabel(area: ProfileArea): String = when (area) {
        ProfileArea.STRESS_SIGNALS -> "Stress signals"
        ProfileArea.RECHARGE -> "How you recharge"
        ProfileArea.SENSORY -> "Sensory comfort"
        ProfileArea.CONFLICT -> "Handling conflict"
        ProfileArea.CARE -> "Feeling cared for"
        ProfileArea.VALUES -> "Values"
        ProfileArea.FAMILY -> "Family patterns"
        ProfileArea.PERSONALITY -> "Personality"
        ProfileArea.CLOSENESS -> "Closeness"
        ProfileArea.INNER -> "Your inner world"
        ProfileArea.ROUTINES -> "Routines"
        ProfileArea.SLEEP -> "Sleep"
        ProfileArea.ENERGY_TIMES -> "Best times of day"
        ProfileArea.SOCIAL -> "Social life"
        ProfileArea.INTERESTS -> "Interests"
        ProfileArea.FOOD -> "Food"
        ProfileArea.MOVEMENT -> "Moving"
        ProfileArea.HOME -> "Home"
        ProfileArea.SCREENS -> "Screens"
        ProfileArea.WEEKENDS -> "Weekends"
        ProfileArea.LEARNING -> "Learning"
        ProfileArea.COMMUNICATION -> "Talking and messaging"
        ProfileArea.TRAVEL -> "Travel"
        ProfileArea.MUSIC -> "Music"
        ProfileArea.WORK_LIFE -> "Work and life"
    }

    /** Answers that say nothing about the person, so they add nothing to what the app knows. */
    private val noAnswer = setOf("Prefer not to say", "Not sure")

    /** What a tapped answer says about the person: the question's own lead-in, then the answer. */
    private fun factText(item: LibraryItem, choice: String): String =
        "${item.title ?: areaLabel(item.area!!)}: ${Wording.midSentence(choice)}"

    /** The same for a dot on a spectrum or grid. Null if the answer doesn't match the question's kind. */
    private fun scaledText(item: LibraryItem, answer: ProfileAnswer): String? {
        val label = item.title ?: item.text.trimEnd('…', '.', ' ')
        val usual = answer.usual ?: return null
        if (item.format == Format.GRID && answer.y != null && item.choices.size >= 4) {
            return "$label: ${spectrumPhrase(item.choices[0], item.choices[1], usual)}, and ${spectrumPhrase(item.choices[2], item.choices[3], answer.y)}"
        }
        if (item.format != Format.SPECTRUM || item.choices.size < 2) return null
        val depends = if ((answer.high ?: usual) - (answer.low ?: usual) >= 30) ", depends on the day" else ""
        return "$label: usually ${spectrumPhrase(item.choices[0], item.choices[1], usual)}$depends"
    }

    /**
     * Brings saved answers the person hasn't edited up to the question's current wording. Earlier
     * versions had one sentence per area, so some said the opposite of what was picked: "Quiet"
     * for "Which helps you feel settled?" was kept as "Wears you down: quiet".
     */
    fun refreshFacts(state: JournalState, library: Map<String, LibraryItem>): JournalState {
        val answers = state.profile.answers.associateBy { it.questionId }
        val facts = state.profile.facts.mapNotNull { f ->
            val item = f.questionId?.let { library[it] }
            if (f.source != FactSource.QUICK_QUESTION || item == null) return@mapNotNull f
            if (f.value in noAnswer) return@mapNotNull null
            val text = answers[f.questionId]?.let { scaledText(item, it) }
                ?: f.value?.takeIf { it in item.choices }?.let { factText(item, it) }
            if (text == null) f else f.copy(text = text)
        }
        return if (facts == state.profile.facts) state else state.copy(profile = state.profile.copy(facts = facts))
    }

    /** Lifestyle questions have ids starting with this, so a skip can be told apart. */
    const val LIFESTYLE_PREFIX = "life-"

    /** True if a quick question of this kind was already answered (or skipped) today. */
    fun quickQuestionDoneToday(state: JournalState, today: Long, lifestyle: Boolean = false): Boolean =
        state.profile.answers.any { it.day == today && it.area.lifestyle == lifestyle } ||
            state.shown.any { (id, day) ->
                day == today && id.startsWith(SKIP_PREFIX) && id.removePrefix(SKIP_PREFIX).startsWith(LIFESTYLE_PREFIX) == lifestyle
            }

    /**
     * Today's quick question: from the area with the fewest answers (that is not turned off),
     * preferring questions never answered. Null if already done today or nothing is left.
     * One reflective question and one casual lifestyle question a day, each on its own.
     * With [more], the day's limit is lifted so questions can be answered one after another:
     * only new ones are offered, and none answered or skipped today.
     */
    fun nextQuickQuestion(state: JournalState, library: List<LibraryItem>, today: Long, lifestyle: Boolean = false, more: Boolean = false): LibraryItem? {
        if (!more && quickQuestionDoneToday(state, today, lifestyle)) return null
        val answered = state.profile.answers.map { it.questionId }.toSet()
        val questions = library.filter {
            it.type == ItemType.QUICK_QUESTION && it.area != null && it.area.lifestyle == lifestyle && it.area !in state.profile.areasOff &&
                // When chaining, nothing already answered or skipped today comes back.
                !(more && state.shown[it.id] == today) &&
                // A question that only feeds sections the person hid has nothing left to fill in.
                (it.lenses.isEmpty() || it.lenses.any { l -> Lenses.byId[l.dim]?.lens !in state.profile.lensesOff })
        }
        if (questions.isEmpty()) return null
        val countByArea = state.profile.answers.groupingBy { it.area }.eachCount()
        val fresh = questions.filter { it.id !in answered }
        // Once every lifestyle question is answered, they rest instead of repeating. Extra questions are only new ones.
        if ((lifestyle || more) && fresh.isEmpty()) return null
        val pool = fresh.ifEmpty { questions }
        // Rotate formats so two days in a row don't feel the same: this-or-that, spectrum, grid, pick.
        val lastFormat = state.profile.answers.filter { it.area.lifestyle == lifestyle }
            .lastOrNull()?.let { a -> library.firstOrNull { it.id == a.questionId }?.format }
        val byId = library.associateBy { it.id }
        // Questions that fill in the least-known lens spectrums come first, so profiles fill in evenly.
        val need = if (lifestyle) emptyMap() else Lenses.needScores(state, byId)
        fun lensNeed(item: LibraryItem): Int =
            item.lenses.flatMap { Lenses.targets(it.dim) }.mapNotNull { need[it] }.minOrNull()?.coerceAtMost(LENS_NEED_CAP) ?: LENS_NEED_CAP
        // The biggest disagreement between profiles comes first, but not twice in a row.
        val gap = if (lifestyle) null else Connections.nextGap(state, byId, today)
        val justAsked = gap != null && state.profile.answers.lastOrNull { !it.area.lifestyle }
            ?.let { a -> byId[a.questionId] }?.let { Connections.helps(it, gap) } == true
        // A wrong guess means the app knows less than it thought, so the same thing gets asked again soon.
        val misses = Scenes.openMisses(state, byId, today)
        val recent = state.profile.answers.filter { it.area.lifestyle == lifestyle }.takeLast(WIDEN_AFTER)
        // Three in a row from one area: move on, so the questions keep widening instead of narrowing.
        val stuckIn = recent.map { it.area }.distinct().singleOrNull()?.takeIf { recent.size == WIDEN_AFTER }
        // Imagined scenes are a treat now and then, not every day.
        val imaginedLately = state.profile.answers.filter { it.area.lifestyle == lifestyle }.takeLast(Scenes.IMAGINED_EVERY)
            .any { a -> byId[a.questionId]?.imagined == true }
        return pool.minWithOrNull(
            compareBy<LibraryItem> { if (gap != null && !justAsked && Connections.helps(it, gap)) 0 else 1 }
                .thenBy { if (misses.isNotEmpty() && Scenes.targets(it).any { t -> t in misses }) 0 else 1 }
                .thenBy { if (it.area == stuckIn) 1 else 0 }
                .thenBy { if (it.imagined && imaginedLately) 1 else 0 }
                .thenBy { if (lastFormat != null && it.format == lastFormat) 1 else 0 }
                .thenBy { lensNeed(it) }
                .thenBy { countByArea[it.area] ?: 0 }
                .thenBy { state.shown[it.id] ?: Long.MIN_VALUE }
                .thenBy { it.id },
        )
    }

    /** Lifestyle answers so far, grouped by area, for the "your lifestyle" card. */
    fun lifestyleSummary(state: JournalState): List<Pair<ProfileArea, List<ProfileFact>>> =
        state.profile.activeFacts().filter { it.area?.lifestyle == true }
            .groupBy { it.area!! }
            .toList()
            .sortedBy { it.first.ordinal }

    /** Words for where a spectrum answer sits. */
    fun spectrumPhrase(left: String, right: String, usual: Int): String = when {
        usual <= 20 -> Wording.midSentence(left)
        usual < 42 -> "closer to ${Wording.midSentence(left)}"
        usual <= 58 -> "in between"
        usual < 80 -> "closer to ${Wording.midSentence(right)}"
        else -> Wording.midSentence(right)
    }

    /** Saves a spectrum answer: a dot for usually, and an optional band for "it depends". */
    fun answerSpectrum(state: JournalState, item: LibraryItem, usual: Int, low: Int, high: Int, today: Long): JournalState {
        require(item.choices.size >= 2) { "spectrum ${item.id} needs two poles" }
        val u = usual.coerceIn(0, 100)
        val value = when {
            u < 42 -> item.choices[0]
            u > 58 -> item.choices[1]
            else -> IN_BETWEEN
        }
        return saveScaled(state, item, ProfileAnswer(item.id, item.area!!, today, listOf(value), u, low.coerceIn(0, u), high.coerceIn(u, 100)), value, today)
    }

    /** Saves a grid answer. Choices are left, right, bottom, top. */
    fun answerGrid(state: JournalState, item: LibraryItem, x: Int, y: Int, today: Long): JournalState {
        require(item.choices.size >= 4) { "grid ${item.id} needs four labels" }
        val gx = x.coerceIn(0, 100)
        val gy = y.coerceIn(0, 100)
        val value = listOf(
            if (gx < 50) item.choices[0] else item.choices[1],
            if (gy < 50) item.choices[2] else item.choices[3],
        ).joinToString(", ")
        return saveScaled(state, item, ProfileAnswer(item.id, item.area!!, today, listOf(value), gx, null, null, gy), value, today)
    }

    private fun saveScaled(state: JournalState, item: LibraryItem, answer: ProfileAnswer, value: String, today: Long): JournalState {
        val previous = state.profile.answers.firstOrNull { it.questionId == item.id }
        val fact = ProfileFact(
            id = "qq:${item.id}",
            text = scaledText(item, answer) ?: factText(item, value),
            source = FactSource.QUICK_QUESTION,
            day = today,
            status = FactStatus.CONFIRMED,
            area = answer.area,
            value = value,
            questionId = item.id,
        )
        val profile = state.profile.copy(
            answers = state.profile.answers.filterNot { it.questionId == item.id } + answer,
            answerHistory = state.profile.answerHistory + listOfNotNull(previous),
            facts = state.profile.facts.filterNot { it.questionId == item.id } + fact,
        )
        return Journal.markShown(state.copy(profile = profile), item.id, today)
    }

    /** The most recent earlier answer to a question, for "last time you were further left". */
    fun previousAnswer(state: JournalState, questionId: String): ProfileAnswer? =
        (state.profile.answerHistory + state.profile.answers).filter { it.questionId == questionId }.maxByOrNull { it.day }

    fun skipQuickQuestion(state: JournalState, item: LibraryItem, today: Long): JournalState =
        Journal.markShown(Journal.markShown(state, item.id, today), SKIP_PREFIX + item.id, today)

    fun answerQuickQuestion(state: JournalState, item: LibraryItem, choices: List<String>, today: Long): JournalState {
        val area = requireNotNull(item.area) { "quick question ${item.id} has no area" }
        val answer = ProfileAnswer(item.id, area, today, choices)
        val kept = state.profile.facts.filterNot { it.questionId == item.id }
        val newFacts = choices.filterNot { it in noAnswer }.map { c ->
            ProfileFact(
                id = "qq:${item.id}:$c",
                text = factText(item, c),
                source = FactSource.QUICK_QUESTION,
                day = today,
                status = FactStatus.CONFIRMED,
                area = area,
                value = c,
                questionId = item.id,
            )
        }
        val previous = state.profile.answers.firstOrNull { it.questionId == item.id }
        val profile = state.profile.copy(
            answers = state.profile.answers.filterNot { it.questionId == item.id } + answer,
            answerHistory = state.profile.answerHistory + listOfNotNull(previous),
            facts = kept + newFacts,
        )
        return Journal.markShown(state.copy(profile = profile), item.id, today)
    }

    /** Answered and total quick questions per area, for the "profile so far" bars. */
    fun areaProgress(state: JournalState, library: List<LibraryItem>): Map<ProfileArea, Pair<Int, Int>> {
        val answered = state.profile.answers.map { it.questionId }.toSet()
        return library.filter { it.type == ItemType.QUICK_QUESTION && it.area != null }
            .groupBy { it.area!! }
            .mapValues { (_, qs) -> qs.count { it.id in answered } to qs.size }
    }

    fun setFactStatus(state: JournalState, factId: String, status: FactStatus): JournalState =
        state.copy(profile = state.profile.copy(facts = state.profile.facts.map { if (it.id == factId) it.copy(status = status) else it }))

    fun editFact(state: JournalState, factId: String, text: String): JournalState =
        state.copy(
            profile = state.profile.copy(
                facts = state.profile.facts.map {
                    if (it.id == factId) it.copy(text = text, status = FactStatus.CONFIRMED, source = FactSource.YOU) else it
                },
            ),
        )

    fun addPerson(state: JournalState, person: Person): JournalState =
        state.copy(profile = state.profile.copy(people = state.profile.people.filterNot { it.id == person.id } + person))

    fun removePerson(state: JournalState, personId: String): JournalState =
        state.copy(
            profile = state.profile.copy(
                people = state.profile.people.filterNot { it.id == personId },
                webItems = state.profile.webItems.filterNot { it.personId == personId },
            ),
        )

    val defaultCategories = listOf("Partner", "Family", "Work", "Friends")

    fun roleCategory(role: PersonRole): String = when (role) {
        PersonRole.PARTNER -> "Partner"
        PersonRole.FAMILY -> "Family"
        PersonRole.WORK -> "Work"
        PersonRole.FRIEND -> "Friends"
        else -> "Other"
    }

    fun categoryOf(p: Person): String = p.category?.takeIf { it.isNotBlank() } ?: roleCategory(p.role)

    /** The default groups, then the person's own, then any used only on people. */
    fun categories(state: JournalState): List<String> =
        (defaultCategories + state.profile.categories + state.profile.people.map { categoryOf(it) }).distinct()

    fun addCategory(state: JournalState, name: String): JournalState {
        val n = name.trim().take(30)
        if (n.isEmpty() || categories(state).any { it.equals(n, ignoreCase = true) }) return state
        return state.copy(profile = state.profile.copy(categories = state.profile.categories + n))
    }

    fun addWebItem(state: JournalState, item: WebItem): JournalState =
        state.copy(profile = state.profile.copy(webItems = state.profile.webItems.filterNot { it.id == item.id } + item))

    fun removeWebItem(state: JournalState, id: String): JournalState =
        state.copy(profile = state.profile.copy(webItems = state.profile.webItems.filterNot { it.id == id }))

    /** Sets the tone of a link, hides it, or (tone null and not hidden) goes back to what the entries say. */
    fun editLink(state: JournalState, from: String, to: String, tone: Tone?, hidden: Boolean): JournalState {
        val rest = state.profile.linkEdits.filterNot { it.from == from && it.to == to }
        val edits = if (tone == null && !hidden) rest else rest + LinkEdit(from, to, tone, hidden)
        return state.copy(profile = state.profile.copy(linkEdits = edits))
    }

    fun setFocus(state: JournalState, focus: Set<FocusArea>): JournalState =
        state.copy(profile = state.profile.copy(focus = focus))

    fun setAreaOff(state: JournalState, area: ProfileArea, off: Boolean): JournalState =
        state.copy(profile = state.profile.copy(areasOff = if (off) state.profile.areasOff + area else state.profile.areasOff - area))

    /** The value saved for a spectrum answer near the middle. */
    const val IN_BETWEEN = "In between"

    private const val SKIP_PREFIX = "skip:"

    /** Spectrums with this many clues or more no longer pull questions forward. */
    private const val LENS_NEED_CAP = 6
    /** After this many answers in a row from one area, the next question comes from somewhere else. */
    private const val WIDEN_AFTER = 3
}
