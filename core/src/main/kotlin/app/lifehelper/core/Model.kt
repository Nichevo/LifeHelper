package app.lifehelper.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The four content tracks the library is organised into. */
@Serializable
enum class Track {
    @SerialName("relationships") RELATIONSHIPS,
    @SerialName("stress") STRESS,
    @SerialName("self") SELF,
    @SerialName("neurodiversity") NEURODIVERSITY,
}

/** Kinds of item the library holds. */
@Serializable
enum class ItemType {
    @SerialName("prompt") PROMPT,
    @SerialName("practice") PRACTICE,
    @SerialName("quick_question") QUICK_QUESTION,
    @SerialName("learn") LEARN,
}

/** Areas the daily quick questions build up in the profile. Lifestyle areas are the casual ones. */
@Serializable
enum class ProfileArea(val lifestyle: Boolean = false) {
    @SerialName("stress_signals") STRESS_SIGNALS,
    @SerialName("recharge") RECHARGE,
    @SerialName("sensory") SENSORY,
    @SerialName("conflict") CONFLICT,
    @SerialName("care") CARE,
    @SerialName("values") VALUES,
    @SerialName("family") FAMILY,
    @SerialName("routines") ROUTINES(true),
    @SerialName("sleep") SLEEP(true),
    @SerialName("energy_times") ENERGY_TIMES(true),
    @SerialName("social") SOCIAL(true),
    @SerialName("interests") INTERESTS(true),
    @SerialName("food") FOOD(true),
    @SerialName("movement") MOVEMENT(true),
    @SerialName("home") HOME(true),
    @SerialName("screens") SCREENS(true),
    @SerialName("weekends") WEEKENDS(true),
    @SerialName("learning") LEARNING(true),
    @SerialName("communication") COMMUNICATION(true),
}

/** How a prompt or question is answered. Null means free writing (prompts) or pick one (questions). */
@Serializable
enum class Format(val label: String?) {
    @SerialName("write") WRITE(null),
    @SerialName("finish") FINISH("Finish the sentence"),
    @SerialName("list") LIST("Three quick ones"),
    @SerialName("choice") CHOICE("Pick the closest"),
    @SerialName("scale") SCALE("Somewhere from 1 to 5"),
    @SerialName("this_or_that") THIS_OR_THAT("This or that"),
    @SerialName("pick_any") PICK_ANY("Pick any"),
    @SerialName("pick_one") PICK_ONE("Pick one"),
    /** Two poles: a dot for "usually" and a band for "it depends". Choices are the left and right poles. */
    @SerialName("spectrum") SPECTRUM("Where do you sit?"),
    /** Two axes: choices are left, right, bottom, top. */
    @SerialName("grid") GRID("Place yourself"),
}

/** Who an entry or prompt is about. */
@Serializable
enum class PersonRole {
    @SerialName("partner") PARTNER,
    @SerialName("family") FAMILY,
    @SerialName("friend") FRIEND,
    @SerialName("work") WORK,
    @SerialName("self") SELF,
}

/** One item in the bundled library: a prompt, practice, quick question or learn card. */
@Serializable
data class LibraryItem(
    val id: String,
    val type: ItemType,
    val text: String,
    val track: Track,
    val approach: String,
    val skill: String? = null,
    val themes: List<String> = emptyList(),
    val people: List<PersonRole> = emptyList(),
    val depth: Int = 1,
    val example: String? = null,
    val choices: List<String> = emptyList(),
    val practice: String? = null,
    val area: ProfileArea? = null,
    val source: String? = null,
    /** Practices: the steps, in order. */
    val steps: List<String> = emptyList(),
    /** Practices: roughly how long it takes. */
    val minutes: Int? = null,
    /** Learn cards and practices: a short title. Lifestyle questions: the label for the answer. */
    val title: String? = null,
    /** Other ways to ask the same prompt, used in turn so it doesn't feel repeated. */
    val variants: List<String> = emptyList(),
    /** Asked a few days after answering, to see how things went. */
    val followUp: String? = null,
    val format: Format? = null,
)

/** The quick daily check-in. Mood and stress are 1 to 5. */
@Serializable
data class CheckIn(
    val day: Long,
    val mood: Int,
    val stress: Int,
    val personRole: PersonRole? = null,
) {
    init {
        require(mood in 1..5) { "mood must be 1 to 5" }
        require(stress in 1..5) { "stress must be 1 to 5" }
    }
}

/** Tone of a tagged entry or an edge in the connection web. */
@Serializable
enum class Tone { WARM, TENSE, MIXED }
