package app.lifehelper.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * What the PC's Timeline screen shows: everything saved over a stretch of days, set out in lanes
 * under the same dates, and the story of any one day in it. Computed fresh from saved data with
 * rules only.
 */
object Timeline {
    /** How far back the screen looks. */
    enum class Span(val label: String) { WEEK("Week"), WEEKS("8 weeks"), ALL("Since day one") }

    /** Days [first] to [last], both included. */
    data class Range(val first: Long, val last: Long) {
        val days: Int get() = (last - first + 1).toInt()
        operator fun contains(day: Long) = day in first..last

        /** Where the middle of [day] sits, from 0 at the start to 1 at the end. */
        fun place(day: Long): Float = (day - first + 0.5f) / days

        /** The day under a point that far along. */
        fun dayAt(place: Float): Long = (first + (place * days).toInt()).coerceIn(first, last)
    }

    /** The first day anything was saved, or null when nothing has been. */
    fun firstDay(state: JournalState, today: Long): Long? = (
        state.feelings.map { it.day } + state.entries.map { it.day } + state.moodLogs.map { it.day } +
            state.noteReadings.filter { !it.off }.map { it.day } + state.journalLinks.filter { it.approved }.map { it.day } +
            state.practiceLogs.map { it.day }
        ).filter { it <= today }.minOrNull()

    fun range(state: JournalState, span: Span, today: Long): Range = when (span) {
        Span.WEEK -> Range(today - 6, today)
        Span.WEEKS -> Range(today - Desk.LINE_DAYS + 1, today)
        // Never less than two weeks, so the first few days don't stretch right across the window.
        Span.ALL -> Range(minOf(firstDay(state, today) ?: today, today - 13), today)
    }

    /** Eight weeks, or everything while there's too little to fill most of that. */
    fun startWith(state: JournalState, today: Long): Span {
        val first = firstDay(state, today)
        return if (first == null || first > today - Desk.LINE_DAYS * 3 / 4) Span.ALL else Span.WEEKS
    }

    /** Dates to write along the top, evenly spaced and no more than nine. */
    fun ticks(range: Range): List<Pair<Long, String>> {
        val step = when {
            range.days <= 9 -> 1
            range.days <= 18 -> 2
            else -> 7 * ((range.days + 62) / 63)
        }
        val named = DateTimeFormatter.ofPattern(if (step == 1) "EEE d" else "d MMM", Locale.ENGLISH)
        return (range.first..range.last step step.toLong()).map { it to LocalDate.ofEpochDay(it).format(named) }
    }

    // ---- The lanes ----

    /** A tag or topic that kept coming up: on [days] days between [from] and [to]. [area] is how those days felt. */
    data class Run(val label: String, val from: Long, val to: Long, val days: Int, val area: Quadrant?)

    /**
     * What was going on, from check-in tags and the topics of journal notes. Days close together
     * join into one run. Longest first, because there may not be room to show them all.
     */
    fun goingOn(state: JournalState, range: Range): List<Run> {
        val checks = state.feelings.filter { it.day in range }
        val tagged = checks.flatMap { c -> c.tags.filter { it in Feelings.contextTags }.map { it to c.day } }
        val topics = state.noteReadings.filter { !it.off && it.day in range }
            .flatMap { r -> r.tags.themes.map { t -> (Tagger.themeLabels[t] ?: t).replaceFirstChar { it.uppercase() } to r.day } }
        val gap = (range.days / 18).coerceAtLeast(1)
        return (tagged + topics).groupBy({ it.first }, { it.second }).flatMap { (label, all) ->
            val days = all.distinct().sorted()
            val runs = mutableListOf<MutableList<Long>>()
            days.forEach { d -> if (runs.isEmpty() || d - runs.last().last() > gap) runs += mutableListOf(d) else runs.last() += d }
            runs.map { run ->
                val felt = Feelings.average(checks.filter { it.day in run.toSet() && (label !in Feelings.contextTags || label in it.tags) })
                Run(label, run.first(), run.last(), run.size, felt?.quadrant)
            }
        }.sortedWith(compareByDescending<Run> { it.days }.thenByDescending { it.to })
    }

