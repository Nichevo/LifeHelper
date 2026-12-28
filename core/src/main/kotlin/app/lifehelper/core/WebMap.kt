package app.lifehelper.core

import app.lifehelper.core.ConnectionWeb.Kind
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The connection web as the PC's Map draws it: a bubble for each person, topic, need and helper,
 * placed so nothing overlaps, how the web looked in earlier weeks, and what to say about whichever
 * bubble is picked. Built on [ConnectionWeb] with rules only.
 */
object WebMap {
    // ---- Then and now ----

    /** The web as it was at the end of [day]. */
    data class Frame(val day: Long, val web: ConnectionWeb.Web)

    /** How many weeks back the slider goes, at most. */
    const val WEEKS_BACK = 12

    /** Everything saved up to the end of [day]. */
    fun asOf(state: JournalState, day: Long): JournalState = state.copy(
        entries = state.entries.filter { it.day <= day },
        feelings = state.feelings.filter { it.day <= day },
        practiceLogs = state.practiceLogs.filter { it.day <= day },
        journalLinks = state.journalLinks.filter { it.day <= day },
    )

    /** A frame a week, oldest first, ending with today. One frame until there are two weeks to look back on. */
    fun history(state: JournalState, library: Map<String, LibraryItem>, today: Long): List<Frame> {
        val first = ConnectionWeb.signals(state, library).filter { it.source.moment && it.day <= today }.minOfOrNull { it.day } ?: today
        val weeks = ((today - first) / 7).toInt().coerceIn(0, WEEKS_BACK).let { if (it < 2) 0 else it }
        return (weeks downTo 0).map { back ->
            val day = today - 7L * back
            Frame(day, ConnectionWeb.build(if (back == 0) state else asOf(state, day), library, day))
        }
    }

    // ---- Where the bubbles go ----

    /** The middle of a bubble and its radius. */
    data class Spot(val x: Float, val y: Float, val r: Float)

    /** Where everything goes. [spots] have room for each bubble at its biggest; [radius] is its size in one frame. */
    class Places(val spots: Map<String, Spot>, private val most: Int, private val shrink: Float) {
        fun radius(node: ConnectionWeb.Node): Float = WebMap.radius(node, most) * shrink
    }

    /** Room between bubbles, for the lines to show. */
    private const val GAP = 26f
    private const val EDGE = 10f
    private const val STEPS = 300
    private const val TRIES = 16

    /**
     * A radius for a bubble: bigger the more it comes up next to [most], and never too small for
     * the longest word in its label.
     */
    fun radius(node: ConnectionWeb.Node, most: Int): Float {
        val share = sqrt(node.weight.toFloat() / most.coerceAtLeast(1)).coerceIn(0f, 1f)
        val base = when (node.kind) {
            Kind.ME -> return 60f
            Kind.PERSON -> 34f + 26f * share
            Kind.TOPIC -> 32f + 14f * share
            Kind.HELPER, Kind.NEED -> 34f
        }
        val word = node.label.split(' ').maxOf { it.length }.coerceAtMost(14)
        return max(base, max(word * 3.8f + 9f, sqrt(node.label.length.coerceAtMost(30).toFloat()) * 9f))
    }

    private class Body(val id: String, var x: Float, var y: Float, val r: Float, val fixed: Boolean)

    /**
     * Places every bubble in [frames] once, in a space [width] by [height], so sliding back in time
     * doesn't move them. A few starting points are tried and the tidiest is kept, always the same
     * one for the same web.
     */
    fun place(frames: List<ConnectionWeb.Web>, width: Float, height: Float): Places {
        val nodes = frames.reversed().flatMap { it.nodes }.groupBy { it.id }.map { (_, same) -> same.maxBy { it.weight } }
        val edges = frames.flatMap { it.edges }.map { it.from to it.to }.distinct()
        if (nodes.isEmpty()) return Places(emptyMap(), 1, 1f)
        val most = nodes.filter { it.kind != Kind.ME }.maxOfOrNull { it.weight } ?: 1
        val full = nodes.associate { it.id to radius(it, most) }
        // A web with a lot in it gets smaller bubbles, so there's still room for the lines.
        val area = full.values.sumOf { (PI * (it + GAP / 2) * (it + GAP / 2)) }.toFloat()
        val shrink = min(1f, sqrt(0.42f * width * height / area))
        val sizes = full.mapValues { it.value * shrink }
        val tidiest = (0 until TRIES).map { turn -> settle(start(nodes, edges, sizes, width, height, turn), edges, shrink, width, height) }.minBy { it.second }.first
        return Places(tidiest.associate { it.id to Spot(it.x, it.y, it.r) }, most, shrink)
    }

