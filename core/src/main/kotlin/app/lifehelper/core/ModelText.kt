package app.lifehelper.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Prompts for the on-device model, and strict checks on what comes back.
 * Anything that fails a check is thrown away and the rule-based result is kept.
 * The model only ever sees text on the phone; nothing here sends anything anywhere.
 */
object ModelText {

    private const val STYLE =
        "Use plain, literal, direct language. No idioms, no sarcasm, no diagnosis, no labels for people. " +
            "Do not tell the person what they feel; describe what they wrote. " +
            "Be warm but brief. Affirm different ways of thinking and sensing as valid."

    // ---- Safety ------------------------------------------------------------------------

    fun safetyPrompt(text: String): String =
        "You check journal entries for risk. Answer with exactly one word.\n" +
            "URGENT: the writer may be at risk of suicide or self-harm, or is in immediate danger.\n" +
            "SUPPORT: the writer describes being hurt, threatened, controlled or feeling hopeless.\n" +
            "NONE: anything else, including ordinary stress, sadness and arguments.\n\n" +
            "Entry:\n\"\"\"\n${clip(text, 1500)}\n\"\"\"\n\nAnswer:"

    /** The model can only raise the level, never lower the keyword check. */
    fun parseSafety(raw: String?): Safety.Level? {
        val word = raw?.trim()?.uppercase()?.takeWhile { it.isLetter() } ?: return null
        return when (word) {
            "URGENT" -> Safety.Level.URGENT
            "SUPPORT" -> Safety.Level.SUPPORT
            "NONE" -> Safety.Level.NONE
            else -> null
        }
    }

    fun combineSafety(rules: Safety.Level, model: Safety.Level?): Safety.Level =
        if (model != null && model.ordinal > rules.ordinal) model else rules

    // ---- Tags --------------------------------------------------------------------------

    fun tagPrompt(promptText: String, choice: String?, text: String): String =
        "Read the journal entry and return JSON only, with this shape:\n" +
            "{\"emotions\":[],\"themes\":[],\"traps\":[],\"tone\":\"warm|tense|mixed|none\"}\n" +
            "Use only these values.\n" +
            "emotions: ${Tagger.emotions.keys.joinToString(", ")}\n" +
            "themes: ${Tagger.themes.keys.joinToString(", ")}\n" +
            "traps: ${Tagger.traps.keys.joinToString(", ")}\n" +
            "Only include a value if the entry clearly supports it. Empty lists are fine.\n\n" +
            "Question: $promptText\n" +
            (choice?.let { "Picked: $it\n" } ?: "") +
            "Entry:\n\"\"\"\n${clip(text, 1500)}\n\"\"\"\n\nJSON:"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Parses the model's JSON, keeping only known values. Null if it is not usable. */
    fun parseTags(raw: String?): EntryTags? {
        val body = raw?.let { firstJsonObject(it) } ?: return null
        val obj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        fun list(key: String, allowed: Set<String>): List<String> =
            (obj[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase() }
                ?.filter { it in allowed }?.distinct() ?: emptyList()
        val tone = when ((obj["tone"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()) {
            "warm" -> Tone.WARM
            "tense" -> Tone.TENSE
            "mixed" -> Tone.MIXED
            else -> null
        }
        return EntryTags(
            emotions = list("emotions", Tagger.emotions.keys),
            themes = list("themes", Tagger.themes.keys),
            traps = list("traps", Tagger.traps.keys),
            tone = tone,
            byModel = true,
        )
    }

    /** Model tags win where present; rule tags fill gaps. People always come from rules. */
    fun mergeTags(rules: EntryTags, model: EntryTags?, promptThemes: List<String>): EntryTags {
        if (model == null) return rules
        return EntryTags(
            people = rules.people,
            emotions = model.emotions.ifEmpty { rules.emotions },
            themes = (model.themes + promptThemes).distinct().sorted().ifEmpty { rules.themes },
            traps = model.traps,
            tone = model.tone ?: rules.tone,
            byModel = true,
        )
    }

    private fun firstJsonObject(s: String): String? {
        val start = s.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> if (--depth == 0) return s.substring(start, i + 1)
            }
        }
        return null
    }

    // ---- Reflection --------------------------------------------------------------------

    fun reflectionPrompt(item: LibraryItem, choice: String?, text: String, facts: List<String>, memory: String? = null): String =
        "You help someone reflect on a short journal answer. Approach: ${Patterns.approachLabel(item.approach)}" +
            (item.skill?.let { ", skill: $it" } ?: "") + ".\n" +
            STYLE + "\n" +
            "Write 2 or 3 short sentences: first say back the key point of what they wrote, " +
            "then name the skill in one sentence, then ask exactly one open question. " +
            "End with the question. At most 60 words. No lists, no quotes, no advice to leave anyone.\n" +
            (if (facts.isNotEmpty()) "Things they have confirmed about themselves: ${facts.take(5).joinToString("; ")}\n" else "") +
            (memory?.let { "Something from their own history you may mention in one short clause: $it\n" } ?: "") +
            "\nQuestion they answered: ${item.text}\n" +
            (choice?.let { "Picked: $it\n" } ?: "") +
            "Their answer:\n\"\"\"\n${clip(text, 1500)}\n\"\"\"\n\nReflection:"

    private val banned = listOf(
        "diagnos", "disorder", "narcissis", "toxic", "gaslight", "you should leave", "break up with",
        "therapist says", "as an ai", "language model", "http", "www.", "abusive",
    )

    /** Returns a cleaned reflection, or null if it breaks any rule. */
    fun checkReflection(raw: String?): String? {
        var s = raw?.trim() ?: return null
        s = s.removePrefix("Reflection:").trim().trim('"', '“', '”').trim()
        s = s.replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return null
        val words = s.split(' ').size
        if (words < 8 || words > 80) return null
        if (s.count { it == '?' } != 1 || !s.endsWith("?")) return null
        val lower = s.lowercase()
        if (banned.any { it in lower }) return null
        if (s.contains('*') || s.contains('#') || s.lines().size > 1) return null
        return s
    }

    private fun clip(s: String, max: Int): String = if (s.length <= max) s else s.take(max) + "…"
}
