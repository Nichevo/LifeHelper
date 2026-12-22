package app.lifehelper.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A CBT thought record: situation, feeling, the thought, traps, evidence, and a fairer thought. */
@Serializable
data class ThoughtRecord(
    val id: String,
    val day: Long,
    val createdAt: Long,
    val situation: String = "",
    val feeling: String? = null,
    /** How strong the feeling was before, 1 to 10. */
    val before: Int? = null,
    val thought: String = "",
    val traps: List<String> = emptyList(),
    val evidenceFor: String = "",
    val evidenceAgainst: String = "",
    val fairer: String = "",
    /** How strong the feeling is after the fairer thought, 1 to 10. */
    val after: Int? = null,
)

/** A DBT-style unpacking of one feeling: what happened, the story, the body, the urge, and whether it fits the facts. */
@Serializable
data class Unpack(
    val id: String,
    val day: Long,
    val createdAt: Long,
    val feeling: String? = null,
    val intensity: Int? = null,
    val happened: String = "",
    val toldMyself: String = "",
    val body: List<String> = emptyList(),
    val urge: String = "",
    /** "fits", "partly" or "doesn't". */
    val fits: String? = null,
    val opposite: String = "",
    /** Filled in later: "better", "same" or "harder". */
    val howItWent: String? = null,
    /** The check-in it came from, if any. */
    val checkId: String? = null,
)

object Tools {
    fun saveThoughtRecord(state: JournalState, r: ThoughtRecord): JournalState =
        state.copy(thoughtRecords = state.thoughtRecords.filterNot { it.id == r.id } + r)

    fun saveUnpack(state: JournalState, u: Unpack): JournalState =
        state.copy(unpacks = state.unpacks.filterNot { it.id == u.id } + u)

    fun setHowItWent(state: JournalState, id: String, how: String?): JournalState =
        state.copy(unpacks = state.unpacks.map { if (it.id == id) it.copy(howItWent = how) else it })

    fun toggleSavedCard(state: JournalState, key: String): JournalState =
        state.copy(savedCards = if (key in state.savedCards) state.savedCards - key else state.savedCards + key)
}

/** Common thinking traps, with rule-based suggestions from the words used. */
object ThinkingTraps {
    data class Trap(val id: String, val label: String, val description: String, val cues: List<String>)

    val all: List<Trap> = listOf(
        Trap("all-or-nothing", "All-or-nothing", "Words like \"always\", \"never\", \"nobody\". Seeing things in black and white.",
            // In a thought record the hot thought is written on purpose, so plain "always" and "never" count here.
            Tagger.traps["all-or-nothing"].orEmpty() + listOf("always", "never", "every time", "everyone", "nobody", "completely")),
        Trap("mind-reading", "Mind reading", "Assuming you know what others think or intend.",
            Tagger.traps["mind-reading"].orEmpty() + listOf("doesn't care", "don't care", "doesn't think about me", "don't think about me")),
        Trap("should-statements", "Should statements", "Rules about how you or others ought to act.",
            Tagger.traps["should-statements"].orEmpty() + listOf("ought to", "should", "shouldn't", "must", "have to")),
        Trap("catastrophising", "Catastrophising", "Jumping to the worst outcome.",
            Tagger.traps["catastrophising"].orEmpty() + listOf("what if", "terrible", "awful")),
        Trap("self-blame", "Taking all the blame", "Making yourself responsible for things that weren't all yours.",
            Tagger.traps["self-blame"].orEmpty()),
        Trap("fortune-telling", "Fortune telling", "Predicting how things will go as if it's certain.",
            listOf("will never", "won't work", "going to fail", "is going to go wrong", "no point")),
        Trap("labelling", "Labelling", "Summing up a whole person, or yourself, with one word.",
            listOf("i'm such a", "i'm an idiot", "i'm useless", "he's such a", "she's such a", "they're such a", "loser", "idiot")),
        Trap("emotional-reasoning", "Emotional reasoning", "Treating a feeling as proof: \"I feel it, so it must be true\".",
            listOf("i feel like", "it feels like", "feels like they")),
        Trap("discounting", "Discounting the good", "Brushing off what went well as luck or not counting.",
            listOf("doesn't count", "just luck", "anyone could", "only because")),
        Trap("mental-filter", "Mental filter", "Focusing on one bad detail and missing the rest.",
            listOf("all i can think about", "the only thing", "ruined the whole")),
    )

    private val byId = all.associateBy { it.id }

    fun label(id: String): String = byId[id]?.label ?: id

    private val patterns = HashMap<String, Regex>()

    /** Trap ids suggested by the words in [text]. Whole words only. */
    fun suggest(text: String): List<String> {
        val t = Tagger.normalise(text)
        return all.filter { trap ->
            trap.cues.any { cue ->
                patterns.getOrPut(cue) { Regex("(?<![\\p{L}'])" + Regex.escape(cue) + "(?![\\p{L}'])") }.containsMatchIn(t)
            }
        }.map { it.id }
    }
}

/** A deck of conversation cards for talking together. Cards are not saved unless starred. */
@Serializable
data class CardDeck(
    val id: String,
    val title: String,
    val blurb: String,
    val cards: List<TalkCard>,
)

@Serializable
data class TalkCard(val text: String, val followUp: String? = null)

object ConversationCards {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<CardDeck> = json.decodeFromString(text)

    fun key(deck: CardDeck, index: Int) = "${deck.id}:$index"

    fun validate(decks: List<CardDeck>): List<String> {
        val problems = mutableListOf<String>()
        decks.groupBy { it.id }.filter { it.value.size > 1 }.keys.forEach { problems += "duplicate deck: $it" }
        decks.forEach { d ->
            if (d.cards.size < 10) problems += "${d.id}: fewer than 10 cards"
            d.cards.groupBy { it.text }.filter { it.value.size > 1 }.keys.forEach { problems += "${d.id}: duplicate card: $it" }
            d.cards.filter { it.text.isBlank() }.forEach { _ -> problems += "${d.id}: blank card" }
        }
        return problems
    }
}
