package app.lifehelper.core

data class CrisisLine(val name: String, val phone: String?, val text: String?, val note: String)

/** Support lines shown by the safety screen, chosen by the phone's region. */
object CrisisLines {
    private val byCountry = mapOf(
        "NZ" to listOf(
            CrisisLine("Need to talk? 1737", "1737", "1737", "Free call or text, any time"),
            CrisisLine("Lifeline", "0800543354", null, "Free, any time"),
            CrisisLine("Emergency", "111", null, "If you or someone else is in danger"),
        ),
        "AU" to listOf(
            CrisisLine("Lifeline", "131114", "0477131114", "Any time"),
            CrisisLine("Emergency", "000", null, "If you or someone else is in danger"),
        ),
        "GB" to listOf(
            CrisisLine("Samaritans", "116123", null, "Free, any time"),
            CrisisLine("Emergency", "999", null, "If you or someone else is in danger"),
        ),
        "US" to listOf(
            CrisisLine("988 Suicide & Crisis Lifeline", "988", "988", "Call or text, any time"),
            CrisisLine("Emergency", "911", null, "If you or someone else is in danger"),
        ),
        "CA" to listOf(
            CrisisLine("9-8-8 Suicide Crisis Helpline", "988", "988", "Call or text, any time"),
            CrisisLine("Emergency", "911", null, "If you or someone else is in danger"),
        ),
    )

    private val fallback = listOf(
        CrisisLine("Local emergency number", "112", null, "Works on most mobile phones worldwide"),
        CrisisLine("Find a helpline", null, null, "findahelpline.com lists free services by country"),
    )

    fun forCountry(code: String?): List<CrisisLine> = byCountry[code?.uppercase()] ?: fallback
}