    /** One day someone came up, [times] times. */
    data class Meeting(val day: Long, val times: Int, val tone: Tone?)
    data class Someone(val id: String, val label: String, val meetings: List<Meeting>)

    /** The [max] people who came up most. Links hidden on the connection web stay hidden here. */
    fun who(state: JournalState, library: Map<String, LibraryItem>, range: Range, max: Int): List<Someone> =
        moments(state, library).filter { it.day in range }.groupBy { it.who!!.id }
            .map { (id, ss) ->
                Someone(id, ss.first().who!!.label, ss.groupBy { it.day }.toSortedMap().map { (d, on) -> Meeting(d, on.size, ConnectionWeb.toneOf(on.mapNotNull { it.tone })) })
            }
            .sortedWith(compareByDescending<Someone> { p -> p.meetings.sumOf { it.times } }.thenByDescending { it.meetings.last().day })
            .take(max)

    private fun moments(state: JournalState, library: Map<String, LibraryItem>): List<ConnectionWeb.Signal> {
        val hidden = state.profile.linkEdits.filter { it.from == ConnectionWeb.ME && it.hidden }.map { it.to }.toSet()
        return ConnectionWeb.signals(state, library).filter { it.who != null && it.source.moment && it.who.id !in hidden }.distinctBy { it.id to it.who!!.id }
    }

    /** Something used on a day: a skill, Panic help or one of the written tools. */
    data class Tried(val day: Long, val title: String, val helped: Int? = null)

    fun tried(state: JournalState, library: Map<String, LibraryItem>, range: Range): List<Tried> = (
        state.practiceLogs.mapNotNull { l -> library[l.practiceId]?.title?.let { Tried(l.day, it, l.helped) } } +
            state.thoughtRecords.map { Tried(it.day, "Thought record") } +
            state.unpacks.map { Tried(it.day, "Unpack a feeling") } +
            state.panics.map { Tried(it.day, "Panic help") } +
            state.eatUrges.map { Tried(it.day, "Urge to eat", EatingUrges.helped(it)) } +
            state.worry.ratings.map { Tried(it.day, "Worry map") }
        ).filter { it.day in range }.sortedWith(compareBy({ it.day }, { it.helped == null })).distinctBy { it.day to it.title }

    /** What was written on a day: [notes] journal notes, and [here] letters typed in the app. */
    data class Written(val day: Long, val notes: Int, val here: Int)

    fun written(state: JournalState, range: Range): List<Written> {
        val notes = noteTitles(state).filter { it.first in range }.groupingBy { it.first }.eachCount()
        val here = state.entries.filter { it.day in range && it.text.isNotBlank() }.groupBy { it.day }.mapValues { (_, es) -> es.sumOf { it.text.length } }
        return (notes.keys + here.keys).sorted().map { Written(it, notes[it] ?: 0, here[it] ?: 0) }
    }

    /** Each journal note the app has read something from, once, as its day and title. */
    private fun noteTitles(state: JournalState): List<Pair<Long, String>> = (
        state.noteReadings.filter { !it.off }.map { it.day to (it.noteTitle ?: it.id) } +
            state.journalLinks.filter { it.approved }.map { it.day to (it.noteTitle ?: it.id) }
        ).distinct()

    /** Everything drawn for a range. */
    data class Lanes(
        val range: Range,
        val mood: List<Desk.MoodDay>,
        val stress: Map<Long, Double>,
        val goingOn: List<Run>,
        val who: List<Someone>,
        val tried: List<Tried>,
        val written: List<Written>,
        /** How each day's time split, from LifeData, with the few biggest groups named and the rest as Other. */
        val time: List<TimeSpent.Split> = emptyList(),
        /** The groups [time] names, biggest first. */
        val timeGroups: List<String> = emptyList(),
        /** Minutes of high stress the ring counted each day, from HealthDashboard. */
        val body: Map<Long, Int> = emptyMap(),
        /** Days over this many minutes are high for this person, drawn darker. */
        val bodyHigh: Int = Health.HIGH_FLOOR,
    ) {
        /** Every day with something to show, oldest first. */
        val busy: List<Long> = (
            mood.map { it.day } + stress.keys + goingOn.flatMap { listOf(it.from, it.to) } + who.flatMap { p -> p.meetings.map { it.day } } +
                tried.map { it.day } + written.map { it.day } + time.map { it.day } + body.keys
            ).distinct().sorted()
    }

