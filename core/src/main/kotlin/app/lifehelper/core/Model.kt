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

/**
 * When in the day a prompt fits. Questions that look back on the day ("what stressed you
 * today?") wait until later; questions about last night or the day ahead fit the morning.
 */
@Serializable
enum class PromptTime {
    @SerialName("morning") MORNING,
    @SerialName("later") LATER,
    @SerialName("anytime") ANYTIME;

    /** Whether a prompt tagged with this part fits at [hour] (0 to 23, local time). */
    fun fits(hour: Int): Boolean = when (this) {
        ANYTIME -> true
        MORNING -> hour in MORNING_START until MORNING_END
        LATER -> hour >= LATER_START || hour < MORNING_START
    }

    companion object {
        /** Morning prompts show from 4am until midday. */
        const val MORNING_START = 4
        const val MORNING_END = 12
        /** Look-back-on-the-day prompts show from 2pm until 4am. */
        const val LATER_START = 14
    }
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
    /** Questions that fill in the personality lenses. */
    @SerialName("personality") PERSONALITY,
    @SerialName("closeness") CLOSENESS,
    @SerialName("inner") INNER,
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
    @SerialName("travel") TRAVEL(true),
    @SerialName("music") MUSIC(true),
    @SerialName("work_life") WORK_LIFE(true),
}

/**
 * What a scene question is really asking, from its first choice (left) to its second (right).
 * The same axis asked in different settings shows whether an answer depends on the moment.
 */
@Serializable
enum class Axis(val left: String, val right: String) {
    @SerialName("familiar_new") FAMILIAR_NEW("the familiar", "something new"),
    @SerialName("planned_spontaneous") PLANNED_SPONTANEOUS("having it planned", "deciding on the spot"),
    @SerialName("quiet_lively") QUIET_LIVELY("quiet", "lively"),
    @SerialName("simple_fancy") SIMPLE_FANCY("keeping it simple", "going all out"),
}

/** The kind of moment a scene question puts you in. */
@Serializable
enum class Setting(val phrase: String) {
    @SerialName("arranging") ARRANGING("when you're the one arranging it"),
    @SerialName("shared") SHARED("when you're sharing it with others"),
    @SerialName("making") MAKING("when you're making something"),
    @SerialName("everyday") EVERYDAY("on an ordinary day"),
    @SerialName("special") SPECIAL("on a special occasion"),
}

/**
 * What yesterday looked like, from the time the person's location app (LifeData) summed up, or
 * from their ring's readings (HealthDashboard).
 */
@Serializable
enum class DayShape {
    /** A lot more time with people than usual. */
    @SerialName("long-social") LONG_SOCIAL,
    /** A long day at work. */
    @SerialName("long-work") LONG_WORK,
    /** Home all day. */
    @SerialName("stayed-home") STAYED_HOME,
    /** Away from home most of the day. */
    @SerialName("out-all-day") OUT_ALL_DAY,
    /** Little time with people for a few days, for someone who usually has more. */
    @SerialName("quiet-days") QUIET_DAYS,
    /** Some time exercising. */
    @SerialName("moved") MOVED,
    /** The ring counted more high stress than most of the person's days. */
    @SerialName("body-stress") BODY_STRESS,
    /** The ring's last night looked run down: readiness or HRV in the person's lowest quarter. */
    @SerialName("run-down") RUN_DOWN,
    /** The ring saw a high-stress day that the person said felt calm. */
    @SerialName("body-unnoticed") BODY_UNNOTICED,
    /** The person said the day felt very stressful while the ring stayed quiet. */
    @SerialName("felt-not-body") FELT_NOT_BODY,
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
    /** Prompts: when in the day it fits. */
    val time: PromptTime = PromptTime.ANYTIME,
    /** Spectrums in the "How you lean" lenses that an answer to this gives a clue for. */
    val lenses: List<LensLink> = emptyList(),
    /** Scene questions: what the two choices stand for, first choice on the left. */
    val axis: Axis? = null,
    /** Scene questions: the kind of moment it puts you in. */
    val setting: Setting? = null,
    /** A playful, made-up scene rather than an everyday one. Only now and then. */
    val imagined: Boolean = false,
    /** Prompts: only asked the day after a day of this shape, from the person's location app. */
    val afterDay: DayShape? = null,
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
