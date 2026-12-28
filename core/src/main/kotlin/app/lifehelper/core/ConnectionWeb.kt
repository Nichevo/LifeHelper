package app.lifehelper.core

import kotlin.math.abs

/**
 * The connection web: you in the middle, the people in your life, the topics that come up,
 * and what helps. It is built from [signals]: written answers, feeling check-ins, quick questions
 * and the worry map. Edges carry a tone (warm, tense or mixed), a count and whether they have
 * changed lately, and [Web.headline] says in words what stands out this month.
 * Computed fresh from saved data.
 */
object ConnectionWeb {
    enum class Kind { ME, PERSON, TOPIC, HELPER, NEED }

    /**
     * [group] is the person's category (Partner, Family, Work, Friends or their own).
     * [quiet] means there were moments with them before, but none this month.
     */
    data class Node(
        val id: String, val label: String, val kind: Kind, val weight: Int, val group: String? = null, val manual: Boolean = false,
        val change: Change? = null, val quiet: Boolean = false,
    )

    /** How the last month compares with the two before it. */
    enum class Change(val label: String) { WARMER("warmer"), TENSER("tenser") }

    /** [edited] means the person set the tone themselves. [count] is how many moments are behind it; 0 for one that only has quick questions. */
    data class Edge(
        val from: String, val to: String, val tone: Tone?, val count: Int, val edited: Boolean = false,
        val change: Change? = null, val quiet: Boolean = false,
    )

    /** A tense or mixed link with something concrete to try. */
    data class Growth(val text: String, val practiceId: String?, val edgeFrom: String, val edgeTo: String)

    /** [headline] is what stands out this month; [basis] is what it was built from. */
    data class Web(val nodes: List<Node>, val edges: List<Edge>, val growth: List<Growth>, val headline: String = "", val basis: String = "") {
        fun node(id: String) = nodes.firstOrNull { it.id == id }
        fun edgesOf(id: String) = edges.filter { it.from == id || it.to == id }

        /** People by category, in a stable order. */
        fun groups(): Map<String, List<Node>> =
            nodes.filter { it.kind == Kind.PERSON }.groupBy { it.group ?: "Other" }

        /** Only me, one group's people, and what links to them. */
        fun onlyGroup(group: String): Web {
            val people = nodes.filter { it.kind == Kind.PERSON && it.group == group }.map { it.id }.toSet()
            val keep = edges.filter { it.from in people || it.to in people }
            val ids = keep.flatMap { listOf(it.from, it.to) }.toSet() + people + ME
            return copy(nodes = nodes.filter { it.id in ids }, edges = keep, growth = growth.filter { it.edgeFrom in people })
        }
    }

    fun personId(name: String) = "person:${name.lowercase()}"

    const val ME = "me"
    private const val WINDOW_DAYS = 60
    private const val MAX_TOPICS = 6

    /** Links fade for this long after their last moment, then go. */
    private const val FADE_DAYS = 180
    private const val MONTH = 30

    /**
     * Questions whose answer names something you need, the most direct first. Others in the same
     * areas are about amounts ("a few hours") or how you show care, so they stay off the web.
     */
    val needQuestions = listOf(
        "qq-recharge-1", "qq-care-1", "qq-spec-recharge-recharging", "qq-care-4",
        "qq-spec-recharge-after-a-hard-day", "qq-spec-care-when-i-m-low",
        "qq-lens-love-hug-note", "qq-lens-love-time-help", "qq-lens-love-gift-words",
        "qq-lens-love-help-touch", "qq-lens-love-time-treat",
    )

    /** What to call a need: the answer, or the person's own words if they rewrote it. */
    private fun needLabel(f: ProfileFact): String {
        val value = f.value!!
        if (f.source != FactSource.YOU || f.text.contains(value, ignoreCase = true)) return value
        return f.text.substringAfter(": ").trim().ifEmpty { value }.replaceFirstChar { it.uppercase() }
    }

    /** The skill that most often helps with each theme. */
    internal val growthPractice = mapOf(
        "conflict" to "soft-startup",
        "feeling-unheard" to "clear-meaning",
        "communication" to "clear-meaning",
        "needs" to "dear-man",
        "work-stress" to "control-circle",
        "after-work" to "arrival-pause",
        "connection" to "arrival-pause",
        "sensory" to "sensory-break",
        "energy" to "sensory-break",
        "body" to "slow-breathing",
        "self-criticism" to "self-compassion-break",
        "values" to "values-action",
    )