    fun lanes(state: JournalState, library: Map<String, LibraryItem>, span: Span, today: Long, people: Int = 4): Lanes {
        val range = range(state, span, today)
        val line = Desk.moodLine(state, today, range.days)
        return Lanes(
            range,
            // Seven days are few enough to draw as they were.
            if (span == Span.WEEK) line.map { it.copy(line = it.mood) } else line,
            (range.first..range.last).mapNotNull { d -> Feelings.dayStress(state, d)?.let { d to it } }.toMap(),
            goingOn(state, range), who(state, library, range, people), tried(state, library, range), written(state, range),
        ).let { l ->
            val groups = TimeSpent.biggest(state, range.first..range.last)
            l.copy(
                time = TimeSpent.splits(state, range.first..range.last, groups), timeGroups = groups,
                body = state.healthDays.filter { it.day in range.first..range.last && it.stressMin != null }.associate { it.day to it.stressMin!! },
                bodyHigh = Health.highStress(state, today),
            )
        }
    }

    // ---- In words ----

    /** A run of days well below or above the usual. [peak] is the day furthest from it. */
    data class Stretch(val from: Long, val to: Long, val peak: Long, val low: Boolean, val depth: Double)

    private const val OFF_USUAL = 0.5

    /** The low and good stretches in a mood line, oldest first. Each has at least three days with a mood. */
    fun stretches(line: List<Desk.MoodDay>): List<Stretch> {
        if (line.size < 7) return emptyList()
        val usual = usual(line)
        fun side(d: Desk.MoodDay) = if (d.line <= usual - OFF_USUAL) -1 else if (d.line >= usual + OFF_USUAL) 1 else 0
        val groups = mutableListOf<MutableList<Desk.MoodDay>>()
        line.forEach { d ->
            val last = groups.lastOrNull()?.last()
            if (last == null || side(last) != side(d) || d.day - last.day > 7) groups += mutableListOf(d) else groups.last() += d
        }
        return groups.filter { it.size >= 3 && side(it[0]) != 0 }.map { g ->
            val peak = g.maxBy { abs(it.line - usual) }
            Stretch(g.first().day, g.last().day, peak.day, side(peak) < 0, abs(peak.line - usual))
        }
    }

