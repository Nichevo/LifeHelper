package app.lifehelper.core

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * The feeling grid: energy (up is more) against pleasantness (right is more pleasant).
 * Both run from -100 to 100. One tap on the grid is a whole check-in; everything else is optional.
 */
@Serializable
enum class Quadrant(val label: String, val hint: String, val lower: String, val energy: Int, val pleasant: Int) {
    WOUND_UP("Wound up", "angry, anxious, tense", "wound up", 50, -50),
    LIT_UP("Lit up", "excited, proud, playful", "lit up", 50, 50),
    LOW("Low", "sad, lonely, drained", "low", -50, -50),
    SETTLED("Settled", "calm, content, safe", "settled", -50, 50);

    companion object {
        fun of(energy: Int, pleasant: Int): Quadrant = when {
            energy >= 0 && pleasant < 0 -> WOUND_UP
            energy >= 0 -> LIT_UP
            pleasant < 0 -> LOW
            else -> SETTLED
        }
    }
}

/** Parts of the day, used to draw how feelings move through a day and a week. */
enum class DayPart(val label: String) {
    MORNING("Morning"), MIDDAY("Midday"), AFTERNOON("Afternoon"), EVENING("Evening");

    companion object {
        /** Late night (before 5 am) counts as the evening before it ends. */
        fun of(minute: Int): DayPart = when (minute / 60) {
            in 5..10 -> MORNING
            in 11..13 -> MIDDAY
            in 14..17 -> AFTERNOON
            else -> EVENING
        }
    }
}

/** One check-in on the feeling grid. [minute] is minutes after local midnight when it was made. */
@Serializable
data class FeelingCheck(
    val id: String,
    val day: Long,
    val minute: Int,
    val createdAt: Long,
    val energy: Int,
    val pleasant: Int,
    val word: String? = null,
    /** 1 to 10. */
    val intensity: Int? = null,
    val second: String? = null,
    /** Context: habits, events and people. */
    val tags: List<String> = emptyList(),
    /** Where it is felt in the body. */
    val body: List<String> = emptyList(),
    /** The softer feeling picked under "What's underneath?". */
    val underneath: String? = null,
    val source: String = "app",
) {
    init {
        require(energy in -100..100 && pleasant in -100..100) { "grid position out of range" }
        require(minute in 0 until 24 * 60) { "minute out of range" }
        require(intensity == null || intensity in 1..10) { "intensity must be 1 to 10" }
    }

    val quadrant: Quadrant get() = Quadrant.of(energy, pleasant)

    /** 1 to 5, from pleasantness, so older mood charts keep working. */
    val mood: Int get() = (3 + pleasant / 50.0).roundToInt().coerceIn(1, 5)

    /** 1 to 5: high energy and unpleasant is most stressed, calm and pleasant least. */
    val stress: Int get() = (1 + ((energy - pleasant) / 2.0 + 100) / 50.0).roundToInt().coerceIn(1, 5)

    val part: DayPart get() = DayPart.of(minute)

    fun label(): String = word ?: quadrant.label
}

/** A time a panic wave was ridden out with Panic help. */
@Serializable
data class PanicLog(
    val id: String,
    val day: Long,
    val minute: Int,
    val createdAt: Long,
    /** "easing", "still strong", or null if closed early. */
    val outcome: String? = null,
    val body: List<String> = emptyList(),
    val source: String = "app",
)

/** One feeling word, with what it often means and what tends to help. */
data class Feeling(
    val word: String,
    val energy: Int,
    val pleasant: Int,
    val blurb: String,
    val need: String,
    val urge: String,
    val helps: String,
    /** Softer feelings that often sit under this one. Empty for pleasant feelings. */
    val underneath: List<String> = emptyList(),
    val cousins: List<String> = emptyList(),
    /** DBT "opposite action" for when the urge doesn't fit the facts. */
    val opposite: String? = null,
) {
    val quadrant: Quadrant get() = Quadrant.of(energy, pleasant)
}

object Feelings {