    private fun roleLabel(role: PersonRole): String = when (role) {
        PersonRole.PARTNER -> "Partner"
        PersonRole.FAMILY -> "Family"
        PersonRole.FRIEND -> "Friend"
        PersonRole.WORK -> "Work"
        PersonRole.SELF -> "Me"
        else -> role.name.lowercase().replaceFirstChar { it.uppercase() }
    }

    /** Someone a signal is about: a saved person, or a role such as "Family" when no one in particular was named. */
    data class Who(val id: String, val label: String, val role: PersonRole?)

    /**
     * Whoever a role stands for. "Partner" means the saved person with that role when there is
     * exactly one, so it doesn't make a second bubble.
     */
    private fun whoFor(role: PersonRole, people: List<Person>): Who {
        val only = people.filter { it.role == role }.singleOrNull()
        return if (only != null) Who(personId(only.name), only.name, role) else Who("role:${role.name.lowercase()}", roleLabel(role), role)
    }

    private fun whoFor(name: String?, role: PersonRole?, people: List<Person>): Who? = when {
        name != null -> Who(personId(name), name, people.firstOrNull { it.name.equals(name, ignoreCase = true) }?.role ?: role)
        role != null && role != PersonRole.SELF -> whoFor(role, people)
        else -> null
    }

    // ---- What the web is built from -------------------------------------------------------

    /** Where a signal came from, with its name for one and for several. [moment] is false for answers about someone in general. */
    enum class Source(val one: String, val many: String, val moment: Boolean = true) {
        JOURNAL("journal answer", "journal answers"),
        CHECK_IN("check-in", "check-ins"),
        QUESTION("quick question", "quick questions", moment = false),
        WORRY("worry rating", "worry ratings", moment = false),
        NOTE("Obsidian note", "Obsidian notes"),
    }

    /** One thing that says something about a person or a topic. [id] is shared when one check-in is about several people. */
    data class Signal(val id: String, val day: Long, val source: Source, val who: Who?, val themes: List<String>, val tone: Tone?)

    /** Role tags offered on a check-in, next to people's names. */
    private val roleTags = mapOf(
        "partner" to PersonRole.PARTNER, "family" to PersonRole.FAMILY, "friend" to PersonRole.FRIEND, "work" to PersonRole.WORK,
        "work stress" to PersonRole.WORK,
    )

    /** How a check-in felt. Close to neutral has no tone. */
    private fun toneOf(c: FeelingCheck): Tone? = when {
        c.pleasant >= 20 -> Tone.WARM
        c.pleasant <= -20 -> Tone.TENSE
        else -> null
    }

    /** Which people a built-in worry is about. Ones about anyone at all have none. */
    fun roleOf(risk: Risk): PersonRole? = when (risk.id) {
        "rel-distant" -> PersonRole.PARTNER
        "rel-friends" -> PersonRole.FRIEND
        else -> when (risk.area) {
            RiskArea.WORK -> PersonRole.WORK
            RiskArea.FAMILY -> PersonRole.FAMILY
            else -> null
        }
    }

    /** The group of people a quick question asks about, if it asks about one. */
    fun roleOf(item: LibraryItem): PersonRole? = item.lenses.firstNotNullOfOrNull { Lenses.byId[it.dim]?.role }