    private fun usual(line: List<Desk.MoodDay>): Double = line.map { it.line }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }

    /** "A rough patch mid-December, and a quick way back up". */
    fun headline(lanes: Lanes, span: Span, today: Long): String {
        val line = lanes.mood
        if (span == Span.WEEK) {
            if (line.size < 3) return "Your last seven days"
            val best = line.maxBy { it.mood }
            val worst = line.minBy { it.mood }
            if (best.mood - worst.mood < 1) return "An even sort of week"
            return "${weekday(worst.day, today, start = true)} was the heaviest day, ${weekday(best.day, today)} the lightest"
        }
        if (line.size < 7) return "Your days, side by side"
        val all = stretches(line)
        val low = all.filter { it.low }.maxByOrNull { it.depth }
        val high = all.filter { !it.low }.maxByOrNull { it.depth }
        val lastMood = line.last().day
        fun going(s: Stretch) = s.to == lastMood && today - lastMood <= 5
        return when {
            low != null && going(low) -> "Heavier going since ${dayMonth(low.from)}"
            low != null -> {
                val back = line.firstOrNull { it.day > low.peak && it.line >= usual(line) }?.let { it.day - low.peak }
                "A rough patch ${partOfMonth(low.peak)}, and " + when {
                    back == null -> "easier days since"
                    back <= 7 -> "a quick way back up"
                    back <= 16 -> "a steady climb back up"
                    else -> "a slow climb back up"
                }
            }
            high != null && going(high) -> "A good run since ${dayMonth(high.from)}, and still going"
            high != null -> "Mostly steady, with a good run ${partOfMonth(high.peak)}"
            else -> "Steady going, with no big swings"
        }
    }

    /** Something that stands out, with the [days] behind it so they can be shown on the lanes. */
    data class Notice(val title: String, val text: String, val days: Set<Long>)

    /** Tags that can bring a hard patch on, as the start of "… comes first". */
    private val leadsIn = mapOf(
        "Slept badly" to "Bad sleep", "Work stress" to "Work stress", "Busy day" to "A busy day", "Alcohol" to "A drink",
        "Caffeine" to "Caffeine", "Screens late" to "A late screen", "Unwell or sore" to "Feeling unwell", "Noise or crowds" to "Noise",
    )

    /** Up to [max] things that stand out in the range, each with enough days behind it to say so. */
    fun notices(state: JournalState, library: Map<String, LibraryItem>, lanes: Lanes, span: Span, today: Long, max: Int = 3): List<Notice> {
        val out = mutableListOf<Notice>()
        val tagDays = state.feelings.filter { it.day in lanes.range }.flatMap { c -> c.tags.map { it to c.day } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }

        if (span == Span.WEEK) Trends.compareWeeks(state, today)?.changes?.filter { !it.steady && it.label != "Days checked in" }?.forEach { c ->
            out += Notice("${c.label} is ${if (c.diff > 0) "up" else "down"} on last week", "Averaging ${f1(c.now)} out of 5, from ${f1(c.then)}.", emptySet())
        }

        // What the hard patches had in common just before they started.
        val dips = stretches(lanes.mood).filter { it.low }
        val checkDays = state.feelings.filter { it.day in lanes.range }.map { it.day }.toSet()
        if (dips.size >= 2) leadsIn.mapNotNull { (tag, words) ->
            val days = tagDays[tag] ?: return@mapNotNull null
            // A tag that's there most days would be there before anything.
            if (days.size * 2 > checkDays.size) return@mapNotNull null
            val led = dips.map { d -> days.filter { it in d.from - 3..d.from + 1 }.toSet() }.filter { it.isNotEmpty() }
            if (led.size < 2 || led.size * 3 < dips.size * 2) null else led.size to Notice(
                "$words comes first",
                if (led.size == dips.size) "${if (dips.size == 2) "Both" else "All ${dips.size}"} hard patches started within a few days of it." else "${led.size} of ${dips.size} hard patches started within a few days of it.",
                led.flatten().toSet(),
            )
        }.maxByOrNull { it.first }?.let { out += it.second }

        val factors = FactorPatterns.find(state, today).filter { !it.early && !(it.tag == "Work stress" && it.measure == FactorPatterns.Measure.STRESS) && tagDays[it.tag] != null }
        fun notice(f: FactorPatterns.Factor): Notice {
            val with = f1(f.with)
            val without = f1(f.without)
            return Notice(
                Desk.patternTitle(f),
                when (f.measure) {
                    FactorPatterns.Measure.STRESS -> "Stress averages $with then, and $without on other days."
                    FactorPatterns.Measure.MOOD -> "Mood averages $with then, and $without on other days."
                    FactorPatterns.Measure.NEXT_DAY_MOOD -> "The next day's mood averages $with, and $without after other days."
                },
                tagDays.getValue(f.tag),
            )
        }
        factors.firstOrNull { it.helps }?.let { out += notice(it) }

        val quiet = Desk.onYourMind(state, library, today).firstOrNull { it.quiet }
        if (quiet != null) {
            val theirs = moments(state, library).filter { it.who!!.id == quiet.id && it.day <= today }
            val warm = ConnectionWeb.toneOf(theirs.mapNotNull { it.tone }) == Tone.WARM
            out += Notice(
                "${quiet.label} has gone quiet",
                "No mention since ${dayMonth(theirs.maxOf { it.day })}." + if (warm) " They were good days when they did come up." else "",
                theirs.map { it.day }.filter { it in lanes.range }.toSet(),
            )
        }

        lanes.tried.filter { it.helped != null }.groupBy { it.title }.filter { (_, t) -> t.size >= 2 && t.mapNotNull { it.helped }.average() >= 4 }
            .maxByOrNull { it.value.size }?.let { (title, t) ->
                out += Notice("$title keeps helping", "You gave it ${whole(t.mapNotNull { it.helped }.average())} out of 5 over ${t.size} goes.", t.map { it.day }.toSet())
            }
        // Only habits here: a person isn't something to be warned about.
        factors.firstOrNull { !it.helps && it.tag in Feelings.contextTags }?.let { out += notice(it) }
        return out.distinctBy { it.title }.take(max)
    }

    // ---- One day ----

    /** Someone who came up on a day. [id] is theirs on the connection web. */
    data class Met(val id: String, val label: String, val tone: Tone?)

    data class Story(
        val day: Long,
        /** How the day felt overall, for its colour. */
        val area: Quadrant?,
        /** "Wound up, then low". */
        val title: String,
        /** "Checked in twice. Stress 4 of 5." */
        val detail: String?,
        val tags: List<String>,
        val who: List<Met>,
        /** Answers typed in the app that day. */
        val wrote: List<Entry>,
        /** Titles of that day's journal notes. */
        val notes: List<String>,
        val tried: List<Tried>,
        /** Null when there's nothing to say about the days before. */
        val before: String?,
        /** Null when there's nothing to say about the days after. */
        val after: String?,
        /** Something to write about, or null for a day with nothing in it. */
        val question: String?,
    ) {
        val empty: Boolean get() = question == null
    }

    fun story(state: JournalState, library: Map<String, LibraryItem>, day: Long, today: Long): Story {
        val path = Feelings.dayPath(state, day)
        val mood = Feelings.dayMood(state, day)
        val stress = Feelings.dayStress(state, day)
        val moments = moments(state, library)
        val who = moments.filter { it.day == day }.groupBy { it.who!!.id }.values.map { ss -> Met(ss[0].who!!.id, ss[0].who!!.label, ConnectionWeb.toneOf(ss.mapNotNull { it.tone })) }
        val wrote = state.entries.filter { it.day == day && (it.text.isNotBlank() || it.choice != null) }.sortedBy { it.createdAt }
        val notes = noteTitles(state).filter { it.first == day }.map { it.second }
        val used = tried(state, library, Range(day, day))

        val felt = path.map { it.label() }.fold(listOf<String>()) { said, w -> if (said.lastOrNull().equals(w, ignoreCase = true)) said else said + w }
        // A day with many check-ins is told by where it started, its middle and where it ended.
        val shown = if (felt.size <= 3) felt else listOf(felt.first(), felt[felt.size / 2], felt.last())
        // Without a check-in, the feelings read in that day's notes say how it went.
        val read = state.noteReadings.filter { !it.off && it.day == day }.map { it.tags }
        val fromNotes = read.flatMap { it.emotions }.distinct().take(3).takeIf { path.isEmpty() && mood == null }.orEmpty()
        val nothing = path.isEmpty() && mood == null && who.isEmpty() && wrote.isEmpty() && notes.isEmpty() && used.isEmpty()
        val title = when {
            shown.isNotEmpty() -> shown.mapIndexed { i, w -> if (i == 0) w.replaceFirstChar { it.uppercase() } else w.lowercase() }.joinToString(", then ")
            mood != null -> if (mood >= 3.5) "A good day" else if (mood <= 2.5) "A hard day" else "A middling day"
            fromNotes.isNotEmpty() -> fromNotes.joinToString(", ") { it.lowercase() }.replaceFirstChar { it.uppercase() }
            nothing -> "Nothing saved"
            else -> "No check-in"
        }
        val detail = listOfNotNull(
            when (path.size) { 0 -> null; 1 -> "Checked in once."; 2 -> "Checked in twice."; else -> "Checked in ${path.size} times." },
            if (path.isEmpty() && mood != null) "Mood ${whole(mood)} of 5." else null,
            stress?.let { "Stress ${whole(it)} of 5." },
            if (fromNotes.isNotEmpty()) "Going by what you wrote." else null,
        ).joinToString(" ").ifEmpty { null }
        val area = Feelings.average(path)?.quadrant ?: mood?.let { if (it >= 3.5) Quadrant.SETTLED else if (it <= 2.5) Quadrant.LOW else null }
            ?: when (ConnectionWeb.toneOf(read.mapNotNull { it.tone })) { Tone.WARM -> Quadrant.SETTLED; Tone.TENSE -> Quadrant.WOUND_UP; else -> null }
        return Story(
            day, area, title, detail, path.flatMap { it.tags }.filter { it in Feelings.contextTags }.distinct(), who, wrote, notes, used,
            if (nothing) null else before(state, moments, day),
            if (nothing || day >= today) null else after(state, library, day, today, mood),
            if (nothing) null else question(day, today, mood, who),
        )
    }

    /** A check-in tag as something that happened, in the middle of a sentence. */
    private val happened = mapOf(
        "Slept badly" to "you slept badly", "Slept well" to "you slept well", "Work stress" to "work was stressful", "Busy day" to "things were busy",
        "Outdoors" to "you got outside", "Exercise" to "you exercised", "Time alone" to "you had time alone", "Social time" to "you saw people",
        "Alcohol" to "you had a drink", "Caffeine" to "you had caffeine", "Screens late" to "you were on screens late",
        "Unwell or sore" to "you were unwell or sore", "Noise or crowds" to "it was noisy or crowded",
    )

    /** What the three days before held, in up to three sentences. */
    private fun before(state: JournalState, moments: List<ConnectionWeb.Signal>, day: Long): String? {
        val earlier = day - 3 until day
        val out = mutableListOf<String>()
        val tagDays = state.feelings.filter { it.day in earlier }.flatMap { c -> c.tags.filter { it in happened }.map { it to c.day } }.groupBy({ it.first }, { it.second })
        val most = tagDays.map { (t, ds) -> happened.getValue(t) to ds.toSet() }.sortedWith(compareByDescending<Pair<String, Set<Long>>> { it.second.size }.thenByDescending { it.second.max() }).take(2)
        most.forEachIndexed { i, (said, ds) ->
            val first = most[0].second.size
            out += when {
                i > 0 && first > 1 && ds.size == first -> "${said.replaceFirstChar { it.uppercase() }} on ${if (first == 2) "two of them" else "all three"} as well."
                i > 0 && first == 3 && ds.size == 2 -> "On two of them, $said."
                ds.size == 3 -> "All three days before, $said."
                ds.size == 2 -> "On two of the three days before, $said."
                else -> "${ago(day - ds.first())}, $said."
            }
        }
        moments.filter { it.day in earlier && it.tone != null }.maxWithOrNull(compareBy({ it.day }, { it.tone == Tone.TENSE }))?.let { s ->
            val tone = when (s.tone!!) { Tone.WARM -> "warm"; Tone.TENSE -> "tense"; Tone.MIXED -> "a bit of both" }
            out += "${s.who!!.label} came up ${ago(day - s.day).lowercase()}, and it was $tone."
        }
        if (out.size < 2) {
            val moods = earlier.mapNotNull { Feelings.dayMood(state, it) }
            if (moods.size >= 2) {
                if (moods.average() <= 2.3) out += "The days before were heavy too."
                if (moods.average() >= 3.8) out += "The days before were good ones."
            }
        }
        return out.joinToString(" ").ifEmpty { null }
    }

    private fun ago(days: Long): String = if (days == 1L) "The day before" else "${if (days == 2L) "Two" else "Three"} days before"

    /** What was tried in the few days after, and where the mood went in the week after. */
    private fun after(state: JournalState, library: Map<String, LibraryItem>, day: Long, today: Long, mood: Double?): String? {
        val out = mutableListOf<String>()
        tried(state, library, Range(day, minOf(day + 3, today))).lastOrNull { it.day > day }?.let { t ->
            out += "You used ${t.title} " + when (t.day - day) { 1L -> "the next day."; 2L -> "two days later."; else -> "three days later." }
        }
        val week = (day + 1..minOf(day + 7, today)).mapNotNull { d -> Feelings.dayMood(state, d)?.let { d to it } }
        fun by(d: Long) = if (d == day + 1) "The next day" else if (d == day + 7) "A week later" else "By ${LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
        if (mood != null && week.isNotEmpty()) when {
            mood <= 2.6 -> {
                val lift = week.firstOrNull { (_, m) -> m >= 3 && m >= mood + 0.9 }
                if (lift != null) {
                    val how = Feelings.average(Feelings.dayPath(state, lift.first))?.quadrant?.takeIf { it.pleasant > 0 }
                    out += "${by(lift.first)} it had lifted" + (how?.let { " and you were ${it.lower}" } ?: "") + "."
                } else if (week.size >= 2) out += "The days after stayed heavy."
            }
            mood >= 3.6 -> {
                val drop = week.firstOrNull { (_, m) -> m <= mood - 1.2 }
                if (drop != null) out += "${by(drop.first)} it had dipped again." else if (week.size >= 2) out += "The good run held in the days after."
            }
            week.size >= 2 -> {
                val next = week.take(3).map { it.second }.average()
                out += if (next >= mood + 0.6) "The days after were better." else if (next <= mood - 0.6) "The days after were harder." else "The days after were much the same."
            }
        }
        return out.joinToString(" ").ifEmpty { null }
    }

    private val hardQuestions = listOf(
        "If {day} came round again, what's the one thing you'd do before dinner?",
        "You get to rewind {day} to one moment. Which one, and what do you do this time?",
        "What did {day} need at three in the afternoon that it didn't get?",
        "If a friend had a day like {day}, what would you text them at lunchtime?",
    )
    private val goodQuestions = listOf(
        "If you could bottle one minute of {day}, which minute?",
        "Who or what gets the credit for {day}?",
        "If {day} had a soundtrack and a smell, what would they be?",
        "What would it take to get another day like {day}, this week?",
    )
    private val plainQuestions = listOf(
        "If {day} were a scene in a film, where would it open?",
        "What's one small thing from {day} you'd lose if you didn't write it down?",
        "What were you putting off on {day}, and is it still waiting?",
    )

    /** Something to write about that day. The same day always asks the same thing. */
    private fun question(day: Long, today: Long, mood: Double?, who: List<Met>): String {
        val near = when (day) { today -> "today"; today - 1 -> "yesterday"; else -> null }
        val that = near ?: ("that " + LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
        val tense = who.firstOrNull { it.tone == Tone.TENSE }?.label
        val from = when {
            tense != null && day % 2 == 0L -> listOf("If $tense told the story of {day}, how would it go?")
            mood == null -> plainQuestions
            mood <= 2.6 -> hardQuestions
            mood >= 3.6 -> goodQuestions
            else -> plainQuestions
        }
        return from[Math.floorMod(day, from.size.toLong()).toInt()].replace("on {day}", near ?: "on $that").replace("{day}", that)
    }

    // ---- Dates in words ----

    private fun dayMonth(day: Long): String = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))

    private fun weekday(day: Long, today: Long, start: Boolean = false): String = when (day) {
        today -> if (start) "Today" else "today"
        today - 1 -> if (start) "Yesterday" else "yesterday"
        else -> LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    }

    /** "mid-December", "in early November". */
    private fun partOfMonth(day: Long): String {
        val d = LocalDate.ofEpochDay(day)
        val month = d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return if (d.dayOfMonth <= 10) "in early $month" else if (d.dayOfMonth <= 20) "in mid-$month" else "in late $month"
    }

    private fun whole(v: Double): String = f1(v).removeSuffix(".0")
    private fun f1(v: Double) = "%.1f".format(Locale.ENGLISH, v)
}
