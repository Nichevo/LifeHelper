package app.lifehelper.core

import kotlin.math.abs

/**
 * Plain-language explainers for each lens: what it is, every type or end in it with its
 * characteristics, and how the types differ. Shown from "About the types" on Me > Profiles.
 */
data class LensGuide(
    /** Null for guides that aren't a lens, such as the Hogan reports. */
    val lens: Lens?,
    /** What this lens looks at, in a sentence or two. */
    val intro: String,
    /** Heading for the list of types, such as "The 16 types" or "The five traits". */
    val typesHeading: String,
    val types: List<TypeInfo>,
    /** Short lines on how the types differ from each other. */
    val differences: List<String>,
    /** How much research is behind this lens. */
    val evidence: String,
    val title: String = lens?.title ?: "",
)

/** One type, style, trait or end of a spectrum. */
data class TypeInfo(
    /** Stable key used to mark the one closest to you. */
    val key: String,
    val name: String,
    /** One line that sums it up. */
    val tagline: String,
    val traits: List<String>,
    /** Optional group, such as "Doing" for a strength or "Analysts" for a type. */
    val group: String? = null,
)

object LensGuides {
    fun of(lens: Lens): LensGuide = all.getValue(lens)

    /**
     * Keys of the types your current readings point to, for a "Closest to you" mark.
     * Empty while there isn't enough to go on.
     */
    fun closest(lens: Lens, est: Map<String, Estimate>): Set<String> {
        fun lean(id: String): Int? = est[id]?.takeIf { it.sure != Sureness.EARLY || it.setByYou }?.usual
        fun side(id: String, left: String, right: String): Set<String> {
            val v = lean(id) ?: return emptySet()
            return when {
                v < 42 -> setOf(left)
                v > 58 -> setOf(right)
                else -> emptySet()
            }
        }
        fun high(ids: List<Pair<String, String>>): Set<String> =
            ids.mapNotNull { (id, key) -> lean(id)?.let { key to it } }.filter { it.second >= 62 }.sortedByDescending { it.second }.take(3).map { it.first }.toSet()
        return when (lens) {
            Lens.TYPE -> Lenses.typeLetters(est).takeIf { '?' !in it }?.let { setOf(it) }.orEmpty()
            Lens.DISC -> Lenses.discStyle(est)?.let { setOf(it.letter.toString()) }.orEmpty()
            Lens.ATTACHMENT -> listOf("partner", "family", "friend").mapNotNull { k ->
                val worry = lean("att.worry.$k") ?: return@mapNotNull null
                val space = lean("att.distance.$k") ?: return@mapNotNull null
                if (abs(worry - 50) < 8 && abs(space - 50) < 8) null
                else when {
                    worry < 50 && space < 50 -> "secure"
                    worry >= 50 && space < 50 -> "anxious"
                    worry < 50 -> "avoidant"
                    else -> "fearful"
                }
            }.toSet()
            Lens.BIG_FIVE -> Lenses.dimsOf(lens).flatMap { side(it.id, "${it.id}:low", "${it.id}:high") }.toSet()
            Lens.CONFLICT -> {
                val t = lean("conf.timing")
                val a = lean("conf.aim")
                if (t == null || a == null || abs(t - 50) < 8 || abs(a - 50) < 8) emptySet()
                else setOf((if (t < 50) "pause" else "now") + "-" + (if (a < 50) "understood" else "fix"))
            }
            Lens.LOVE -> high(Lenses.dimsOf(lens).filter { !it.giving }.map { it.id to it.id.removePrefix("love.") })
            Lens.VALUES -> high(Lenses.dimsOf(lens).map { it.id to it.id })
            Lens.STRENGTHS -> Lenses.topStrengths(est, 5).filter { it.sure != Sureness.EARLY || it.setByYou || it.clues > 0 }.map { it.dim.id }.toSet()
            Lens.HOGAN_HPI, Lens.HOGAN_HDS, Lens.HOGAN_MVPI ->
                Hogan.scalesOf(Hogan.inventoryOf(lens)!!).flatMap { side(Hogan.dimId(it.key), "${it.key}:low", "${it.key}:high") }.toSet()
            Lens.SENSORY -> side("sens.level", "low", "high")
            Lens.SELF_KINDNESS -> Lenses.dimsOf(lens).flatMap { side(it.id, "${it.id}:left", "${it.id}:right") }.toSet()
            else -> Lenses.dimsOf(lens).filter { it.base == null }.flatMap { side(it.id, "${it.id}:left", "${it.id}:right") }.toSet()
        }
    }