    /** Everything that feeds the web. A new source only needs adding here. */
    fun signals(state: JournalState, library: Map<String, LibraryItem>): List<Signal> {
        val people = state.profile.people
        val byName = people.associateBy { it.name.lowercase() }
        val journal = state.entries.map { e ->
            Signal(
                "e:${e.id}", e.day, Source.JOURNAL, whoFor(e.personName, e.personRole, people),
                (e.tags?.themes ?: library[e.promptId]?.themes ?: emptyList()).distinct(),
                e.tags?.tone ?: Tagger.toneOf(e.tags?.emotions ?: emptyList(), e),
            )
        }
        val checks = state.feelings.flatMap { c ->
            val who = c.tags.mapNotNull { t ->
                byName[t.lowercase()]?.let { whoFor(it.name, it.role, people) } ?: roleTags[t.lowercase()]?.let { whoFor(it, people) }
            }.distinctBy { it.id }
            val id = "c:${c.id}"
            if (who.isEmpty()) {
                listOf(Signal(id, c.day, Source.CHECK_IN, null, Journal.checkThemes(c).distinct(), toneOf(c)))
            } else {
                // Sleep, noise and body tags are about you, not the person you were with.
                val shared = Journal.checkThemes(c.copy(tags = c.tags.filter { it == "Work stress" }, body = emptyList())).distinct()
                who.map { w -> Signal(id, c.day, Source.CHECK_IN, w, shared.filter { it != "work-stress" || w.role == PersonRole.WORK }, toneOf(c)) }
            }
        }
        val questions = (state.profile.answerHistory + state.profile.answers).mapNotNull { a ->
            val role = library[a.questionId]?.let { roleOf(it) } ?: return@mapNotNull null
            Signal("q:${a.questionId}:${a.day}", a.day, Source.QUESTION, whoFor(role, people), emptyList(), null)
        }
        val worries = state.worry.ratings.mapNotNull { w ->
            val role = WorryMap.riskById(state, w.riskId)?.let { roleOf(it) } ?: return@mapNotNull null
            Signal("w:${w.riskId}:${w.day}", w.day, Source.WORRY, whoFor(role, people), emptyList(), null)
        }
        // Links the person added from their own journal notes on the PC.
        val notes = state.journalLinks.filter { it.approved }.map { l ->
            Signal("n:${l.id}", l.day, Source.NOTE, whoFor(l.personName, l.personRole, people), l.themes.distinct(), l.tone)
        }
        return journal + checks + questions + worries + notes
    }

    /** Most common tone, or MIXED when warm and tense both show up a fair amount. */
    fun toneOf(tones: List<Tone>): Tone? {
        if (tones.isEmpty()) return null
        val w = tones.count { it == Tone.WARM }
        val t = tones.count { it == Tone.TENSE }
        val m = tones.count { it == Tone.MIXED }
        return when {
            m >= w && m >= t -> Tone.MIXED
            w > 0 && t > 0 && minOf(w, t) * 3 >= maxOf(w, t) -> Tone.MIXED
            w >= t -> Tone.WARM
            else -> Tone.TENSE
        }
    }

    /** Warmer or tenser when the last month's tone differs clearly from the two months before it. */
    fun changeOf(moments: List<Signal>, today: Long): Change? {
        fun score(list: List<Signal>) = list.mapNotNull { it.tone }.takeIf { it.size >= 2 }
            ?.map { if (it == Tone.WARM) 1.0 else if (it == Tone.TENSE) -1.0 else 0.0 }?.average()
        val now = score(moments.filter { it.day > today - MONTH }) ?: return null
        val before = score(moments.filter { it.day <= today - MONTH && it.day > today - 3 * MONTH }) ?: return null
        return if (abs(now - before) < 0.5) null else if (now > before) Change.WARMER else Change.TENSER
    }

