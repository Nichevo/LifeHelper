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
)

@Serializable
enum class FactSource { QUICK_QUESTION, PATTERN, YOU }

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
    }

    private fun factText(item: LibraryItem, area: ProfileArea, choice: String): String = when (area) {
        ProfileArea.STRESS_SIGNALS -> "An early sign of stress for you: ${choice.lowercase()}"
        ProfileArea.RECHARGE -> "You recharge with: ${choice.lowercase()}"
        ProfileArea.SENSORY -> "Wears you down: ${choice.lowercase()}"
        ProfileArea.CONFLICT -> "In conflict you tend to: ${choice.lowercase()}"
        ProfileArea.CARE -> "You feel cared for through: ${choice.lowercase()}"
        ProfileArea.VALUES -> "Something you value: ${choice.lowercase()}"
        ProfileArea.FAMILY -> "From family: ${choice.lowercase()}"
        else -> "${item.title ?: areaLabel(area)}: ${choice.lowercase()}"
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
     */
    fun nextQuickQuestion(state: JournalState, library: List<LibraryItem>, today: Long, lifestyle: Boolean = false): LibraryItem? {
        if (quickQuestionDoneToday(state, today, lifestyle)) return null
        val answered = state.profile.answers.map { it.questionId }.toSet()
        val questions = library.filter {
            it.type == ItemType.QUICK_QUESTION && it.area != null && it.area.lifestyle == lifestyle && it.area !in state.profile.areasOff
        }
        if (questions.isEmpty()) return null
        val countByArea = state.profile.answers.groupingBy { it.area }.eachCount()
        val fresh = questions.filter { it.id !in answered }
        // Once every lifestyle question is answered, they rest instead of repeating.
        if (lifestyle && fresh.isEmpty()) return null
        val pool = fresh.ifEmpty { questions }
        return pool.minWithOrNull(
            compareBy<LibraryItem> { countByArea[it.area] ?: 0 }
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

    fun skipQuickQuestion(state: JournalState, item: LibraryItem, today: Long): JournalState =
        Journal.markShown(Journal.markShown(state, item.id, today), SKIP_PREFIX + item.id, today)

    fun answerQuickQuestion(state: JournalState, item: LibraryItem, choices: List<String>, today: Long): JournalState {
        val area = requireNotNull(item.area) { "quick question ${item.id} has no area" }
        val answer = ProfileAnswer(item.id, area, today, choices)
        val kept = state.profile.facts.filterNot { it.questionId == item.id }
        val newFacts = choices.map { c ->
            ProfileFact(
                id = "qq:${item.id}:$c",
                text = factText(item, area, c),
                source = FactSource.QUICK_QUESTION,
                day = today,
                status = FactStatus.CONFIRMED,
                area = area,
                value = c,
                questionId = item.id,
            )
        }
        val profile = state.profile.copy(
            answers = state.profile.answers.filterNot { it.questionId == item.id } + answer,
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

    private const val SKIP_PREFIX = "skip:"
}