    private fun t(key: String, name: String, tagline: String, vararg traits: String, group: String? = null) =
        TypeInfo(key, name, tagline, traits.toList(), group)

    /** The temperament-style group a four-letter type is usually placed in. */
    private fun mbtiGroup(code: String): String = when {
        code[1] == 'N' && code[2] == 'T' -> "Analysts (NT)"
        code[1] == 'N' && code[2] == 'F' -> "Idealists (NF)"
        code[3] == 'J' -> "Guardians (SJ)"
        else -> "Explorers (SP)"
    }

    private val sixteen = listOf(
        "INTJ" to ("The quiet strategist" to listOf("Builds long-range plans and sticks to them", "Trusts their own judgement", "Can seem distant when focused")),
        "INTP" to ("The puzzle solver" to listOf("Loves taking ideas apart to see how they work", "Questions everything, including themselves", "May leave the practical bits for later")),
        "ENTJ" to ("The organiser in charge" to listOf("Sets direction and moves people toward it", "Direct and decisive", "Can push too hard on others' pace")),
        "ENTP" to ("The idea sparker" to listOf("Quick, playful debater", "Sees possibilities others miss", "Gets bored once the new wears off")),
        "INFJ" to ("The quiet guide" to listOf("Reads people deeply", "Driven by a private sense of meaning", "Needs real alone time to recover")),
        "INFP" to ("The inner idealist" to listOf("Lives by personal values", "Gentle and imaginative", "Takes criticism to heart")),
        "ENFJ" to ("The encourager" to listOf("Brings out the best in people", "Warm, persuasive and organised", "Can neglect their own needs")),
        "ENFP" to ("The enthusiast" to listOf("Energised by people and possibilities", "Warm and spontaneous", "Starts more than they finish")),
        "ISTJ" to ("The steady keeper" to listOf("Reliable, thorough and loyal", "Values proven ways of doing things", "Can be slow to warm to change")),
        "ISFJ" to ("The quiet carer" to listOf("Remembers what matters to people", "Looks after others in practical ways", "May hide their own needs")),
        "ESTJ" to ("The manager" to listOf("Gets things organised and done", "Clear about rules and roles", "Can come across as blunt")),
        "ESFJ" to ("The host" to listOf("Keeps people connected and looked after", "Notices what others need", "Feels conflict keenly")),
        "ISTP" to ("The hands-on fixer" to listOf("Calm in a crisis", "Learns by taking things apart", "Keeps feelings private")),
        "ISFP" to ("The gentle maker" to listOf("Lives in the moment", "Expresses themselves through doing and making", "Avoids conflict")),
        "ESTP" to ("The doer" to listOf("Quick to act and adapt", "Thrives on action and challenge", "Can skip the long-term thinking")),
        "ESFP" to ("The entertainer" to listOf("Fun, warm and in the moment", "Brings energy to a room", "Can dodge hard planning")),
    )

