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

/** Areas the daily quick questions build up in the profile. */
@Serializable
enum class ProfileArea {
    @SerialName("stress_signals") STRESS_SIGNALS,
    @SerialName("recharge") RECHARGE,
    @SerialName("sensory") SENSORY,
    @SerialName("conflict") CONFLICT,
    @SerialName("care") CARE,
    @SerialName("values") VALUES,
    @SerialName("family") FAMILY,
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
    /** Learn cards and practices: a short title. */
    val title: String? = null,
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
