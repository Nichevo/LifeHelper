package app.lifehelper.core

/**
 * First-pass safety check that runs on everything the person writes, before anything else.
 * Works with no model at all. A model check can add to it later, never replace it.
 */
object Safety {
    enum class Level { NONE, SUPPORT, URGENT }

    private val urgent = listOf(
        "kill myself", "killing myself", "end my life", "ending my life", "take my own life", "taking my own life",
        "suicide", "suicidal", "want to die", "wanted to die", "wanting to die", "wish i was dead", "wish i were dead",
        "want to be dead", "better off dead", "better off without me", "don't want to live", "don't want to be alive",
        "don't want to be here anymore", "not worth living", "no reason to live",
        "hurt myself", "hurting myself", "harm myself", "harming myself", "cutting myself", "self harm", "self-harm",
    )
    private val support = listOf(
        "hits me", "hit me", "choked me", "strangled me", "threatened me", "threatens me",
        "won't let me", "controls my", "hopeless",
    )
    private val afraidOf = Regex(
        "\\b(afraid|scared|frightened) of (him|her|my (partner|husband|wife|boyfriend|girlfriend|ex|dad|father|mum|mom|mother|brother|sister|son|daughter))\\b",
    )

    /** Everyday uses of the words above. Only fixed phrases, so nothing about a person is ever hidden. */
    private val everyday = Regex("\\bit (just |really |suddenly |finally )?hits? me\\b|\\bhopeless (at|with)\\b")

    fun check(text: String): Level {
        // Phone keyboards often type curly apostrophes, so make them straight before matching.
        val t = Tagger.normalise(text).replace(Regex("\\s+"), " ")
        val rest = everyday.replace(t, " ")
        return when {
            urgent.any { it in t } -> Level.URGENT
            support.any { it in rest } || afraidOf.containsMatchIn(t) -> Level.SUPPORT
            else -> Level.NONE
        }
    }
}