    val words: List<Feeling> = listOf(
        // Wound up: high energy, unpleasant
        Feeling("Angry", 85, -80, "Often a sign that a line was crossed or something important was blocked.",
            "Respect, fairness, being able to act", "Snap, argue, push back hard", "Move the energy first (walk, breathe out slowly), then say what the line is",
            listOf("Hurt", "Afraid", "Powerless", "Tired"), listOf("furious", "cross", "fed up"),
            "Step away gently, lower your voice, and come back when your body has settled"),
        Feeling("Frustrated", 60, -55, "Something keeps getting in the way of what you're trying to do.",
            "Progress, things working, being able to finish", "Force it, give up, take it out on someone", "Pause, name the one thing in the way, and pick the smallest next step",
            listOf("Tired", "Disappointed", "Not mattering"), listOf("stuck", "thwarted", "annoyed"),
            "Slow right down and do one small part carefully"),
        Feeling("Irritated", 45, -40, "Small things are rubbing; often your reserves are low.",
            "Rest, space, less input", "Sharp comments, sighing, shutting people out", "Check your basics: food, sleep, noise. Take five minutes of quiet",
            listOf("Tired", "Overloaded", "Hurt"), listOf("prickly", "grumpy", "on edge"),
            "Soften your tone on purpose and ask for a short break"),
        Feeling("Resentful", 50, -70, "Still stung by something that felt unfair, often after a need went unsaid.",
            "Fairness, being considered, appreciation", "Pull away, keep score, make a sharp comment", "Name the need to yourself, then make one clear, kind request",
            listOf("Hurt", "Not mattering", "Lonely", "Tired", "Afraid"), listOf("hurt", "let down", "bitter"),
            "Stay in the room and say one true sentence about what you were hoping for"),
        Feeling("Anxious", 70, -60, "Your mind is scanning for danger, often about something uncertain.",
            "Safety, certainty, a plan", "Over-check, avoid, seek reassurance", "Slow out-breaths, then split it into what you can and can't control",
            listOf("Afraid", "Unsure", "Alone with it"), listOf("worried", "uneasy", "nervous"),
            "Approach the thing a little instead of avoiding it, one small step"),
        Feeling("Tense", 55, -35, "Your body is braced, ready for something.",
            "Ease, a moment to let go", "Rush, clench, push through", "Drop your shoulders, unclench your jaw, three long breaths out",
            listOf("Worried", "Tired", "Overloaded"), listOf("tight", "wound up", "stressed"),
            "Do one thing slowly and deliberately"),
        Feeling("Panicky", 95, -90, "A rush of alarm in the body. It peaks and passes, usually within minutes.",
            "Safety, steadiness, time for it to pass", "Escape, fight it, try to stop it", "Long slow out-breaths, feet on the floor, let the wave pass (Panic help)",
            listOf("Afraid", "Overloaded"), listOf("alarmed", "frightened", "on alert"),
            "Stay where you are and let the wave rise and fall without fighting it"),
        Feeling("Overwhelmed", 75, -65, "Too much at once; more coming in than you can sort.",
            "Less input, one thing at a time, help", "Freeze, shut down, try to do everything", "Write it all down, then pick only the next one thing. Cut noise and light",
            listOf("Tired", "Alone with it", "Afraid"), listOf("swamped", "flooded", "overloaded"),
            "Do one small task fully and let the rest wait"),
        Feeling("Jealous", 60, -60, "Something or someone you value feels at risk.",
            "Security, closeness, reassurance", "Check up, compare, accuse", "Name what you're afraid of losing, then ask for reassurance directly",
            listOf("Afraid", "Not enough", "Lonely"), listOf("envious", "insecure", "possessive"),
            "Turn toward the person with warmth instead of suspicion"),
        Feeling("Restless", 65, -20, "Energy with nowhere to go yet.",
            "Movement, something to do, a change", "Fidget, scroll, start lots of things", "Move your body for ten minutes, then choose one thing to focus on",
            listOf("Bored", "Unsure"), listOf("antsy", "fidgety", "unsettled"),
            "Sit with it for two minutes before acting"),

        // Lit up: high energy, pleasant
        Feeling("Excited", 85, 75, "Looking forward to something that matters to you.",
            "Something to look forward to", "Share it, plan, jump in", "Savour it: tell someone or note what you're looking forward to"),
        Feeling("Proud", 55, 75, "Something you value went well, and you had a hand in it.",
            "Recognition, growth", "Share it, stand taller", "Let it land: write down what you did that worked"),
        Feeling("Playful", 60, 65, "Light and loose, ready for fun.",
            "Fun, connection", "Joke, tease, play", "Invite someone in; play is a strong way to connect"),
        Feeling("Hopeful", 35, 60, "You can see a way forward.",
            "Meaning, a path ahead", "Plan, reach out", "Take one small step while the hope is here"),
        Feeling("Energised", 75, 50, "Charged up and ready to go.",
            "Action, challenge", "Get stuck in", "Use it on something that matters, and pace it"),
        Feeling("Joyful", 70, 90, "A big, open good feeling.",
            "Delight, connection", "Laugh, share, celebrate", "Notice where you feel it and stay with it for a few breaths"),
        Feeling("Curious", 45, 45, "Drawn to find out more.",
            "Learning, discovery", "Explore, ask", "Follow it for a little while"),
        Feeling("Confident", 40, 60, "You trust yourself with what's in front of you.",
            "Competence, trust", "Act, lead", "Notice what helped you feel this way so you can find it again"),

        // Low: low energy, unpleasant
        Feeling("Sad", -45, -65, "Something mattered and has been lost or missed.",
            "Comfort, time, closeness", "Withdraw, cry, go quiet", "Let it be there; reach for comfort from someone safe or something soothing",
            listOf("Lonely", "Disappointed", "Hurt"), listOf("down", "blue", "heavy-hearted"),
            "Do one small kind or active thing, even briefly"),
        Feeling("Lonely", -35, -60, "Wanting connection that isn't there right now.",
            "Connection, being known", "Withdraw further, scroll, wait to be asked", "Send one small message to someone, or go where people are",
            listOf("Not mattering", "Hurt", "Afraid"), listOf("left out", "isolated", "disconnected"),
            "Reach out once, even with something small"),
        Feeling("Drained", -75, -40, "Your battery is low; you've given out more than came in.",
            "Rest, recharge, fewer demands", "Push on, or collapse into a screen", "Do one genuinely restoring thing and drop one demand",
            listOf("Overloaded", "Unappreciated"), listOf("tired", "spent", "worn out"),
            "Rest on purpose rather than drifting"),
        Feeling("Flat", -55, -25, "Not much feeling either way; a bit grey.",
            "Interest, a little spark", "Drift, scroll, nap", "Do one small thing you usually enjoy, without waiting to feel like it",
            listOf("Tired", "Disappointed", "Lonely"), listOf("meh", "bored", "blah"),
            "Do one small active thing before deciding how you feel"),
        Feeling("Hurt", -30, -75, "Something someone did or said landed painfully.",
            "Care, being considered, repair", "Withdraw, or hit back", "Name it to yourself kindly, then share the softer feeling when you're ready",
            listOf("Not mattering", "Rejected", "Lonely"), listOf("wounded", "stung", "let down"),
            "Stay open enough to tell them what hurt, gently"),
        Feeling("Disappointed", -40, -55, "Something you hoped for didn't happen.",
            "Hope, things going as planned", "Give up, stop trying", "Let yourself be disappointed, then ask what is still possible",
            listOf("Hurt", "Sad", "Not mattering"), listOf("let down", "deflated", "discouraged"),
            "Try again in a small way"),
        Feeling("Ashamed", -40, -85, "Feeling that something is wrong with you, not just with what you did.",
            "Acceptance, belonging", "Hide, avoid, cover up", "Talk to yourself as you would to a friend; share it with someone safe",
            listOf("Afraid", "Not enough", "Alone with it"), listOf("embarrassed", "humiliated", "exposed"),
            "Stay visible: share a little with someone who's safe"),
        Feeling("Guilty", -25, -60, "You think you did something that went against your values.",
            "Repair, living by your values", "Over-apologise, avoid, punish yourself", "Check it fits the facts; if it does, make a simple repair",
            listOf("Afraid", "Sad"), listOf("regretful", "sorry", "remorseful"),
            "If it doesn't fit the facts, keep doing the thing without apologising"),
        Feeling("Numb", -80, -30, "Feelings have gone quiet, often after too much.",
            "Safety, rest, gentle warming up", "Shut down, zone out", "Ground through the senses: warm drink, feet on the floor, name what you see",
            listOf("Overloaded", "Hurt", "Tired"), listOf("blank", "shut down", "detached"),
            "Gently move and notice your senses"),

        // Settled: low energy, pleasant
        Feeling("Calm", -45, 55, "Your body and mind are at ease.",
            "Peace, steadiness", "Slow down, stay", "Notice what helped so you can come back to it"),
        Feeling("Content", -30, 65, "Things are enough as they are.",
            "Enough, simplicity", "Stay put, enjoy", "Savour it for a few breaths"),
        Feeling("Safe", -40, 70, "Nothing needs guarding right now.",
            "Security, trust", "Relax, open up", "Notice who and what helps you feel this way"),
        Feeling("Grateful", -10, 80, "Noticing something good you've been given.",
            "Connection, appreciation", "Thank someone", "Tell the person, even in one line"),
        Feeling("Relaxed", -65, 55, "Loose and unhurried.",
            "Rest, ease", "Lie back, slow down", "Let it last; don't rush to the next thing"),
        Feeling("Close", -15, 80, "Connected and warm with someone.",
            "Closeness, being known", "Lean in, share", "Say something appreciative while it's here"),
        Feeling("Relieved", -35, 50, "Something you were worried about has eased.",
            "Safety, rest", "Let go, breathe out", "Let your body catch up: a long breath out"),
        Feeling("Peaceful", -60, 70, "Quiet inside.",
            "Stillness", "Stay still", "Stay with it a little longer"),
    )