    fun build(state: JournalState, library: Map<String, LibraryItem>, today: Long): Web {
        val all = signals(state, library).filter { it.day <= today && it.day > today - FADE_DAYS }
        val moments = all.filter { it.source.moment }
        val recent = moments.filter { it.day > today - WINDOW_DAYS }
        val nodes = linkedMapOf<String, Node>()
        val links = linkedMapOf<Pair<String, String>, MutableList<Signal>>()
        fun link(a: String, b: String, s: Signal?) { links.getOrPut(a to b) { mutableListOf() }.let { if (s != null) it += s } }

        nodes[ME] = Node(ME, "Me", Kind.ME, recent.map { it.id }.distinct().size)
        val saved = state.profile.people.associateBy { personId(it.name) }
        state.profile.people.forEach { p ->
            val id = personId(p.name)
            nodes[id] = Node(id, p.name, Kind.PERSON, 0, ProfileLogic.categoryOf(p))
        }

        val topicCounts = recent.distinctBy { it.id }.flatMap { it.themes }.groupingBy { it }.eachCount()
        val topics = topicCounts.entries.sortedByDescending { it.value }.take(MAX_TOPICS).map { it.key }.toSet()
        topics.forEach { t -> nodes["topic:$t"] = Node("topic:$t", Tagger.themeLabels[t] ?: t, Kind.TOPIC, topicCounts.getValue(t)) }

        // Everyone with a moment in the last half year, or an answer about them. A role gets no bubble
        // from answers alone when people with that role are saved: theirs already show it.
        val roles = state.profile.people.map { it.role }.toSet()
        all.filter { it.who != null && (it.source.moment || it.who.id in saved || it.who.role !in roles) }.groupBy { it.who!!.id }.forEach { (id, theirs) ->
            val who = theirs.first().who!!
            val mine = theirs.filter { it.source.moment }
            val lately = mine.filter { it.day > today - WINDOW_DAYS }
            val group = saved[id]?.let { ProfileLogic.categoryOf(it) } ?: who.role?.let { ProfileLogic.roleCategory(it) }
            nodes[id] = Node(
                id, saved[id]?.name ?: who.label, Kind.PERSON, lately.size, group,
                change = changeOf(mine, today), quiet = mine.isNotEmpty() && mine.none { it.day > today - MONTH },
            )
            link(ME, id, null)
            lately.ifEmpty { mine }.forEach { link(ME, id, it) }
        }
        recent.forEach { s ->
            s.themes.filter { it in topics }.forEach { t -> link(s.who?.id ?: ME, "topic:$t", s) }
        }

        // Things that help and things you need are always warm links to you.
        val warm = mutableListOf<Pair<String, Int>>()

        // What helps: practices rated 4+ on average, linked to me.
        state.practiceLogs.filter { it.helped != null }.groupBy { it.practiceId }
            .filter { (_, l) -> l.mapNotNull { it.helped }.average() >= 4.0 }
            .forEach { (pid, l) ->
                val title = library[pid]?.title ?: return@forEach
                nodes["helper:$pid"] = Node("helper:$pid", title, Kind.HELPER, l.size)
                warm += "helper:$pid" to l.size
            }

        // Confirmed answers about what I need sit next to me.
        state.profile.facts.filter {
            it.status == FactStatus.CONFIRMED && it.value != null && it.value != ProfileLogic.IN_BETWEEN && it.questionId in needQuestions
        }.sortedBy { needQuestions.indexOf(it.questionId) }.distinctBy { it.value!!.lowercase() }.take(4).forEach { f ->
            val id = "need:${f.value!!.lowercase()}"
            nodes[id] = Node(id, needLabel(f), Kind.NEED, 1)
            warm += id to 1
        }

        // Added by hand: needs and topics, on me or on a person.
        val peopleById = state.profile.people.associateBy { it.id }
        state.profile.webItems.forEach { item ->
            val prefix = if (item.kind == WebItemKind.NEED) "need" else "topic"
            val id = "$prefix:${item.label.lowercase()}"
            val kind = if (item.kind == WebItemKind.NEED) Kind.NEED else Kind.TOPIC
            nodes[id] = nodes[id]?.copy(manual = true) ?: Node(id, item.label, kind, 1, manual = true)
            val owner = item.personId?.let { peopleById[it] }?.let { personId(it.name) }?.takeIf { it in nodes } ?: ME
            if (owner != ME || warm.none { it.first == id }) link(owner, id, null)
        }

        val edits = state.profile.linkEdits.associateBy { it.from to it.to }
        val built = links.map { (k, ss) ->
            Edge(
                k.first, k.second, toneOf(ss.mapNotNull { it.tone }), ss.size,
                change = if (k.first == ME) nodes[k.second]?.change else changeOf(ss, today), quiet = k.first == ME && nodes[k.second]?.quiet == true,
            )
        } + warm.map { (id, n) -> Edge(ME, id, Tone.WARM, n) }
        val edges = built.mapNotNull { e ->
            val edit = edits[e.from to e.to]
            when {
                edit?.hidden == true -> null
                // Your own setting stands, so the app doesn't say it changed.
                edit?.tone != null -> e.copy(tone = edit.tone, edited = true, change = null)
                else -> e
            }
        }
        val shown = nodes.values.map { n -> if (n.change != null && edits[ME to n.id]?.let { it.hidden || it.tone != null } == true) n.copy(change = null) else n }
        return Web(shown, edges, growth(edges, nodes, state), headline(shown, moments, edits.keys, today), basis(all, today))
    }

