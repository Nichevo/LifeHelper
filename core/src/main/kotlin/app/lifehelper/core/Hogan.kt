package app.lifehelper.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A band from a Hogan report. HPI and MVPI use low, average and high; HDS uses risk zones. */
@Serializable
enum class HoganBand(val label: String, val value: Int) {
    @SerialName("low") LOW("Low", 25),
    @SerialName("average") AVERAGE("Average", 50),
    @SerialName("high") HIGH("High", 78),
    @SerialName("no_risk") NO_RISK("No risk", 15),
    @SerialName("low_risk") LOW_RISK("Low risk", 45),
    @SerialName("moderate_risk") MODERATE_RISK("Moderate risk", 75),
    @SerialName("high_risk") HIGH_RISK("High risk", 92),
}

/**
 * Results from the three Hogan reports, entered by the person or pasted from a report. These are
 * a real assessment, so they show on their own and stay separate from the app's estimates. A few
 * scales that line up with a lens also add one clue there.
 */
object Hogan {
    enum class Inventory(val short: String, val title: String, val bands: List<HoganBand>, val lens: Lens) {
        HPI("HPI", "Everyday personality", listOf(HoganBand.LOW, HoganBand.AVERAGE, HoganBand.HIGH), Lens.HOGAN_HPI),
        HDS("HDS", "Under pressure", listOf(HoganBand.NO_RISK, HoganBand.LOW_RISK, HoganBand.MODERATE_RISK, HoganBand.HIGH_RISK), Lens.HOGAN_HDS),
        MVPI("MVPI", "Motives and values", listOf(HoganBand.LOW, HoganBand.AVERAGE, HoganBand.HIGH), Lens.HOGAN_MVPI),
    }

    /** How strongly the report counts as a starting point, against about 1 for each answer. */
    const val REPORT_WEIGHT = 4.0

    fun dimId(key: String): String = "hogan.${key.substringAfter('.')}"

    fun inventoryOf(lens: Lens): Inventory? = Inventory.entries.firstOrNull { it.lens == lens }

    /** A link from a scale to a lens spectrum. [reverse] when a high score is the spectrum's left end. */
    data class Link(val dim: String, val reverse: Boolean = false, val weight: Double = 1.5)

    data class Scale(
        val key: String,
        val inventory: Inventory,
        val name: String,
        /** What the scale looks at, in our own words. */
        val about: String,
        val high: List<String>,
        val low: List<String>,
        val links: List<Link> = emptyList(),
        /** Other spellings seen in reports. */
        val aliases: List<String> = emptyList(),
    ) {
        val left: String get() = low.first()
        val right: String get() = high.first()
    }

    private fun s(key: String, inv: Inventory, name: String, about: String, high: List<String>, low: List<String>, vararg links: Link, aliases: List<String> = emptyList()) =
        Scale(key, inv, name, about, high, low, links.toList(), aliases)