    private val byWord = words.associateBy { it.word.lowercase() }

    fun find(word: String?): Feeling? = word?.let { byWord[it.lowercase()] }

    /** The feeling words closest to a spot on the grid, nearest first. */
    fun near(energy: Int, pleasant: Int, n: Int = 6): List<Feeling> =
        words.sortedBy { (it.energy - energy) * (it.energy - energy) + (it.pleasant - pleasant) * (it.pleasant - pleasant) }.take(n)

    fun inQuadrant(q: Quadrant): List<Feeling> = words.filter { it.quadrant == q }

    /** Context tags offered on every check-in. People come from the profile and are added after these. */
    val contextTags = listOf(
        "Slept badly", "Slept well", "Work stress", "Busy day", "Outdoors", "Exercise",
        "Time alone", "Social time", "Alcohol", "Caffeine", "Screens late", "Unwell or sore", "Noise or crowds",
    )

    /** A tag as it reads mid-sentence: the app's own tags in lower case, people's names left alone. */
    fun tagText(tag: String): String = if (tag in contextTags) tag.lowercase() else tag

    /** The choice under "What's underneath?" for when no softer feeling fits. */
    const val NOTHING_UNDERNEATH = "Nothing else"

    /** Body sensations, including the signs of stress and panic. */
    val bodySensations = listOf(
        "Tight chest", "Racing heart", "Sweating", "Short of breath", "Shaky", "Clenched jaw",
        "Dizzy", "Tingling", "Hot face", "Butterflies", "Tense shoulders", "Heavy", "Warm", "Loose and easy",
    )