    // ---- In words -------------------------------------------------------------------------

    /** "with Friend A", "with family", "at work". */
    fun place(node: Node): String = when (node.id) {
        "role:work" -> "at work"
        "role:partner" -> "with your partner"
        "role:family" -> "with family"
        "role:friend" -> "with friends"
        else -> "with ${node.label}"
    }

    /** One or two sentences on what stands out this month. */
    private fun headline(nodes: List<Node>, moments: List<Signal>, edited: Set<Pair<String, String>>, today: Long): String {
        val month = moments.filter { it.day > today - MONTH }
        if (month.isEmpty()) return "Nothing yet this month. Tag who you're with when you check in, and this starts to move."
        // Where you set or hid a link yourself, the app has nothing to add.
        val people = nodes.filter { it.kind == Kind.PERSON && (ME to it.id) !in edited }
        val byWho = month.filter { it.who != null }.groupBy { it.who!!.id }
        fun around(id: String): String {
            val (theme, n) = byWho[id].orEmpty().filter { it.tone == Tone.TENSE }.flatMap { it.themes }.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return ""
            return if (n < 2) "" else ", often around ${Tagger.themeLabels[theme] ?: theme}"
        }
        fun count(n: Node, tone: Tone) = byWho[n.id].orEmpty().count { it.tone == tone }

        val out = mutableListOf<String>()
        val tensest = people.filter { count(it, Tone.TENSE) >= 2 && toneOf(byWho.getValue(it.id).mapNotNull { s -> s.tone }) == Tone.TENSE }.maxByOrNull { count(it, Tone.TENSE) }
        people.filter { it.change == Change.WARMER }.maxByOrNull { count(it, Tone.WARM) }?.let { out += "Things ${place(it)} feel warmer than before." }
        val tenser = people.filter { it.change == Change.TENSER }.maxByOrNull { count(it, Tone.TENSE) }
        when {
            tenser != null -> out += "Things ${place(tenser)} feel tenser than before${around(tenser.id)}."
            tensest != null -> out += "Most tension sits ${place(tensest)}${around(tensest.id)}."
        }
        if (out.isEmpty()) {
            people.filter { count(it, Tone.WARM) >= 2 }.maxByOrNull { count(it, Tone.WARM) }?.let { out += "Most of your warm moments are ${place(it)}." }
        }
        if (out.size < 2) people.filter { it.quiet }.maxByOrNull { it.weight }?.let { out += "It's been quiet ${place(it)} lately." }
        return out.joinToString(" ").ifEmpty { "Nothing stands out yet this month." }
    }

    /** "From 9 journal answers, 14 check-ins and 6 quick questions this month." */
    private fun basis(all: List<Signal>, today: Long): String {
        val counts = all.filter { it.day > today - MONTH }.distinctBy { it.id }.groupingBy { it.source }.eachCount()
        if (counts.isEmpty()) return ""
        return "From " + Wording.join(Source.entries.mapNotNull { s -> counts[s]?.let { n -> "$n ${if (n == 1) s.one else s.many}" } }) + " in the last $MONTH days."
    }

    private fun growth(edges: List<Edge>, nodes: Map<String, Node>, state: JournalState): List<Growth> {
        val unhelpful = state.practiceLogs.groupBy { it.practiceId }
            .filter { (_, l) -> l.mapNotNull { it.helped }.let { h -> h.size >= 2 && h.average() <= 2.0 } }.keys
        return edges.filter { (it.tone == Tone.TENSE || it.tone == Tone.MIXED) && it.to.startsWith("topic:") && it.count >= 2 }
            .sortedByDescending { it.count }
            .take(3)
            .map { e ->
                val topic = e.to.removePrefix("topic:")
                val practice = growthPractice[topic]?.takeIf { it !in unhelpful }
                val who = if (e.from == ME) null else nodes[e.from]?.let { place(it) }
                val topicLabel = nodes[e.to]?.label ?: topic
                val where = if (who != null) "$topicLabel $who" else topicLabel
                val word = if (e.tone == Tone.TENSE) "often feels tense" else "is a mix of good and hard"
                Growth("$where $word (${e.count} times).".replaceFirstChar { it.uppercase() }, practice, e.from, e.to)
            }
    }
}