    val scales: List<Scale> = listOf(
        s("hpi.adjustment", Inventory.HPI, "Adjustment", "How calm and steady you are under pressure.",
            listOf("Calm and even under stress", "Takes criticism in stride", "May miss when others are stressed"),
            listOf("Feels pressure keenly", "Quick to spot what could go wrong", "Open to feedback"),
            Link("b5.sens", reverse = true)),
        s("hpi.ambition", Inventory.HPI, "Ambition", "How much you push to lead, compete and get ahead.",
            listOf("Driven and competitive", "Takes charge", "Can be impatient with slower people"),
            listOf("Happy to let others lead", "Good team player", "Less driven by status"),
),
        s("hpi.sociability", Inventory.HPI, "Sociability", "How much you seek out and enjoy company.",
            listOf("Talkative and outgoing", "Dislikes working alone", "Can talk more than listen"),
            listOf("Quiet and reserved", "Fine working alone", "Listens well"),
            Link("b5.extra"), Link("type.ie", weight = 1.0)),
        s("hpi.sensitivity", Inventory.HPI, "Interpersonal Sensitivity", "How warm, tactful and easy to get on with you come across.",
            listOf("Warm and tactful", "Builds rapport easily", "May avoid hard conversations"),
            listOf("Frank and direct", "Independent", "Can seem blunt"),
            Link("b5.agree"), aliases = listOf("INTERPERSONAL SENSITIVITY")),
        s("hpi.prudence", Inventory.HPI, "Prudence", "How careful, organised and rule-following you are.",
            listOf("Organised and dependable", "Thorough", "Can be rigid"),
            listOf("Flexible and spontaneous", "Open to change", "Can be impulsive"),
            Link("b5.consc"), Link("type.jp", reverse = true, weight = 1.0)),
        s("hpi.inquisitive", Inventory.HPI, "Inquisitive", "How curious and full of ideas you are.",
            listOf("Curious and imaginative", "Big-picture thinker", "Easily bored by routine"),
            listOf("Practical and focused", "Good with detail", "Prefers the tried and tested"),
            Link("b5.open"), Link("type.sn", weight = 1.0)),
        s("hpi.learning", Inventory.HPI, "Learning Approach", "How much you enjoy formal learning and keeping up to date.",
            listOf("Enjoys reading and study", "Keeps up with new ideas", "Can over-value knowing"),
            listOf("Learns by doing", "Practical about training"),
            Link("val.learning", weight = 1.0), aliases = listOf("LEARNING APPROACH")),

        s("hds.excitable", Inventory.HDS, "Excitable", "Under strain: big highs about people or plans, then letdowns.",
            listOf("Moods can swing under stress", "Others may feel they're walking on eggshells"),
            listOf("Steady and even under pressure", "Rarely shows frustration")),
        s("hds.skeptical", Inventory.HDS, "Skeptical", "Under strain: expecting the worst of people's motives.",
            listOf("Quick to suspect others' motives", "Can hold grudges"),
            listOf("Trusting", "Gives people the benefit of the doubt"), aliases = listOf("SCEPTICAL")),
        s("hds.cautious", Inventory.HDS, "Cautious", "Under strain: holding back for fear of getting it wrong.",
            listOf("Slow to decide or try new things", "Worries about criticism"),
            listOf("Willing to take a chance", "Decides quickly")),
        s("hds.reserved", Inventory.HDS, "Reserved", "Under strain: pulling away and going quiet.",
            listOf("Withdraws when stressed", "Can seem cold or hard to reach", "Tough and independent"),
            listOf("Stays in touch with people under stress", "Shows they care")),
        s("hds.leisurely", Inventory.HDS, "Leisurely", "Under strain: agreeing on the outside, quietly resisting on the inside.",
            listOf("Can seem cooperative but go their own way", "Irritated by interruptions or requests"),
            listOf("Open about disagreeing", "Easy to work with")),
        s("hds.bold", Inventory.HDS, "Bold", "Under strain: overconfidence and finding it hard to admit mistakes.",
            listOf("Very self-assured", "Can overrate their own view"),
            listOf("Modest", "Open about mistakes")),
        s("hds.mischievous", Inventory.HDS, "Mischievous", "Under strain: testing limits and taking risks.",
            listOf("Charming and daring", "Can bend rules"),
            listOf("Plays it straight", "Keeps commitments"), aliases = listOf("MISCHIEVIOUS")),
        s("hds.colorful", Inventory.HDS, "Colorful", "Under strain: seeking attention and the spotlight.",
            listOf("Dramatic and entertaining", "Can talk over others"),
            listOf("Quiet under pressure", "Lets others shine"), aliases = listOf("COLOURFUL")),
        s("hds.imaginative", Inventory.HDS, "Imaginative", "Under strain: unusual ideas that others struggle to follow.",
            listOf("Original but sometimes hard to follow", "Can seem eccentric"),
            listOf("Practical and grounded under pressure")),
        s("hds.diligent", Inventory.HDS, "Diligent", "Under strain: perfectionism and trouble letting go.",
            listOf("Very high standards", "Can micromanage"),
            listOf("Relaxed about details", "Delegates easily")),
        s("hds.dutiful", Inventory.HDS, "Dutiful", "Under strain: pleasing others and not pushing back.",
            listOf("Eager to please", "Finds it hard to say no"),
            listOf("Independent", "Willing to push back")),

        s("mvpi.recognition", Inventory.MVPI, "Recognition", "How much you want to be noticed and appreciated.",
            listOf("Enjoys being seen", "Wants credit"), listOf("Happy out of the spotlight", "Shares credit easily")),
        s("mvpi.power", Inventory.MVPI, "Power", "How much you want to make an impact and get ahead.",
            listOf("Wants to make things happen", "Competitive"), listOf("Content to support others", "Less driven by winning"),
            Link("val.achievement", weight = 1.0), Link("val.status", weight = 1.0)),
        s("mvpi.hedonism", Inventory.MVPI, "Hedonism", "How much fun and enjoyment drive you.",
            listOf("Seeks fun and pleasure", "Likes a lively place"), listOf("Serious and restrained", "Prefers a calm, formal place"),
            Link("val.enjoyment")),
        s("mvpi.altruistic", Inventory.MVPI, "Altruistic", "How much helping others drives you.",
            listOf("Wants to help and serve", "Cares about the less fortunate"), listOf("Focused on getting things done", "Expects people to help themselves"),
            Link("val.fairness")),
        s("mvpi.affiliation", Inventory.MVPI, "Affiliation", "How much you want frequent contact and belonging.",
            listOf("Loves being part of a group", "Wants lots of contact"), listOf("Fine on their own", "Values independence")),
        s("mvpi.tradition", Inventory.MVPI, "Tradition", "How much custom, duty and the way things have been done matter.",
            listOf("Values customs and duty", "Respects how things have been done"), listOf("Open to new ways", "Questions convention"),
            Link("val.tradition")),
        s("mvpi.security", Inventory.MVPI, "Security", "How much you need safety, predictability and low risk.",
            listOf("Likes structure and certainty", "Avoids risk"), listOf("Comfortable with risk", "Fine with uncertainty"),
            Link("val.security")),
        s("mvpi.commerce", Inventory.MVPI, "Commerce", "How much money and business results matter.",
            listOf("Motivated by money and results", "Watches the bottom line"), listOf("Less driven by money", "Values other rewards")),
        s("mvpi.aesthetics", Inventory.MVPI, "Aesthetics", "How much look, feel and quality matter.",
            listOf("Cares how things look and feel", "Values creativity"), listOf("Function over form", "Practical about style")),
        s("mvpi.science", Inventory.MVPI, "Science", "How much you want to understand things through data and reason.",
            listOf("Wants evidence and data", "Curious how things work"), listOf("Trusts gut feel", "Decides more by intuition"),
            Link("val.learning", weight = 0.7)),
    )

