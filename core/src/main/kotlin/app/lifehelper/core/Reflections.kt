package app.lifehelper.core

/**
 * Rule-based reflections, used when the on-device model is unavailable and as the
 * fallback when its output fails checks. Plain, literal language; no diagnosis.
 */
object Reflections {

    private data class Lens(val skill: String, val question: String)

    private val lenses = mapOf(
        "gottman" to Lens(
            "Noticing small bids for attention, and how you answer them, is the skill here.",
            "What would turning toward the next one look like?",
        ),
        "eft" to Lens(
            "Naming the softer feeling under a reaction makes it easier for the other person to respond kindly.",
            "How could you say that softer feeling out loud, in one sentence?",
        ),
        "double-empathy" to Lens(
            "Misunderstandings between different ways of thinking go both ways. Neither side is simply wrong.",
            "What one sentence would have made your meaning clearer to them?",
        ),
        "nvc" to Lens(
            "Naming the need is the first step towards asking for it clearly.",
            "What small, specific request would help meet that need?",
        ),
        "stress-inoculation" to Lens(
            "Planning for a hard moment before it arrives lowers its sting.",
            "What is the first thing you will do if it starts to go badly?",
        ),
        "mindfulness" to Lens(
            "Noticing where stress sits in your body gives you an early warning.",
            "What helps that part of your body settle?",
        ),
        "problem-solving" to Lens(
            "Separating what you control from what you don't stops energy draining into the second.",
            "What is one step on the part you control?",
        ),
        "energy-accounting" to Lens(
            "Tracking what drains and restores you helps you plan your energy, like a budget.",
            "What could you add tomorrow to put some energy back?",
        ),
        "act" to Lens(
            "Small actions that match your values count, even on hard days.",
            "When today or tomorrow could you do that one action?",
        ),
        "cbt" to Lens(
            "The story we tell about what others meant is a guess, and guesses can be checked.",
            "What is another explanation that fits the facts?",
        ),
        "compassion-focused" to Lens(
            "Talking to yourself the way you would to a friend calms the body and the mind.",
            "Can you say that to yourself now, once?",
        ),
        "attachment" to Lens(
            "Knowing what helps you feel safe with someone makes it easier to ask for it.",
            "What is one way you could ask for that, in a sentence?",
        ),
        "assertiveness" to Lens(
            "A clear, calm limit protects your energy and is easier for others to respect than a hint.",
            "What is the shortest sentence that says your limit?",
        ),
        "dbt" to Lens(
            "Big feelings pass faster when you work with your body first, then think.",
            "What helped even a little, and could you use it again?",
        ),
        "behavioural-activation" to Lens(
            "Small actions often lift mood before motivation shows up.",
            "What is one small thing you could do tomorrow, and when?",
        ),
        "positive-psychology" to Lens(
            "Noticing what went well, and why, trains your attention to spot it again.",
            "What made that possible?",
        ),
        "narrative" to Lens(
            "You are more than one problem. Stepping back to see the wider story can show other paths.",
            "What does this chapter show about what you care about?",
        ),
        "solution-focused" to Lens(
            "Looking at what is already working, even a little, points to the next step.",
            "What would be the first small sign of one step better?",
        ),
        "sensory-awareness" to Lens(
            "Your sensory needs are real information, not fussiness. Reducing load early works best.",
            "What one change to your surroundings would help most next time?",
        ),
    )

    private val default = Lens(
        "Putting it into words is already useful.",
        "What is one small thing you want to remember from this?",
    )

    /** Approaches with their own lens; the rest use the default. */
    val approaches: Set<String> get() = lenses.keys

    /** [memory] is an optional line about what helped last time, from [Memory.recall]. */
    fun forEntry(item: LibraryItem, choice: String?, text: String, memory: String? = null): String {
        val lens = lenses[item.approach] ?: default
        val opener = when {
            text.isNotBlank() && choice != null -> "Thanks for answering. You picked \"$choice\" and added some detail."
            text.isNotBlank() -> "Thanks for writing that down."
            choice != null -> "You picked \"$choice\"."
            else -> "Thanks for checking in."
        }
        return listOfNotNull(opener, memory, lens.skill, lens.question).joinToString(" ")
    }
}
