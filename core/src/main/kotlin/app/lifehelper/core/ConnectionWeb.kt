package app.lifehelper.core

/**
 * The connection web: you in the middle, the people in your life, the topics that come up,
 * and what helps. Edges carry a tone (warm, tense or mixed) and a count, so the web shows
 * where things feel good and where there is room to grow. Computed fresh from saved data.
 */
object ConnectionWeb {
    enum class Kind { ME, PERSON, TOPIC, HELPER, NEED }

    /** [group] is the person's category (Partner, Family, Work, Friends or their own). */
    data class Node(val id: String, val label: String, val kind: Kind, val weight: Int, val group: String? = null, val manual: Boolean = false)

    /** [edited] means the person set the tone themselves. */
    data class Edge(val from: String, val to: String, val tone: Tone?, val count: Int, val edited: Boolean = false)

    /** A tense or mixed link with something concrete to try. */
    data class Growth(val text: String, val practiceId: String?, val edgeFrom: String, val edgeTo: String)

    data class Web(val nodes: List<Node>, val edges: List<Edge>, val growth: List<Growth>) {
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
            return Web(nodes.filter { it.id in ids }, keep, growth.filter { it.edgeFrom in people })
        }
    }

    fun personId(name: String) = "person:${name.lowercase()}"

    const val ME = "me"
    private const val WINDOW_DAYS = 60
    private const val MAX_TOPICS = 6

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

    private val growthPractice = mapOf(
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

    /**
     * Who an entry is about. An answer tagged only with a role ("Partner") belongs to the saved
     * person with that role when there is exactly one, so it doesn't make a second bubble.
     */
    private fun personKey(e: Entry, people: List<Person>): Pair<String, String>? {
        if (e.personName != null) return personId(e.personName) to e.personName
        val role = e.personRole?.takeIf { it != PersonRole.SELF } ?: return null
        val only = people.filter { it.role == role }.singleOrNull()
        return if (only != null) personId(only.name) to only.name else "role:${role.name.lowercase()}" to roleLabel(role)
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

    fun build(state: JournalState, library: Map<String, LibraryItem>, today: Long): Web {
        val recent = state.entries.filter { it.day > today - WINDOW_DAYS }
        val nodes = linkedMapOf<String, Node>()
        val edgeTones = linkedMapOf<Pair<String, String>, MutableList<Tone?>>()
        fun link(a: String, b: String, tone: Tone?) { edgeTones.getOrPut(a to b) { mutableListOf() } += tone }

        nodes[ME] = Node(ME, "Me", Kind.ME, recent.size)
        val saved = state.profile.people.associateBy { it.name.lowercase() }
        state.profile.people.forEach { p ->
            val id = personId(p.name)
            nodes[id] = Node(id, p.name, Kind.PERSON, 0, ProfileLogic.categoryOf(p))
        }

        val topicCounts = recent.flatMap { e -> (e.tags?.themes ?: library[e.promptId]?.themes ?: emptyList()).distinct() }
            .groupingBy { it }.eachCount()
        val topics = topicCounts.entries.sortedByDescending { it.value }.take(MAX_TOPICS).map { it.key }.toSet()
        topics.forEach { t -> nodes["topic:$t"] = Node("topic:$t", Tagger.themeLabels[t] ?: t, Kind.TOPIC, topicCounts.getValue(t)) }

        recent.forEach { e ->
            val tone = e.tags?.tone ?: Tagger.toneOf(e.tags?.emotions ?: emptyList(), e)
            val who = personKey(e, state.profile.people)
            if (who != null) {
                val (id, label) = who
                val old = nodes[id]
                val group = e.personName?.let { saved[it.lowercase()] }?.let { ProfileLogic.categoryOf(it) }
                    ?: old?.group ?: e.personRole?.let { ProfileLogic.roleCategory(it) }
                nodes[id] = Node(id, old?.label ?: label, Kind.PERSON, (old?.weight ?: 0) + 1, group)
                link(ME, id, tone)
            }
            val themes = (e.tags?.themes ?: library[e.promptId]?.themes ?: emptyList()).filter { it in topics }.distinct()
            themes.forEach { t -> if (who != null) link(who.first, "topic:$t", tone) else link(ME, "topic:$t", tone) }
        }

        // What helps: practices rated 4+ on average, linked to me.
        state.practiceLogs.filter { it.helped != null }.groupBy { it.practiceId }
            .filter { (_, l) -> l.mapNotNull { it.helped }.average() >= 4.0 }
            .forEach { (pid, l) ->
                val title = library[pid]?.title ?: return@forEach
                nodes["helper:$pid"] = Node("helper:$pid", title, Kind.HELPER, l.size)
                link(ME, "helper:$pid", Tone.WARM)
            }

        // Confirmed answers about what I need sit next to me.
        state.profile.facts.filter {
            it.status == FactStatus.CONFIRMED && it.value != null && it.value != ProfileLogic.IN_BETWEEN && it.questionId in needQuestions
        }.sortedBy { needQuestions.indexOf(it.questionId) }.distinctBy { it.value!!.lowercase() }.take(4).forEach { f ->
            val id = "need:${f.value!!.lowercase()}"
            nodes[id] = Node(id, needLabel(f), Kind.NEED, 1)
            link(ME, id, Tone.WARM)
        }

        // Added by hand: needs and topics, on me or on a person.
        val peopleById = state.profile.people.associateBy { it.id }
        state.profile.webItems.forEach { item ->
            val prefix = if (item.kind == WebItemKind.NEED) "need" else "topic"
            val id = "$prefix:${item.label.lowercase()}"
            val kind = if (item.kind == WebItemKind.NEED) Kind.NEED else Kind.TOPIC
            nodes[id] = nodes[id]?.copy(manual = true) ?: Node(id, item.label, kind, 1, manual = true)
            val owner = item.personId?.let { peopleById[it] }?.let { personId(it.name) }?.takeIf { it in nodes } ?: ME
            if (edgeTones[owner to id] == null) edgeTones[owner to id] = mutableListOf()
        }

        val edits = state.profile.linkEdits.associateBy { it.from to it.to }
        val edges = edgeTones.mapNotNull { (k, tones) ->
            val edit = edits[k]
            when {
                edit?.hidden == true -> null
                edit?.tone != null -> Edge(k.first, k.second, edit.tone, tones.size.coerceAtLeast(1), edited = true)
                else -> Edge(k.first, k.second, toneOf(tones.filterNotNull()), tones.size.coerceAtLeast(1))
            }
        }
        return Web(nodes.values.toList(), edges, growth(edges, nodes, state))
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
                val who = if (e.from == ME) null else nodes[e.from]?.label
                val topicLabel = nodes[e.to]?.label ?: topic
                val where = if (who != null) "$topicLabel with $who" else topicLabel
                val word = if (e.tone == Tone.TENSE) "often feels tense" else "is a mix of good and hard"
                Growth("$where $word (${e.count} times).".replaceFirstChar { it.uppercase() }, practice, e.from, e.to)
            }
    }
}