    val byKey: Map<String, Scale> = scales.associateBy { it.key }

    fun scalesOf(inv: Inventory): List<Scale> = scales.filter { it.inventory == inv }

    // ---- Entering results -----------------------------------------------------------------

    fun setBand(state: JournalState, key: String, band: HoganBand?, today: Long): JournalState {
        val p = state.profile
        val next = if (band == null) p.hogan - key else p.hogan + (key to band)
        return state.copy(profile = p.copy(hogan = next, hoganDay = if (next.isEmpty()) null else p.hoganDay ?: today))
    }

    fun setTaken(state: JournalState, taken: String): JournalState =
        state.copy(profile = state.profile.copy(hoganTaken = taken.trim().ifEmpty { null }))

    fun clear(state: JournalState): JournalState =
        state.copy(profile = state.profile.copy(hogan = emptyMap(), hoganTaken = null, hoganDay = null))

    private val bandWords = listOf(
        "NO RISK" to HoganBand.NO_RISK, "LOW RISK" to HoganBand.LOW_RISK, "MODERATE RISK" to HoganBand.MODERATE_RISK, "HIGH RISK" to HoganBand.HIGH_RISK,
        "LOW" to HoganBand.LOW, "AVERAGE" to HoganBand.AVERAGE, "MODERATE" to HoganBand.AVERAGE, "HIGH" to HoganBand.HIGH,
    )

    /**
     * Reads "SCALE - BAND" headings from text copied out of a Hogan report, such as
     * "PRUDENCE - HIGH" or "CAUTIOUS - MODERATE RISK". Returns scale key to band.
     */
    fun parse(text: String): Map<String, HoganBand> {
        val names = scales.flatMap { sc -> (listOf(sc.name.uppercase()) + sc.aliases).map { it to sc } }.toMap()
        val out = linkedMapOf<String, HoganBand>()
        for (raw in text.lines()) {
            val line = raw.trim().uppercase().replace('–', '-').replace('—', '-')
            val dash = line.indexOf(" - ").takeIf { it > 0 } ?: line.indexOf('-').takeIf { it > 0 } ?: continue
            val name = line.substring(0, dash).trim()
            val bandText = line.substring(dash + 1).trimStart('-', ' ').trim().replace(Regex("\\s+"), " ")
            val scale = names[name] ?: continue
            val band = bandWords.firstOrNull { it.first == bandText }?.second ?: continue
            val fixed = when {
                scale.inventory == Inventory.HDS && band in listOf(HoganBand.LOW, HoganBand.AVERAGE, HoganBand.HIGH) -> null
                scale.inventory != Inventory.HDS && band !in scale.inventory.bands -> null
                else -> band
            } ?: continue
            out[scale.key] = fixed
        }
        return out
    }