    /** Signs that together often mean a panic wave. */
    val panicSigns = setOf("Tight chest", "Racing heart", "Sweating", "Short of breath", "Shaky", "Dizzy", "Tingling")

    /** True when two or more panic signs are picked together, or the word itself is Panicky. */
    fun looksLikePanic(body: Collection<String>, word: String? = null): Boolean =
        body.count { it in panicSigns } >= 2 || word.equals("Panicky", ignoreCase = true)

    /** Where in the body a sensation sits, for the reading. */
    fun bodyPlace(sensation: String): String = when (sensation) {
        "Tight chest" -> "chest"
        "Racing heart" -> "heart rate"
        "Clenched jaw" -> "jaw"
        "Tense shoulders" -> "shoulders"
        "Butterflies" -> "stomach"
        "Hot face" -> "face"
        "Short of breath" -> "breathing"
        else -> sensation.lowercase()
    }

    // ---- Saving and reading check-ins ----

    fun add(state: JournalState, check: FeelingCheck): JournalState = state.copy(feelings = state.feelings + check)

    fun update(state: JournalState, id: String, change: (FeelingCheck) -> FeelingCheck): JournalState =
        state.copy(feelings = state.feelings.map { if (it.id == id) change(it) else it })

    fun delete(state: JournalState, id: String): JournalState = state.copy(feelings = state.feelings.filterNot { it.id == id })

