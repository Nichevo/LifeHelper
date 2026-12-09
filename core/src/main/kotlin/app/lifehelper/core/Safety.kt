package app.lifehelper.core

/**
 * First-pass safety check that runs on every entry before anything else.
 * Works with no model at all. A model check can add to it later, never replace it.
 */
object Safety {
    enum class Level { NONE, SUPPORT, URGENT }

    private val urgent = listOf(
        "kill myself", "end my life", "suicide", "suicidal", "want to die",
        "hurt myself", "self harm", "self-harm", "no reason to live",
    )
    private val support = listOf(
        "hits me", "hit me", "afraid of him", "afraid of her", "scared of him", "scared of her",
        "won't let me", "controls my", "threatened me", "hopeless",
    )

    fun check(text: String): Level {
        val t = text.lowercase()
        return when {
            urgent.any { it in t } -> Level.URGENT
            support.any { it in t } -> Level.SUPPORT
            else -> Level.NONE
        }
    }
}
