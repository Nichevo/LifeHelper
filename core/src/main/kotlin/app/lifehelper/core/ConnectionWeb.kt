package app.lifehelper.core

/**
 * The connection web: you in the middle, the people in your life, the topics that come up,
 * and what helps. Edges carry a tone (warm, tense or mixed) and a count, so the web shows
 * where things feel good and where there is room to grow. Computed fresh from saved data.
 */
object ConnectionWeb {
    enum class Kind { ME, PERSON, TOPIC, HELPER, NEED }

    data class Node(val id: String, val label: String, val kind: Kind, val weight: Int)

    data class Edge(val from: String, val to: String, val tone: Tone?, val count: Int)

    /** A tense or mixed link with something concrete to try. */
    data class Growth(val text: String, val practiceId: String?, val edgeFrom: String, val edgeTo: String)

    data class Web(val nodes: List<Node>, val edges: List<Edge>, val growth: List<Growth>) {
        fun node(id: String) = nodes.firstOrNull { it.id == id }
        fun edgesOf(id: String) = edges.filter { it.from == id || it.to == id }
    }

    const val ME = "me"
    private const val WINDOW_DAYS = 60
    private const val MAX_TOPICS = 6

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

    private fun personKey(e: Entry): Pair<String, String>? = when {
        e.personName != null -> "person:${e.personName.lowercase()}" to e.personName
        e.personRole != null && e.personRole != PersonRole.SELF -> "role:${e.personRole.name.lowercase()}" to roleLabel(e.personRole)
        else -> null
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
        state.profile.people.forEach { p ->
            val id = "person:${p.name.lowercase()}"
            nodes[id] = Node(id, p.name, Kind.PERSON, 0)
        }

        val topicCounts = recent.flatMap { e -> (e.tags?.themes ?: library[e.promptId]?.themes ?: emptyList()).distinct() }
            .groupingBy { it }.eachCount()
        val topics = topicCounts.entries.sortedByDescending { it.value }.take(MAX_TOPICS).map { it.key }.toSet()
        topics.forEach { t -> nodes["topic:$t"] = Node("topic:$t", Tagger.themeLabels[t] ?: t, Kind.TOPIC, topicCounts.getValue(t)) }

        recent.forEach { e ->
            val tone = e.tags?.tone ?: Tagger.toneOf(e.tags?.emotions ?: emptyList(), e)
            val who = personKey(e)
            if (who != null) {
                val (id, label) = who
                val old = nodes[id]
                nodes[id] = Node(id, old?.label ?: label, Kind.PERSON, (old?.weight ?: 0) + 1)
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

        // Confirmed recharge and care answers are needs that sit next to me.
        state.profile.facts.filter {
            it.status == FactStatus.CONFIRMED && it.value != null &&
                (it.area == ProfileArea.RECHARGE || it.area == ProfileArea.CARE)
        }.take(4).forEach { f ->
            val id = "need:${f.value!!.lowercase()}"
            nodes[id] = Node(id, f.value, Kind.NEED, 1)
            link(ME, id, Tone.WARM)
        }

        val edges = edgeTones.map { (k, tones) -> Edge(k.first, k.second, toneOf(tones.filterNotNull()), tones.size) }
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
                Growth("$where $word (${e.count} times).", practice, e.from, e.to)
            }
    }
}