    fun logPanic(state: JournalState, log: PanicLog): JournalState =
        state.copy(panics = state.panics.filterNot { it.id == log.id } + log)

    /** Today's check-ins in time order: the day's path across the grid. */
    fun dayPath(state: JournalState, day: Long): List<FeelingCheck> =
        state.feelings.filter { it.day == day }.sortedBy { it.createdAt }

    /** Average grid spot, or null if nothing was logged. */
    data class Spot(val energy: Int, val pleasant: Int, val count: Int) {
        val quadrant: Quadrant get() = Quadrant.of(energy, pleasant)
    }

    fun average(checks: List<FeelingCheck>): Spot? =
        if (checks.isEmpty()) null else Spot(
            checks.map { it.energy }.average().roundToInt(),
            checks.map { it.pleasant }.average().roundToInt(),
            checks.size,
        )

    /**
     * The week by time of day: one row per day (oldest first, ending today), one column per [DayPart].
     */
    fun weekByPart(state: JournalState, today: Long): List<Pair<Long, List<Spot?>>> =
        (today - 6..today).map { d ->
            val checks = state.feelings.filter { it.day == d }
            d to DayPart.entries.map { p -> average(checks.filter { it.part == p }) }
        }

    /**
     * One or two plain sentences about how parts of the day tend to feel, from the last [days] days.
     * Needs three check-ins in a part of the day, with one area of the grid in at least half of them.
     */
    fun partSummary(state: JournalState, today: Long, days: Int = 28): String? {
        val recent = state.feelings.filter { it.day > today - days }
        val lines = DayPart.entries.mapNotNull { p ->
            val inPart = recent.filter { it.part == p }
            if (inPart.size < 3) return@mapNotNull null
            val (q, n) = inPart.groupingBy { it.quadrant }.eachCount().maxBy { it.value }
            if (n * 2 < inPart.size) return@mapNotNull null
            Triple(p, q, n.toDouble() / inPart.size)
        }.sortedByDescending { it.third }.take(2).sortedBy { it.first.ordinal }
        if (lines.isEmpty()) return null
        return lines.joinToString(" ") { (p, q, share) ->
            val how = if (share >= 0.75) "usually" else "often"
            "${p.label}s are $how ${q.lower}."
        }
    }

    /** Mood for a day from every source: feeling check-ins, answered prompts and one-tap logs. */
    fun dayMood(state: JournalState, day: Long): Double? {
        val all = state.feelings.filter { it.day == day }.map { it.mood } +
            state.entries.filter { it.day == day && it.followUpOf == null && it.moodKnown }.map { it.mood } +
            state.moodLogs.filter { it.day == day }.map { it.mood }
        return all.takeIf { it.isNotEmpty() }?.average()
    }

    /** Stress for a day from feeling check-ins and answered prompts. */
    fun dayStress(state: JournalState, day: Long): Double? {
        val all = state.feelings.filter { it.day == day }.map { it.stress } +
            state.entries.filter { it.day == day && it.followUpOf == null && it.stressKnown }.map { it.stress }
        return all.takeIf { it.isNotEmpty() }?.average()
    }

    /** The latest check-in today, used as the mood and stress saved with a prompt answer. */
    fun latestToday(state: JournalState, today: Long): FeelingCheck? =
        state.feelings.filter { it.day == today }.maxByOrNull { it.createdAt }
}