    fun importText(state: JournalState, text: String, today: Long): Pair<JournalState, Int> {
        val found = parse(text)
        if (found.isEmpty()) return state to 0
        val p = state.profile
        return state.copy(profile = p.copy(hogan = p.hogan + found, hoganDay = p.hoganDay ?: today)) to found.size
    }

    // ---- Clues ----------------------------------------------------------------------------

    /**
     * The report as a starting clue on each Hogan scale's own spectrum (weighted, so new answers
     * move it gradually), plus one lighter clue for each other lens spectrum it lines up with.
     */
    fun clues(state: JournalState): List<Clue> {
        val day = state.profile.hoganDay ?: return emptyList()
        val taken = state.profile.hoganTaken?.let { " (taken $it)" } ?: ""
        return state.profile.hogan.flatMap { (key, band) ->
            val scale = byKey[key] ?: return@flatMap emptyList()
            (listOf(Link(dimId(key), weight = REPORT_WEIGHT)) + scale.links).map { link ->
                Clue(
                    id = "h:$key:${link.dim}",
                    dim = link.dim,
                    value = if (link.reverse) 100 - band.value else band.value,
                    day = day,
                    source = ClueSource.ASSESSMENT,
                    text = "Hogan ${scale.inventory.short}$taken: ${scale.name} ${band.label.lowercase()}.",
                    weight = link.weight,
                    borrowedFrom = scale.inventory.lens.takeIf { link.dim != dimId(key) },
                )
            }
        }
    }

    // ---- Explainers -----------------------------------------------------------------------

    fun guide(inv: Inventory): LensGuide = LensGuide(
        lens = inv.lens,
        intro = when (inv) {
            Inventory.HPI -> "The Hogan Personality Inventory looks at your everyday personality: how you tend to come across when things are going normally. It has seven scales, and there are upsides to both high and low scores."
            Inventory.HDS -> "The Hogan Development Survey looks at what can show up under strain: when you're tired, stressed or not paying attention. Most of these are strengths turned up too far. Higher zones mean it's more likely to show."
            Inventory.MVPI -> "The Hogan Motives, Values and Preferences Inventory looks at what drives you: what you want, what you enjoy and the kind of place you fit in. High scores are strong drivers; low scores matter less to you."
        },
        typesHeading = "The ${scalesOf(inv).size} scales",
        types = scalesOf(inv).flatMap { sc ->
            listOf(
                TypeInfo("${sc.key}:high", "${sc.name}: ${if (inv == Inventory.HDS) "higher risk" else "high"}", sc.about, sc.high, sc.name),
                TypeInfo("${sc.key}:low", "${sc.name}: ${if (inv == Inventory.HDS) "lower risk" else "low"}", sc.about, sc.low, sc.name),
            )
        },
        differences = when (inv) {
            Inventory.HPI -> listOf(
                "The HPI is close to the Big Five: adjustment is the other side of emotional sensitivity, sociability is like extraversion, prudence like conscientiousness, and inquisitive like openness.",
                "Ambition and sociability split extraversion in two: wanting to lead, and wanting company.",
            )
            Inventory.HDS -> listOf(
                "Excitable, skeptical, cautious, reserved and leisurely are ways of moving away from people under strain.",
                "Bold, mischievous, colorful and imaginative are ways of moving against people: pushing, charming or standing out.",
                "Diligent and dutiful are ways of moving toward people: trying to please or get it perfect.",
            )
            Inventory.MVPI -> listOf(
                "The MVPI is about what you want, while the HPI is about how you come across. Someone can be quiet (low sociability) and still value belonging (high affiliation).",
                "Values that fit the place you work or live tend to feel energising; values that clash feel draining.",
            )
        },
        evidence = "A well-established set of workplace assessments with a large research base. The results you entered stay as a record; the app's reading starts there and moves only as your answers pull it.",
    )

    /** The band the report gave for the scale behind a spectrum, if entered. */
    fun reportBand(state: JournalState, dimId: String): HoganBand? =
        scales.firstOrNull { dimId(it.key) == dimId }?.let { state.profile.hogan[it.key] }
}
