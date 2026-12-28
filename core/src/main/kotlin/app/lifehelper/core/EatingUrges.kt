package app.lifehelper.core

import kotlinx.serialization.Serializable

/** One time an urge to eat was looked at with the Urge to eat tool. */
@Serializable
data class EatUrge(
    val id: String,
    val day: Long,
    val minute: Int,
    val createdAt: Long,
    /** What it was really about: one of [EatingUrges.triggers], or null if they didn't say. */
    val trigger: String? = null,
    /** How strong the urge was at the start and after the pause, 0 to 10. */
    val before: Int? = null,
    val after: Int? = null,
    /** What they did instead, or alongside: titles from [EatingUrges.ideas]. */
    val tried: List<String> = emptyList(),
    /** One of [EatingUrges.PASSED], [EatingUrges.ATE_CALMLY] or [EatingUrges.ATE_ANYWAY], or null if closed early. */
    val outcome: String? = null,
) {
    val part: DayPart get() = DayPart.of(minute)
}

/**
 * Help with an urge to eat that comes from boredom, stress or tiredness rather than hunger.
 * It works like urge surfing: notice the urge, name what it's about, try something that meets that
 * need, and watch the urge rise and fall. Eating is always allowed; the aim is choosing, not resisting.
 * Everything here is rules, so it works without the on-device model.
 */
object EatingUrges {
    const val PASSED = "passed"
    const val ATE_CALMLY = "ate calmly"
    const val ATE_ANYWAY = "ate anyway"

    const val HUNGRY = "Hungry"
    const val BORED = "Bored"
    const val STRESSED = "Stressed"
    const val TIRED = "Tired"
    const val LONELY = "Lonely"
    const val AVOIDING = "Putting something off"
    const val HABIT = "Just habit"

    /** What an urge to eat can really be about, in the order they're offered. */
    val triggers = listOf(BORED, STRESSED, TIRED, LONELY, AVOIDING, HABIT, HUNGRY)

    /** How long to ride the wave before deciding. Most urges ease within a quarter of an hour. */
    const val WAVE_MINUTES = 10

    /** A quick check for body hunger, so real hunger gets fed. */
    val hungerSigns = listOf(
        "It's been 3 hours or more since you ate",
        "It built up slowly",
        "Plain food, like toast or an apple, would do",
        "Your stomach feels empty or rumbles",
    )

    /** Two or more signs of body hunger mean it's most likely real hunger. */
    fun looksHungry(signs: Collection<String>): Boolean = signs.count { it in hungerSigns } >= 2

    /** A short line on what each trigger is usually asking for. */
    fun meaning(trigger: String): String = when (trigger) {
        BORED -> "Boredom wants something to happen. Food is quick, but what you're after is a change of channel."
        STRESSED -> "Stress wants relief. Food calms the body for a few minutes, so the body learns to ask for it. Something else can calm it too."
        TIRED -> "Tiredness wants energy or rest. Food gives a quick lift, then often a dip."
        LONELY -> "Loneliness wants connection or comfort. Food can stand in for a hug, but it can't call you back."
        AVOIDING -> "Putting something off wants a way out. A snack is a reason to stop for a bit."
        HABIT -> "Some urges are just the time or the place: the couch, the screen, after dinner. They fade quickly when the routine changes."
        HUNGRY -> "Then your body needs food, and that's a good thing to listen to."
        else -> "Notice what you're really wanting right now."
    }