    private val all: Map<Lens, LensGuide> by lazy { listOf(
        LensGuide(
            Lens.TYPE,
            "Four pairs of everyday preferences. Each pair gives one letter, and the four letters make one of 16 types. Everyone uses both sides of each pair; the type is just which side feels more natural.",
            "The four pairs and the 16 types",
            listOf(
                t("I", "Introversion (I)", "Recharges with quiet and time alone", "Thinks before speaking", "Prefers a few deep conversations", "Drained by long social stretches", group = "The four pairs"),
                t("E", "Extraversion (E)", "Recharges with people and activity", "Thinks out loud", "Enjoys a wide circle", "Restless after too much time alone", group = "The four pairs"),
                t("S", "Sensing (S)", "Trusts what's concrete and present", "Notices details and facts", "Likes practical, proven steps", group = "The four pairs"),
                t("N", "Intuition (N)", "Trusts patterns and possibilities", "Sees the big picture first", "Enjoys ideas and what could be", group = "The four pairs"),
                t("T", "Thinking (T)", "Decides by logic and fairness", "Weighs pros and cons", "Values being consistent", group = "The four pairs"),
                t("F", "Feeling (F)", "Decides by values and people", "Weighs how it affects others", "Values harmony", group = "The four pairs"),
                t("J", "Judging (J)", "Likes things planned and settled", "Enjoys finishing and deciding", "Feels uneasy with loose ends", group = "The four pairs"),
                t("P", "Perceiving (P)", "Likes keeping options open", "Enjoys starting and exploring", "Feels boxed in by tight plans", group = "The four pairs"),
            ) + sixteen.map { (code, v) -> TypeInfo(code, "$code · ${v.first}", v.first, v.second, mbtiGroup(code)) },
            listOf(
                "The middle two letters (S or N, T or F) shape how someone takes in the world and decides. They give the four groups below.",
                "The first letter is about energy, not shyness: an introvert can be very social, then need quiet to recover.",
                "J and P are about how you like your days, not how tidy or clever you are.",
                "Two people with the same four letters can still be very different. The letters say where you lean, not how far.",
            ),
            "Popular and easy to talk about, but research backs it less than the Big Five. People often get a different type on a retest, because most of us sit near the middle on at least one pair.",
        ),
        LensGuide(
            Lens.BIG_FIVE,
            "Five broad traits that personality research finds again and again, across countries and languages. Each one is a scale, not a type: most people sit somewhere in the middle.",
            "The five traits, high and low",
            listOf(
                t("b5.open:high", "High openness", "Curious and drawn to the new", "Enjoys art, ideas and travel", "Likes variety", "Comfortable with the unusual", group = "Openness"),
                t("b5.open:low", "Low openness", "Grounded and prefers the familiar", "Practical and down to earth", "Likes knowing what to expect", group = "Openness"),
                t("b5.consc:high", "High conscientiousness", "Organised and reliable", "Plans ahead", "Finishes what they start", "Can be hard on themselves about standards", group = "Conscientiousness"),
                t("b5.consc:low", "Low conscientiousness", "Flexible and spontaneous", "Goes with the flow", "Relaxed about plans", "May struggle with routine tasks", group = "Conscientiousness"),
                t("b5.extra:high", "High extraversion", "Outgoing and energetic", "Seeks company and excitement", "Talks easily", group = "Extraversion"),
                t("b5.extra:low", "Low extraversion", "Quiet and reserved", "Enjoys calm and time alone", "Listens more than talks", group = "Extraversion"),
                t("b5.agree:high", "High agreeableness", "Warm and cooperative", "Trusts and helps others", "Avoids conflict", "May find it hard to say no", group = "Agreeableness"),
                t("b5.agree:low", "Low agreeableness", "Direct and challenging", "Questions others' motives", "Comfortable with disagreement", group = "Agreeableness"),
                t("b5.sens:high", "High emotional sensitivity", "Feels things strongly", "Notices worry and stress quickly", "Moved deeply by good things too", group = "Emotional sensitivity"),
                t("b5.sens:low", "Low emotional sensitivity", "Even and steady", "Recovers quickly from setbacks", "Rarely rattled", group = "Emotional sensitivity"),
            ),
            listOf(
                "Each trait is separate: you can be high in one and low in another in any mix.",
                "Neither end is better. Low agreeableness helps in negotiating; high sensitivity helps notice when something is wrong.",
                "Extraversion here overlaps with Myers-Briggs I and E, and openness with S and N.",
            ),
            "The best-researched personality lens. Traits are fairly stable in adults but can shift slowly over years.",
        ),
        LensGuide(
            Lens.ATTACHMENT,
            "How safe closeness feels. Two things are measured: how much you worry about the bond, and how much you pull away to keep space. Together they give four styles, and your style can differ with a partner, family and friends.",
            "The four styles",
            listOf(
                t("secure", "Secure", "Low worry, easy with closeness", "Trusts that others will be there", "Asks for what they need", "Can be close and still independent"),
                t("anxious", "Anxious", "High worry, wants closeness", "Watches for signs of distance", "Needs reassurance", "Can feel hurt by small changes"),
                t("avoidant", "Avoidant", "Low worry, wants space", "Values independence highly", "Uncomfortable leaning on others", "Pulls back when things get intense"),
                t("fearful", "Fearful-avoidant", "High worry and wants space", "Wants closeness but fears it", "Swings between reaching out and pulling back", "Often shaped by past hurt"),
            ),
            listOf(
                "Anxious and avoidant both come from wanting to feel safe; one reaches out, the other pulls away.",
                "An anxious and an avoidant partner can set each other off: one chases, the other retreats.",
                "Styles can move toward secure over time, especially in a steady, kind relationship.",
            ),
            "Well researched in adult relationships. It works best as two sliding scales rather than four boxes.",
        ),
        LensGuide(
            Lens.DISC,
            "Two everyday leanings: is your pace bold and fast or steady and reserved, and do you lean toward tasks or people? The four corners give four styles. Most people use more than one, and it can change with who you're with.",
            "The four styles",
            listOf(
                t("D", "D · Dominance", "Bold and focused on results", "Decisive and direct", "Enjoys a challenge", "Can seem impatient"),
                t("I", "I · Influence", "Bold and focused on people", "Enthusiastic and persuasive", "Loves ideas and company", "Can skip the details"),
                t("S", "S · Steadiness", "Steady and focused on people", "Patient, loyal and calm", "A good listener", "Can avoid change or conflict"),
                t("C", "C · Conscientiousness", "Steady and focused on getting it right", "Careful and accurate", "Likes clear standards", "Can be self-critical"),
            ),
            listOf(
                "D and I share a fast, bold pace; S and C share a steady one.",
                "I and S both lean toward people; D and C both lean toward tasks.",
                "Opposite corners (D and S, I and C) tend to find each other hardest to read.",
            ),
            "A popular workplace tool with modest research behind it. Useful for talking about style, not for judging people.",
        ),
        LensGuide(
            Lens.CONFLICT,
            "What you tend to do when you disagree with someone: whether you sort it out now or step back first, and whether you most want to be understood or to find a fix.",
            "Four common patterns",
            listOf(
                t("now-understood", "Talk it out now", "Wants to sort it now and be heard", "Raises things straight away", "Needs the other person to get it", "Can feel brushed off by a quick fix"),
                t("now-fix", "Fix it now", "Wants to sort it now with a solution", "Moves quickly to what to do", "Can skip over feelings", "Hates things hanging"),
                t("pause-understood", "Pause, then talk", "Needs space first, then to be heard", "Goes quiet to calm down", "Comes back wanting to feel understood", "Can be read as sulking"),
                t("pause-fix", "Pause, then solve", "Needs space first, then a plan", "Thinks it through alone", "Comes back with a solution", "Can seem detached"),
            ),
            listOf(
                "Clashes often come from timing: one person needs to talk now, the other needs a break first. Agreeing on a time to come back helps.",
                "Wanting to be understood and wanting a fix are both fair. Saying which you need avoids talking past each other.",
                "Your pattern can be different with a partner, family or at work.",
            ),
            "Based on well-studied ideas about conflict and stepping away to calm down (taking a break of 20 minutes or more).",
        ),
        LensGuide(
            Lens.LOVE,
            "Five common ways people show and feel care. Most people value all five; one or two usually mean the most. How you like to receive care is often different from how you give it.",
            "The five languages",
            listOf(
                t("time", "Time together", "Feels cared for by full attention", "Values doing things together", "Hurt by distraction or cancelled plans"),
                t("words", "Kind words", "Feels cared for by what's said", "Values praise, thanks and encouragement", "Hurt by harsh words"),
                t("acts", "Help and small acts", "Feels cared for by help", "Values someone easing their load", "Hurt by broken promises to help"),
                t("touch", "Touch", "Feels cared for by closeness", "Values hugs, holding hands, sitting close", "Hurt by coldness"),
                t("gifts", "Little gifts", "Feels cared for by thoughtfulness", "Values a small thing that shows you remembered", "Hurt by forgotten occasions"),
            ),
            listOf(
                "If you give care in one way and the other person wants another, both can feel unappreciated even though both are trying.",
                "Asking someone which one lands for them works better than guessing.",
            ),
            "A popular idea rather than a research finding. Studies suggest people value all five, but it's a helpful way to talk about care.",
        ),
        LensGuide(
            Lens.FEELINGS,
            "Two common ways of handling feelings: whether they show or stay inside, and whether you can step back and see a hard moment another way.",
            "The ends of each scale",
            listOf(
                t("feel.express:left", "Hold it in", "Keeps feelings private", "Looks calm on the outside", "Can feel it more inside later", group = "Showing feelings"),
                t("feel.express:right", "Let it show", "Feelings show on the face and in words", "Others know where they stand", "Can be swept along in the moment", group = "Showing feelings"),
                t("feel.reappraise:left", "Stuck on it", "Goes over a hard moment again and again", "Finds it hard to let go", group = "Seeing it another way"),
                t("feel.reappraise:right", "Rethink it", "Looks for another way to see it", "Can calm down by reframing", group = "Seeing it another way"),
            ),
            listOf(
                "Holding feelings in often keeps the peace short-term but can leave you more stressed later.",
                "Rethinking a moment is a skill, and it grows with practice, for example with the fairer-thought tool.",
            ),
            "Based on well-researched work on emotion regulation.",
        ),
        LensGuide(
            Lens.SELF_KINDNESS,
            "How you treat yourself when things go wrong, in three parts: kindness or harshness, feeling part of being human or alone in it, and noticing the feeling without being swept up.",
            "The three parts",
            listOf(
                t("kind.kind:left", "Harsh with yourself", "A strong inner critic", "Holds high standards", "Hard to let mistakes go", group = "Kindness"),
                t("kind.kind:right", "Kind to yourself", "Talks to yourself like a friend", "Allows mistakes", group = "Kindness"),
                t("kind.common:left", "\"It's just me\"", "Feels alone with struggles", "Assumes others cope better", group = "Shared humanity"),
                t("kind.common:right", "\"Everyone goes through this\"", "Sees struggle as part of being human", "Feels less alone", group = "Shared humanity"),
                t("kind.mindful:left", "Swept up in it", "Feelings take over", "Hard to see the bigger picture", group = "Noticing"),
                t("kind.mindful:right", "Notice it", "Names the feeling", "Gives it room without being ruled by it", group = "Noticing"),
            ),
            listOf(
                "Self-compassion isn't letting yourself off the hook. Research finds it helps people keep trying after a setback.",
                "The three parts often move together, but you can be strong in one and weaker in another.",
            ),
            "Well researched, and it can be learned.",
        ),
        LensGuide(
            Lens.VALUES,
            "Ten broad values found in many cultures. Everyone holds all of them; what differs is which matter most, and some pull against each other.",
            "The ten values",
            listOf(
                t("val.care", "Caring for close ones", "Looking after the people near you", "Loyal and helpful", "Puts loved ones first"),
                t("val.independence", "Independence", "Making your own choices", "Thinking for yourself", "Dislikes being told what to do"),
                t("val.fairness", "Fairness for all", "Justice and care for everyone", "Respects difference", "Cares about the wider world"),
                t("val.learning", "Learning new things", "Curiosity and growth", "Seeks new experiences"),
                t("val.security", "Safety and stability", "A safe, steady life", "Values order and health"),
                t("val.fitting", "Fitting in", "Getting on and not upsetting others", "Polite and considerate"),
                t("val.tradition", "Tradition", "Respect for customs and roots", "Values faith or heritage"),
                t("val.achievement", "Achievement", "Doing well and being capable", "Ambitious"),
                t("val.enjoyment", "Enjoyment", "Pleasure and fun", "Enjoys life's good things"),
                t("val.status", "Status and control", "Influence and standing", "Likes being in charge of resources"),
            ),
            listOf(
                "Values next to each other tend to go together: caring and fairness, or achievement and status.",
                "Opposite values pull apart: independence and learning against tradition and fitting in; enjoyment and achievement against caring for others.",
                "Tension between your values often shows up as feeling torn.",
            ),
            "Based on a well-researched model of ten basic human values.",
        ),
        StrengthsFinder.guide(),
        Hogan.guide(Hogan.Inventory.HPI),
        Hogan.guide(Hogan.Inventory.HDS),
        Hogan.guide(Hogan.Inventory.MVPI),
        LensGuide(
            Lens.SENSORY,
            "How much noise, crowds, light and busy days take out of you. It's one scale from barely noticing to feeling it strongly.",
            "The two ends",
            listOf(
                t("low", "Barely notice", "Takes busy places in stride", "Rarely overwhelmed by noise or crowds", "May miss subtle changes"),
                t("high", "Feel it strongly", "Notices small details and changes", "Tired by noise, crowds or full days", "Needs quiet time to recover", "Often moved deeply by music, art or nature"),
            ),
            listOf(
                "Feeling it strongly isn't weakness: the same sensitivity often comes with noticing what others miss.",
                "High sensitivity usually means planning recovery time after busy days helps a lot.",
            ),
            "Research on sensory processing sensitivity suggests roughly a fifth to a third of people sit at the high end.",
        ),
        LensGuide(
            Lens.COMMUNICATION,
            "Everyday habits in how you talk: how plainly you say things, how much detail you like, how you think things through, and how you like to support people. They often shift with who you're talking to.",
            "The ends of each scale",
            Lenses.dimsOf(Lens.COMMUNICATION).filter { it.base == null }.flatMap { d -> commEnds(d) },
            listOf(
                "Many misunderstandings come from two people at opposite ends of the same scale, such as a hinter and someone who needs it spelled out.",
                "Listen-and-comfort and help-fix-it is a common mismatch: ask which the other person wants right now.",
            ),
            "Habits rather than a type. Based on everyday research on communication styles.",
        ),
        LensGuide(
            Lens.LEARNING,
            "How you like to take new things in. These are preferences, not rules.",
            "The ends of each scale",
            Lenses.dimsOf(Lens.LEARNING).flatMap { d -> learnEnds(d) },
            listOf(
                "Most people learn best by mixing ways, whatever their favourite.",
                "Knowing your preference helps you choose how to start, not what you can learn.",
            ),
            "Research finds people don't learn better when taught in their favourite style, so use this to know yourself rather than as a rule.",
        ),
    ).associateBy { it.lens!! } }