    /** Lets the bubbles push and pull each other into place. Returns them with how untidy it came out. */
    private fun settle(bodies: List<Body>, edges: List<Pair<String, String>>, shrink: Float, width: Float, height: Float): Pair<List<Body>, Float> {
        val byId = bodies.associateBy { it.id }
        val links = edges.mapNotNull { (a, b) -> byId[a]?.let { x -> byId[b]?.let { y -> x to y } } }
        // Longer lines where there's room for them.
        val reach = (0.3f * sqrt(width * height / bodies.size)).coerceIn(40f, 130f)
        repeat(STEPS) { step ->
            val calm = 1f - 0.85f * step / STEPS
            links.forEach { (a, b) ->
                val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                pull(a, b, (d - (a.r + b.r + reach)) / d * 0.03f * calm)
            }
            for (i in bodies.indices) for (j in i + 1 until bodies.size) {
                val a = bodies[i]
                val b = bodies[j]
                val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                val apart = a.r + b.r + GAP * shrink
                // Everything leans away from everything else, and nothing may touch.
                pull(a, b, -min(1.1f * reach * reach / (d * d), 12f) / d * calm)
                if (d < apart) pull(a, b, (d - apart) / d * 0.5f)
            }
            // A line shouldn't run behind a bubble it has nothing to do with.
            if (step > STEPS / 3) links.forEach { (a, b) -> bodies.forEach { c -> if (c !== a && c !== b && !c.fixed) clear(a, b, c) } }
            bodies.forEach { keepIn(it, width, height) }
        }
        spread(bodies, width, height)
        repeat(40) {
            for (i in bodies.indices) for (j in i + 1 until bodies.size) {
                val a = bodies[i]
                val b = bodies[j]
                val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                val apart = a.r + b.r + 8f
                if (d < apart) pull(a, b, (d - apart) / d * 0.6f)
            }
            bodies.forEach { keepIn(it, width, height) }
        }
        return bodies to untidiness(bodies, links, width, height)
    }

    /** Lines behind bubbles count most, then lines that cross, then leaning to one side of the window. */
    private fun untidiness(bodies: List<Body>, links: List<Pair<Body, Body>>, w: Float, h: Float): Float {
        var behind = 0
        links.forEach { (a, b) -> bodies.forEach { c -> if (c !== a && c !== b && (offLine(a.x, a.y, b.x, b.y, c.x, c.y)?.first ?: Float.MAX_VALUE) < c.r + 3f) behind++ } }
        var crossed = 0
        for (i in links.indices) for (j in i + 1 until links.size) {
            val (a, b) = links[i]
            val (c, d) = links[j]
            if (a !== c && a !== d && b !== c && b !== d && side(a, b, c) != side(a, b, d) && side(c, d, a) != side(c, d, b)) crossed++
        }
        val lean = hypot(bodies.map { it.x }.average().toFloat() / w - 0.5f, bodies.map { it.y }.average().toFloat() / h - 0.5f)
        return behind * 3f + crossed + lean * 8f
    }