    /** Small things that meet what the urge is really about, a few minutes each. */
    fun ideas(trigger: String?): List<String> = when (trigger) {
        BORED -> listOf("Walk around the block", "Put on one song and move", "Do 5 minutes of something with your hands", "Step outside and look at the sky", "Message someone a question")
        STRESSED -> listOf("Slow breathing with the circle", "Cold water on your face or wrists", "Write down what's pressing, in one line", "Shake out your arms and shoulders", "Name one thing you can do about it")
        TIRED -> listOf("Lie down for 10 minutes", "A glass of water", "Fresh air at an open window", "A warm shower", "Go to bed a bit earlier")
        LONELY -> listOf("Message someone you like", "Call someone for 5 minutes", "Go where there are people", "Put on a voice you like: a podcast or a show")
        AVOIDING -> listOf("Do just the first 2 minutes of it", "Write the very next step down", "Tell yourself you can stop after 5 minutes")
        HABIT -> listOf("Change rooms", "Have a cup of tea or a glass of water instead", "Brush your teeth", "Put something in your hands")
        HUNGRY -> listOf("Make a proper plate", "Sit down to eat, away from the screen", "Eat slowly and taste it", "Stop for a moment halfway and check in")
        else -> listOf("A glass of water", "Walk around the block", "Slow breathing with the circle")
    }

    /** A kind closing line for how it went. Nothing here scolds. */
    fun closing(outcome: String?, before: Int?, after: Int?): String {
        val eased = if (before != null && after != null && after < before) " It went from $before to $after." else ""
        return when (outcome) {
            PASSED -> "The wave passed.$eased Every time you ride one out, the next one is a little easier."
            ATE_CALMLY -> "You chose to eat, and to do it calmly. That's the goal: choosing, not fighting.$eased"
            ATE_ANYWAY -> "That's OK. You still stopped and looked at it, and that's the skill. Noticing what it was about is what makes the next one easier."
            else -> "Saved."
        }
    }

    fun log(state: JournalState, urge: EatUrge): JournalState =
        state.copy(eatUrges = state.eatUrges.filterNot { it.id == urge.id } + urge)

    /** How much the urge eased, as 1 (not at all) to 5 (a lot), the way tools are rated. Null if not rated twice. */
    fun helped(urge: EatUrge): Int? {
        val b = urge.before ?: return null
        val a = urge.after ?: return null
        return (1 + (b - a) / 2).coerceIn(1, 5)
    }

    /** What the urges over a window have in common. */
    data class Pattern(
        val count: Int,
        /** The most common trigger and how many times, when it came up at least twice. */
        val topTrigger: Pair<String, Int>?,
        /** The part of the day most of them came in, when at least half did. */
        val topPart: DayPart?,
        /** Times it passed or was eaten calmly, out of the ones that were finished. */
        val chose: Int,
        val finished: Int,
        /** The thing tried most often among times the urge passed. */
        val bestIdea: String?,
    )

    fun pattern(state: JournalState, today: Long, days: Int = 42): Pattern? {
        val recent = state.eatUrges.filter { it.day > today - days && it.day <= today }
        if (recent.isEmpty()) return null
        val top = recent.mapNotNull { it.trigger }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 2 }?.toPair()
        val part = recent.groupingBy { it.part }.eachCount().maxByOrNull { it.value }?.takeIf { recent.size >= 2 && it.value * 2 >= recent.size }?.key
        val finished = recent.filter { it.outcome != null }
        val chose = finished.count { it.outcome == PASSED || it.outcome == ATE_CALMLY }
        val best = recent.filter { it.outcome == PASSED }.flatMap { it.tried }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return Pattern(recent.size, top, part, chose, finished.size, best)
    }

    /** The pattern in a sentence or two, or null while there's too little to say. */
    fun describe(p: Pattern): String? {
        if (p.count < 2) return null
        val parts = mutableListOf<String>()
        val about = p.topTrigger?.let { (t, n) -> " Most came ${label(t)} ($n of ${p.count})" }
        val whenText = p.topPart?.let { " and mostly in the ${it.label.lowercase()}" }
        parts += "You looked at ${p.count} urges to eat." + (about?.let { it + (whenText ?: "") + "." } ?: whenText?.let { " They came${it.removePrefix(" and")}." } ?: "")
        if (p.finished >= 2) parts += "You chose what to do ${p.chose} of ${p.finished} times."
        p.bestIdea?.let { parts += "\"$it\" goes with the urge passing." }
        return parts.joinToString(" ")
    }

    private fun label(trigger: String): String = when (trigger) {
        AVOIDING -> "when you were putting something off"
        HABIT -> "out of habit"
        else -> "when you were ${trigger.lowercase()}"
    }
}
