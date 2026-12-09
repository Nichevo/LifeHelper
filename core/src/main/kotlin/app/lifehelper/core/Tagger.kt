package app.lifehelper.core

/**
 * Rule-based tagging of an entry: emotions, themes, thinking habits and tone.
 * Runs on every entry, with or without the on-device model. Words are matched whole,
 * so "row" does not match "tomorrow".
 */
object Tagger {

    /** Emotion label to the words that suggest it. */
    val emotions: Map<String, List<String>> = mapOf(
        "angry" to listOf("angry", "furious", "annoyed", "irritated", "frustrated", "fuming", "cross"),
        "anxious" to listOf("anxious", "worried", "nervous", "on edge", "panicky", "uneasy", "dread"),
        "sad" to listOf("sad", "down", "low", "upset", "tearful", "cried", "crying"),
        "tired" to listOf("tired", "exhausted", "drained", "wiped", "worn out", "shattered"),
        "overwhelmed" to listOf("overwhelmed", "too much", "swamped", "overloaded", "shutdown", "meltdown"),
        "hurt" to listOf("hurt", "rejected", "left out", "ignored", "dismissed"),
        "lonely" to listOf("lonely", "alone", "isolated", "disconnected"),
        "ashamed" to listOf("ashamed", "embarrassed", "guilty", "humiliated"),
        "calm" to listOf("calm", "relaxed", "settled", "peaceful", "at ease"),
        "happy" to listOf("happy", "glad", "grateful", "content", "pleased", "proud", "excited", "fun"),
        "loved" to listOf("loved", "appreciated", "supported", "cared for", "understood"),
    )

    /** Theme to cue words. Theme names match the library's themes. */
    val themes: Map<String, List<String>> = mapOf(
        "work-stress" to listOf("work", "boss", "manager", "deadline", "meeting", "meetings", "job", "emails", "inbox", "client", "shift"),
        "conflict" to listOf("argument", "argued", "argue", "fight", "fought", "snapped", "yelled", "shouted", "disagreed", "row"),
        "connection" to listOf("hug", "together", "date night", "close", "laughed", "cuddled", "talked", "quality time"),
        "sensory" to listOf("noise", "noisy", "loud", "bright", "crowd", "crowded", "smell", "scratchy", "lights", "overstimulated"),
        "energy" to listOf("energy", "drained", "recharge", "rest", "battery", "spoons", "exhausted"),
        "body" to listOf("tense", "headache", "chest", "stomach", "shoulders", "jaw", "heart racing", "breathing", "tight"),
        "communication" to listOf("said", "told", "misunderstood", "meant", "explained", "asked", "conversation"),
        "feeling-unheard" to listOf("didn't listen", "not listening", "ignored", "interrupted", "unheard", "talked over", "dismissed"),
        "needs" to listOf("need", "needed", "wanted", "wish", "asked for"),
        "self-criticism" to listOf("my fault", "useless", "stupid", "should have", "failure", "idiot", "not good enough"),
        "values" to listOf("matters to me", "important to me", "value", "values", "the kind of person"),
        "after-work" to listOf("after work", "got home", "came home", "home from work", "evening"),
    )

    /** Thinking habit (CBT-style) to cue words. */
    val traps: Map<String, List<String>> = mapOf(
        "mind-reading" to listOf("they think", "he thinks", "she thinks", "must think", "probably thinks", "they must", "obviously thinks"),
        "catastrophising" to listOf("disaster", "ruined", "the worst", "never going to", "everything is falling apart", "can't cope"),
        "all-or-nothing" to listOf("always", "never", "every time", "everyone", "nobody", "completely"),
        "should-statements" to listOf("should", "shouldn't", "must", "have to"),
        "self-blame" to listOf("my fault", "because of me", "i ruined", "i always mess"),
    )

    val trapLabels: Map<String, String> = mapOf(
        "mind-reading" to "guessing what others think",
        "catastrophising" to "expecting the worst",
        "all-or-nothing" to "all-or-nothing words",
        "should-statements" to "\"should\" rules",
        "self-blame" to "taking all the blame",
    )

    val themeLabels: Map<String, String> = mapOf(
        "work-stress" to "work stress",
        "conflict" to "conflict",
        "connection" to "connection",
        "sensory" to "sensory load",
        "energy" to "energy",
        "body" to "body tension",
        "communication" to "communication",
        "feeling-unheard" to "feeling unheard",
        "needs" to "needs",
        "self-criticism" to "self-criticism",
        "values" to "values",
        "after-work" to "after work",
    )

    private val warm = setOf("calm", "happy", "loved")
    private val tense = setOf("angry", "anxious", "hurt", "ashamed", "overwhelmed")

    private val patterns = HashMap<String, Regex>()
    private fun has(text: String, cue: String): Boolean =
        patterns.getOrPut(cue) { Regex("(?<![\\p{L}'])" + Regex.escape(cue) + "(?![\\p{L}'])") }.containsMatchIn(text)

    private fun match(text: String, dict: Map<String, List<String>>): List<String> =
        dict.filter { (_, cues) -> cues.any { has(text, it) } }.keys.toList()

    fun tag(entry: Entry, item: LibraryItem?, people: List<Person>): EntryTags {
        val text = listOfNotNull(entry.choice, entry.text).joinToString(" ").lowercase()
        val emotions = match(text, emotions)
        return tagged(entry, text, emotions, match(text, themes).toSet(), item, people)
    }

    private fun tagged(
        entry: Entry,
        text: String,
        emotions: List<String>,
        themes: Set<String>,
        item: LibraryItem?,
        people: List<Person>,
    ): EntryTags {
        val named = people.filter { it.name.isNotBlank() && has(text, it.name.lowercase()) }.map { it.name }
        val who = (listOfNotNull(entry.personName) + named).distinct()
        return EntryTags(
            people = who,
            emotions = emotions,
            themes = (themes + (item?.themes ?: emptyList())).toList().sorted(),
            traps = match(text, traps),
            tone = toneOf(emotions, entry),
            byModel = false,
        )
    }

    /** Warm, tense or mixed from the emotions found, with mood and stress as a tiebreak. */
    fun toneOf(emotions: List<String>, entry: Entry): Tone? {
        val w = emotions.count { it in warm }
        val t = emotions.count { it in tense }
        return when {
            w > 0 && t > 0 -> Tone.MIXED
            w > 0 -> Tone.WARM
            t > 0 -> Tone.TENSE
            entry.mood >= 4 && entry.stress <= 2 -> Tone.WARM
            entry.mood <= 2 && entry.stress >= 4 -> Tone.TENSE
            else -> null
        }
    }
}
