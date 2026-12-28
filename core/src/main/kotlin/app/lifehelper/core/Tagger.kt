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
        "overwhelmed" to listOf("overwhelmed", "too much", "swamped", "overloaded", "shutdown", "shutting down", "shut down", "meltdown"),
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
        "connection" to listOf("hug", "together", "date night", "feel close", "felt close", "feeling close", "closer", "laughed", "cuddled", "talked", "quality time"),
        "sensory" to listOf("noise", "noisy", "loud", "bright", "crowd", "crowded", "smell", "scratchy", "lights", "overstimulated"),
        "energy" to listOf("energy", "drained", "recharge", "rested", "a rest", "some rest", "need rest", "needed rest", "no rest", "battery", "spoons", "exhausted"),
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
        // "Always" and "never" only count with someone in front, so "I never got to the shop" alone isn't flagged.
        "all-or-nothing" to listOf(
            "you always", "they always", "he always", "she always", "you never", "they never",
            "he never", "she never", "every single time", "nobody ever", "everyone always", "completely useless",
        ),
        // Rules about how things or you ought to be, not everyday plans like "I have to go shopping".
        "should-statements" to listOf(
            "i should have", "i shouldn't have", "should have known", "shouldn't have", "i should be", "i must be",
            "i have to be", "i ought to", "i'm supposed to", "they should have", "you should have",
        ),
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
    private fun regex(cue: String) = patterns.getOrPut(cue) { Regex("(?<![\\p{L}'])" + Regex.escape(cue) + "(?![\\p{L}'])") }
    private fun has(text: String, cue: String): Boolean = regex(cue).containsMatchIn(text)

    /** Words that turn a feeling word around when they come just before it: "not angry", "wasn't upset". */
    private val negators = setOf(
        "not", "no", "never", "wasn't", "isn't", "aren't", "weren't", "didn't", "don't", "doesn't", "hardly",
        "without", "nor", "wasnt", "isnt", "didnt", "dont", "doesnt", "neither", "less",
    )

    /**
     * Feeling words that usually mean something else ("sat down", "time alone", "low pressure").
     * In a sentence they only count after a feeling verb or a word like "so"; as a whole answer they always do.
     */
    private val commonWords = setOf("down", "low", "alone", "content", "cross")
    /** Words that make "down" part of something else: "shutting down", "sat down", "calm down". */
    private val downAfter = setOf(
        "shut", "shutting", "sit", "sat", "sitting", "lie", "lay", "lying", "calm", "calmed", "calming", "slow", "slowed", "slowing",
        "wind", "winding", "wound", "settle", "settled", "settling", "break", "broke", "breaking", "turn", "turned", "write", "wrote", "written", "put",
    )
    private val feelVerbs = setOf("feel", "feels", "felt", "feeling")
    private val intensifiers = setOf("so", "really", "pretty", "quite", "bit", "i'm", "im", "all")

    /** Where [cue] appears without a negating word in the three words before it. */
    private fun unnegated(text: String, cue: String): Sequence<MatchResult> =
        regex(cue).findAll(text).filter { m ->
            // Only look back within the same clause: "I wasn't angry, just tired" still finds "tired".
            val clause = text.substring(0, m.range.first).substringAfterLast(',').substringAfterLast('.').substringAfterLast(';').substringAfterLast('!').substringAfterLast('?')
            val before = clause.split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }.takeLast(3)
            before.none { it in negators } && !(cue == "down" && before.lastOrNull() in downAfter) &&
                (cue !in commonWords || text.trim() == cue || before.any { it in feelVerbs } || before.lastOrNull() in intensifiers)
        }

    private fun hasUnnegated(text: String, cue: String): Boolean = unnegated(text, cue).any()

    enum class CueKind { FEELING, TOPIC, HABIT }

    /** Words in a piece of writing that were read as something: from [from] up to [to]. [label] is the feeling, theme or trap. */
    data class Cue(val kind: CueKind, val label: String, val from: Int, val to: Int)

    /** Every word the rules read something from, in order, for showing the person what was picked up and where. */
    fun cues(text: String): List<Cue> {
        val t = normalise(text)
        // Some capitals change length in lower case, and then the places wouldn't match the person's own text.
        if (t.length != text.length) return emptyList()
        fun find(kind: CueKind, dict: Map<String, List<String>>, where: (String) -> Sequence<MatchResult>) =
            dict.flatMap { (label, cues) -> cues.flatMap { cue -> where(cue).map { Cue(kind, label, it.range.first, it.range.last + 1) } } }
        return (
            find(CueKind.FEELING, emotions) { unnegated(t, it) } +
                find(CueKind.HABIT, traps) { regex(it).findAll(t) } +
                find(CueKind.TOPIC, themes) { regex(it).findAll(t) }
            ).sortedWith(compareBy({ it.from }, { it.kind }))
    }

    private fun match(text: String, dict: Map<String, List<String>>, kind: String, ignore: Set<String>, negatable: Boolean = false): List<String> =
        dict.filter { (label, cues) ->
            cues.any { cue -> "$kind:$label:$cue" !in ignore && if (negatable) hasUnnegated(text, cue) else has(text, cue) }
        }.keys.toList()

    /** Lower case, with curly apostrophes made straight so "wasn’t" reads like "wasn't". */
    fun normalise(text: String): String = text.lowercase().replace('\u2019', '\'').replace('\u2018', '\'')

    /**
     * Tags an entry. [ignore] holds "kind:label:cue" triples the person has said were misread,
     * such as "emotion:sad:down", so that word no longer counts for them.
     */
    fun tag(entry: Entry, item: LibraryItem?, people: List<Person>, ignore: Set<String> = emptySet()): EntryTags {
        val text = normalise(listOfNotNull(entry.choice, entry.text).joinToString(" "))
        // A tapped choice only says how the person feels when that's what was asked. "Fun" as an unmet
        // need or "Written down" as a way to get feedback isn't a feeling.
        val picked = if (item == null) match(normalise(entry.choice.orEmpty()), emotions, "emotion", ignore, negatable = true)
        else feelingChoice(item, entry.choice, ignore)
        val written = match(normalise(entry.text), emotions, "emotion", ignore, negatable = true)
        val emotions = emotions.keys.filter { it in picked || it in written }
        return tagged(entry, text, emotions, match(text, themes, "theme", ignore).toSet(), item, people, ignore)
    }

    /** A prompt that asks for the person's own feeling, not for someone else's or how things should feel. */
    private val asksForFeeling = Regex("\\b(feeling|feelings|emotion)\\b")
    private val aboutOthers = Regex("\\b(they|others?|people)\\b")

    /** The feeling a tapped choice names, if the prompt asked for one and the whole choice is a feeling word. */
    private fun feelingChoice(item: LibraryItem, choice: String?, ignore: Set<String>): List<String> {
        val question = normalise(item.text)
        if (choice == null || !asksForFeeling.containsMatchIn(question) || aboutOthers.containsMatchIn(question)) return emptyList()
        val word = normalise(choice).removePrefix("feeling ").trim()
        return emotions.filter { (label, cues) -> word in cues && "emotion:$label:$word" !in ignore }.keys.toList()
    }

    /**
     * After the person says the tags on an entry were wrong: remembers which words led to each
     * feeling and thinking habit, so the same words don't trigger them again.
     */
    fun learnFrom(state: JournalState, entry: Entry): JournalState {
        val tags = entry.tags ?: return state
        val text = normalise(listOfNotNull(entry.choice, entry.text).joinToString(" "))
        val learned = tags.emotions.flatMap { label -> emotions[label].orEmpty().filter { has(text, it) }.map { "emotion:$label:$it" } } +
            tags.traps.flatMap { label -> traps[label].orEmpty().filter { has(text, it) }.map { "trap:$label:$it" } }
        if (learned.isEmpty()) return state
        return state.copy(profile = state.profile.copy(tagIgnores = state.profile.tagIgnores + learned))
    }

    private fun tagged(
        entry: Entry,
        text: String,
        emotions: List<String>,
        themes: Set<String>,
        item: LibraryItem?,
        people: List<Person>,
        ignore: Set<String>,
    ): EntryTags {
        val named = people.filter { it.name.isNotBlank() && has(text, it.name.lowercase()) }.map { it.name }
        val who = (listOfNotNull(entry.personName) + named).distinct()
        return EntryTags(
            people = who,
            emotions = emotions,
            themes = (themes + (item?.themes ?: emptyList())).toList().sorted(),
            traps = match(text, traps, "trap", ignore),
            tone = toneOf(emotions, entry),
            byModel = false,
        )
    }

    /** Themes and tone of a piece of writing on its own, such as part of a journal note. */
    fun read(text: String): Pair<List<String>, Tone?> {
        val t = normalise(text)
        val found = match(t, emotions, "emotion", emptySet(), negatable = true)
        val w = found.count { it in warm }
        val n = found.count { it in tense }
        val tone = when {
            w > 0 && n > 0 -> Tone.MIXED
            w > 0 -> Tone.WARM
            n > 0 -> Tone.TENSE
            else -> null
        }
        return match(t, themes, "theme", emptySet()) to tone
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