    private val commLines = mapOf(
        "comm.direct" to (listOf("Softens hard news", "Uses hints and gentle wording") to listOf("Says what they mean", "Clear, even when it's hard")),
        "comm.detail" to (listOf("Wants the headline", "Gets to the point") to listOf("Wants the full picture", "Enjoys the background")),
        "comm.reading" to (listOf("Picks up on hints", "Reads tone and context") to listOf("Prefers things said directly", "Can miss hints")),
        "comm.think" to (listOf("Works it out inside first", "Speaks when ready") to listOf("Works it out by talking", "Ideas form while speaking")),
        "comm.listen" to (listOf("Offers comfort first", "Lets the person feel heard") to listOf("Offers solutions", "Shows care by helping")),
        "comm.channel" to (listOf("Prefers writing", "Likes time to reply") to listOf("Prefers talking live", "Likes tone and voice")),
    )

    private fun commEnds(d: Dim): List<TypeInfo> {
        val (l, r) = commLines[d.id] ?: (emptyList<String>() to emptyList())
        val group = "${d.left} or ${Wording.midSentence(d.right)}"
        return listOf(
            TypeInfo("${d.id}:left", d.left, l.firstOrNull() ?: d.left, l.drop(1), group),
            TypeInfo("${d.id}:right", d.right, r.firstOrNull() ?: d.right, r.drop(1), group),
        )
    }

    private val learnLines = mapOf(
        "learn.doing" to (listOf("Reads or watches first", "Likes to understand before trying") to listOf("Jumps in and tries", "Learns from doing")),
        "learn.input" to (listOf("Likes words", "Reads or listens") to listOf("Likes pictures", "Diagrams and maps help")),
        "learn.structure" to (listOf("Step by step", "Builds up from the basics") to listOf("Big picture first", "Needs to see where it's going")),
        "learn.social" to (listOf("Learns alone", "Likes their own pace") to listOf("Learns with others", "Talks it through")),
        "learn.mistakes" to (listOf("Practises in private", "Likes to get it right first") to listOf("Fine to get it wrong", "Learns from mistakes out loud")),
    )

    private fun learnEnds(d: Dim): List<TypeInfo> {
        val (l, r) = learnLines[d.id] ?: (emptyList<String>() to emptyList())
        val group = "${d.left} or ${Wording.midSentence(d.right)}"
        return listOf(
            TypeInfo("${d.id}:left", d.left, l.firstOrNull() ?: d.left, l.drop(1), group),
            TypeInfo("${d.id}:right", d.right, r.firstOrNull() ?: d.right, r.drop(1), group),
        )
    }
}