    /** Which side of the line from [a] to [b] a bubble's middle is on. */
    private fun side(a: Body, b: Body, c: Body): Boolean = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x) > 0

    /** You in the middle, people around you by group, and everything else out past whoever it goes with. */
    private fun start(nodes: List<ConnectionWeb.Node>, edges: List<Pair<String, String>>, r: Map<String, Float>, w: Float, h: Float, turn: Int): List<Body> {
        val people = nodes.filter { it.kind == Kind.PERSON }.sortedWith(compareBy({ it.group ?: "~" }, { it.id }))
        val angle = people.mapIndexed { i, n -> n.id to -PI / 2.6 + 2 * PI * (i + turn / TRIES.toDouble()) / people.size }.toMap()
        val others = nodes.filter { it.kind != Kind.PERSON && it.kind != Kind.ME }.sortedBy { it.id }
        fun body(n: ConnectionWeb.Node, a: Double, far: Double) =
            Body(n.id, (w / 2 + w / 2 * far * cos(a)).toFloat(), (h / 2 + h / 2 * far * sin(a)).toFloat(), r.getValue(n.id), fixed = false)
        return nodes.filter { it.kind == Kind.ME }.map { Body(it.id, w / 2, h / 2, r.getValue(it.id), fixed = true) } +
            people.map { body(it, angle.getValue(it.id), 0.5) } +
            others.mapIndexed { i, n ->
                val near = edges.filter { it.second == n.id }.mapNotNull { angle[it.first] }.firstOrNull()
                // Two things tied to one person start a little apart.
                body(n, near?.plus(0.35 * (i % 3 - 1)) ?: (PI / 7 + 2 * PI * ((i * (1 + turn % 3)) % others.size + turn / TRIES.toDouble()) / others.size), 0.85)
            }
    }

    /** Moves two bubbles towards each other by this share of the way between them, or apart when it's negative. */
    private fun pull(a: Body, b: Body, share: Float) {
        val dx = (b.x - a.x) * share
        val dy = (b.y - a.y) * share
        if (!a.fixed) { a.x += dx; a.y += dy }
        if (!b.fixed) { b.x -= dx; b.y -= dy }
    }

    private fun clear(a: Body, b: Body, c: Body) {
        val (off, dx, dy) = offLine(a.x, a.y, b.x, b.y, c.x, c.y) ?: return
        val short = c.r + 12f - off
        if (short <= 0) return
        c.x += dx * short * 0.25f
        c.y += dy * short * 0.25f
    }

    /** How far a point is from a line between two others and which way that is, or null when it's past either end. */
    private fun offLine(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Triple<Float, Float, Float>? {
        val lx = bx - ax
        val ly = by - ay
        val len = (lx * lx + ly * ly).coerceAtLeast(1f)
        val t = ((px - ax) * lx + (py - ay) * ly) / len
        if (t <= 0f || t >= 1f) return null
        val dx = px - (ax + t * lx)
        val dy = py - (ay + t * ly)
        val d = hypot(dx, dy)
        // Right on the line, either side will do.
        return if (d < 0.5f) Triple(0f, -ly / sqrt(len), lx / sqrt(len)) else Triple(d, dx / d, dy / d)
    }

    private fun keepIn(b: Body, w: Float, h: Float) {
        if (b.fixed) return
        b.x = b.x.coerceIn(b.r + EDGE, max(w - b.r - EDGE, b.r + EDGE))
        b.y = b.y.coerceIn(b.r + EDGE, max(h - b.r - EDGE, b.r + EDGE))
    }

    /** Opens the web out to use the space it has, without ever pushing bubbles closer together. */
    private fun spread(bodies: List<Body>, w: Float, h: Float) {
        val cx = w / 2
        val cy = h / 2
        val out = bodies.filter { !it.fixed }
        if (out.isEmpty()) return
        fun room(half: Float, at: (Body) -> Float) = out.minOf { b -> abs(at(b)).let { if (it < 1f) 9f else (half - b.r - EDGE) / it } }.coerceIn(1f, 1.7f)
        val sx = room(cx) { it.x - cx }
        val sy = room(cy) { it.y - cy }
        out.forEach { it.x = cx + (it.x - cx) * sx; it.y = cy + (it.y - cy) * sy }
    }

    // ---- What's behind a bubble ----

    /** Something written about them: where it came from, when, and the start of it. */
    data class Quote(val day: Long, val text: String)

    data class About(
        /** "14 moments in two months, 5 of them this week". Null when there have been none. */
        val counted: String?,
        /** Check-ins with this in them, newest first, for the small feeling grid. */
        val checks: List<FeelingCheck>,
        /** "Mostly settled. The tense times nearly all come in the evening." */
        val felt: String?,
        /** Answers typed in the app, newest first. */
        val quotes: List<Quote>,
        /** Links from journal notes, newest first. The notes' words are only on the device that reads them. */
        val notes: List<JournalLink>,
        /** Something to write about them, or null for you, helpers and needs. */
        val question: String?,
    )

    private const val WINDOW_DAYS = 60

    fun about(state: JournalState, library: Map<String, LibraryItem>, node: ConnectionWeb.Node, today: Long, lookingBack: Boolean = false): About {
        val theme = node.id.removePrefix("topic:").takeIf { node.kind == Kind.TOPIC }
        val mine = ConnectionWeb.signals(state, library).filter { s ->
            s.source.moment && s.day <= today && s.day > today - WINDOW_DAYS && if (theme != null) theme in s.themes else s.who?.id == node.id
        }.distinctBy { it.id }
        val ids = mine.map { it.id }.toSet()
        val week = mine.count { it.day > today - 7 }
        val then = if (lookingBack) "that week" else "this week"
        val counted = when {
            mine.isEmpty() -> null
            else -> "${mine.size} moment${if (mine.size == 1) "" else "s"} in two months" + when {
                week == 0 -> ", none $then"
                week == mine.size -> if (mine.size == 1) ", $then" else ", all $then"
                else -> ", $week of them $then"
            }
        }
        val checks = state.feelings.filter { "c:${it.id}" in ids }.sortedByDescending { it.createdAt }
        val quotes = state.entries.filter { "e:${it.id}" in ids && it.text.isNotBlank() }.sortedByDescending { it.createdAt }.take(3)
            .map { Quote(it.day, short(it.text)) }
        val notes = state.journalLinks.filter { "n:${it.id}" in ids }.sortedByDescending { it.day }.take(4)
        val asks = node.kind == Kind.PERSON || node.kind == Kind.TOPIC
        return About(counted, checks, felt(checks, mine), quotes, notes, if (asks) question(node, mine, today) else null)
    }

    private fun short(text: String, max: Int = 170): String =
        text.trim().replace(Regex("\\s+"), " ").let { if (it.length <= max) it else it.take(max).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…" }

    /** How it usually feels, and when the tense times come if they come at a particular time. */
    private fun felt(checks: List<FeelingCheck>, moments: List<ConnectionWeb.Signal>): String? {
        if (checks.size < 3) {
            val tones = moments.mapNotNull { it.tone }
            if (tones.size < 3) return null
            return when (ConnectionWeb.toneOf(tones)!!) {
                Tone.WARM -> "Mostly warm."
                Tone.TENSE -> "Mostly tense."
                Tone.MIXED -> "A mix of warm and tense."
            }
        }
        val (area, n) = checks.groupingBy { it.quadrant }.eachCount().maxBy { it.value }
        val usual = if (n * 2 >= checks.size) "Mostly ${area.lower}." else "All over the grid, with no one usual feeling."
        val (tense, rest) = checks.partition { it.pleasant <= -20 }
        if (tense.size < 2 || rest.isEmpty()) return usual
        fun clearly(hit: (FeelingCheck) -> Boolean) = tense.count(hit) * 3 >= tense.size * 2 && rest.count(hit) * 2 < rest.size
        val part = DayPart.entries.firstOrNull { p -> clearly { it.part == p } }
        val with = leads.entries.firstOrNull { (tag, _) -> clearly { tag in it.tags } }?.value
        val hard = if (tense.all { it.pleasant <= -20 && it.energy < 0 }) "low" else "tense"
        return when {
            with != null -> "$usual The $hard times mostly come $with."
            part != null -> "$usual The $hard times mostly come in the ${part.label.lowercase()}.".replace("in the midday", "around midday")
            else -> usual
        }
    }

    private val leads = linkedMapOf(
        "Slept badly" to "after a bad night", "Work stress" to "with work stress", "Busy day" to "on busy days", "Unwell or sore" to "when you're unwell or sore",
        "Noise or crowds" to "with noise or crowds", "Alcohol" to "with a drink", "Screens late" to "with late screens",
    )

    private val warmAsks = listOf(
        "What does {name} do that you'd miss first?",
        "Which ten minutes with {name} lately would you play again?",
        "What has {name} made easier this month without knowing it?",
    )
    private val tenseAsks = listOf(
        "What does {name} not know about how the last few weeks have felt to you?",
        "If you and {name} had to swap places for a day, what would surprise you?",
        "What's the kindest true thing you could say to {name} this week?",
    )
    private val plainAsks = listOf(
        "What would {name} say has changed about you this year?",
        "If {name} rang right now, what would you hope they'd say?",
        "What do you and {name} keep nearly talking about?",
    )
    private val topicAsks = listOf(
        "If {name} were weather, what's the forecast for this week?",
        "What would tomorrow look like with half as much {name} in it?",
        "What do you already know about {name} that you keep having to learn again?",
    )

    /** A different one each week, to suit how things are with them. */
    private fun question(node: ConnectionWeb.Node, moments: List<ConnectionWeb.Signal>, today: Long): String {
        val lines = when {
            node.kind == Kind.TOPIC -> topicAsks
            node.quiet -> return "When did you last laugh with ${named(node)}, and what would it take to do it again?"
            else -> when (ConnectionWeb.toneOf(moments.mapNotNull { it.tone })) { Tone.WARM -> warmAsks; Tone.TENSE, Tone.MIXED -> tenseAsks; null -> plainAsks }
        }
        return lines[Math.floorMod(today / 7, lines.size.toLong()).toInt()].replace("{name}", named(node))
    }

    /** What to call them mid-sentence: "Friend A", or "your family" when no one in particular is meant. */
    private fun named(node: ConnectionWeb.Node): String = when (node.id) {
        "role:partner" -> "your partner"
        "role:family" -> "your family"
        "role:friend" -> "your friend"
        "role:work" -> "someone at work"
        else -> if (node.kind == Kind.TOPIC) Wording.midSentence(node.label) else node.label
    }

    /** "28 December" for a frame. */
    fun frameLabel(frame: Frame, today: Long): String =
        if (frame.day == today) "Today" else LocalDate.ofEpochDay(frame.day).format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))
}
