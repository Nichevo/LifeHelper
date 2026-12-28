package app.lifehelper.core

import app.lifehelper.core.JournalNotes.Note
import kotlin.math.ln

/**
 * The PC's Journal screen: one of the person's own notes laid out to read, what it was read as,
 * and what the app already knows that goes with it. The person writes in Obsidian; nothing here
 * changes a note, and everything here is rules.
 */
object JournalPage {
    // ---- The note, to read ----

    enum class Kind { PERSON, FEELING, TOPIC, HABIT }

    /** Words in a [Block] that were read as something. [id] is the feeling, theme or trap, or the person's place on the connection web. */
    data class Mark(val from: Int, val to: Int, val kind: Kind, val id: String)

    enum class Shape { HEADING, TEXT, BULLET, QUOTE }

    data class Block(val shape: Shape, val text: String, val marks: List<Mark> = emptyList())

    private val dates = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val question = Regex("(?m)^question:\\s*\"?(.*?)\"?\\s*$")
    private val headingLine = Regex("^ {0,3}#{1,6}[ \\t]+(.*?)#*\\s*$")
    private val bulletLine = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+(?:\\[[ xX]]\\s+)?(.*)$")
    private val quoteLine = Regex("^\\s*>+\\s?(?:\\[![^\\]]*][+-]?\\s*)?(.*)$")
    private val rule = Regex("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$")
    private val emphasis = Regex("(\\*{1,3}|_{1,3}|~~|==|`)(?=\\S)(.+?)(?<=\\S)\\1(?![\\p{L}\\d])")
    private const val TITLE_MAX = 64

    private fun plain(line: String): String {
        var t = line
        repeat(3) { t = emphasis.replace(t) { it.groupValues[2] } }
        return t.trim()
    }

    /**
     * What to call a note: the question it was started with, its file name without the date, its
     * first heading, or else how it starts. Daily notes are often named only by their date.
     */
    fun title(note: Note): String {
        JournalNotes.frontMatter(note.text)?.let { question.find(it)?.groupValues?.get(1) }?.replace("\\\"", "\"")?.takeIf { it.isNotBlank() }?.let { return it }
        val name = dates.replace(note.title, "").trim(' ', '-', '_', ',', '.')
        if (name.any { it.isLetter() }) return name
        val lines = JournalNotes.words(note.text, embeds = false).lines()
        lines.firstNotNullOfOrNull { l -> headingLine.find(l)?.let { plain(it.groupValues[1]) }?.takeIf { h -> h.any { it.isLetter() } && !dates.containsMatchIn(h) } }?.let { return it }
        val start = JournalNotes.sentences(JournalNotes.peek(note, max = 400)).firstOrNull()?.second ?: return "Untitled"
        return if (start.length <= TITLE_MAX) start.trimEnd('.') else start.take(TITLE_MAX).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…"
    }

    /** The note in blocks, with the words marked that [reading] rests on. Only the first word for each topic is, since topic words are common ones. */
    fun blocks(note: Note, reading: NoteReading, people: List<Person>): List<Block> {
        val out = mutableListOf<Pair<Shape, String>>()
        var open = false
        JournalNotes.words(note.text, embeds = false).lines().forEach { line ->
            if (line.isBlank() || rule.matches(line)) { open = false; return@forEach }
            val (shape, raw) = headingLine.find(line)?.let { Shape.HEADING to it.groupValues[1] }
                ?: quoteLine.find(line)?.let { Shape.QUOTE to it.groupValues[1] }
                ?: bulletLine.find(line)?.let { Shape.BULLET to it.groupValues[1] }
                ?: (Shape.TEXT to line)
            val text = plain(raw)
            if (text.isEmpty()) return@forEach
            // Lines straight after each other belong together, as they do in Obsidian.
            if (open && shape == out.last().first && (shape == Shape.TEXT || shape == Shape.QUOTE)) out[out.lastIndex] = shape to out.last().second + "\n" + text
            else out += shape to text
            open = shape != Shape.HEADING
        }
        if (out.firstOrNull()?.let { it.first == Shape.HEADING && it.second.equals(title(note), ignoreCase = true) } == true) out.removeAt(0)
        val seen = mutableSetOf<String>()
        return out.map { (shape, text) -> Block(shape, text, if (shape == Shape.HEADING || reading.off) emptyList() else marks(text, reading.tags, people, seen)) }
    }

    private fun marks(text: String, tags: EntryTags, people: List<Person>, seen: MutableSet<String>): List<Mark> {
        val found = JournalNotes.named(text, people).map { Mark(it.from, it.to, Kind.PERSON, it.id) } + Tagger.cues(text).mapNotNull { c ->
            when (c.kind) {
                Tagger.CueKind.FEELING -> Mark(c.from, c.to, Kind.FEELING, c.label).takeIf { c.label in tags.emotions }
                Tagger.CueKind.HABIT -> Mark(c.from, c.to, Kind.HABIT, c.label).takeIf { c.label in tags.traps }
                Tagger.CueKind.TOPIC -> Mark(c.from, c.to, Kind.TOPIC, c.label).takeIf { c.label in tags.themes && c.label !in everyday }
            }
        }
        // Where two overlap, the more telling one stays: people, then feelings, then habits, then topics.
        val kept = mutableListOf<Mark>()
        found.sortedWith(compareBy({ listOf(Kind.PERSON, Kind.FEELING, Kind.HABIT, Kind.TOPIC).indexOf(it.kind) }, { it.from }, { -it.to })).forEach { m ->
            if (kept.any { it.from < m.to && m.from < it.to }) return@forEach
            if (m.kind == Kind.TOPIC && !seen.add(m.id)) return@forEach
            kept += m
        }
        return kept.sortedBy { it.from }
    }

    /** Topics found by words as common as "said" and "need". They count, but aren't worth pointing at. */
    private val everyday = setOf("communication", "needs")

    // ---- What it was read as ----

    /** One thing a note was read as, for a chip. [id] is the feeling, theme or trap, or the person's place on the connection web. */
    data class Chip(val kind: Kind, val id: String, val label: String)

    fun chips(note: Note, reading: NoteReading, people: List<Person>): List<Chip> {
        if (reading.off) return emptyList()
        val named = JournalNotes.named(JournalNotes.body(note.text), people).distinctBy { it.id }.map { Chip(Kind.PERSON, it.id, it.label) }
        val picked = reading.word?.let(Feelings::find)
        val pickedLabel = picked?.let { tagOf(it) }
        val feelings = reading.tags.emotions.map { Chip(Kind.FEELING, it, if (it == pickedLabel) picked.word else it.replaceFirstChar { c -> c.uppercase() }) }
        return named + feelings +
            reading.tags.themes.map { Chip(Kind.TOPIC, it, label(it)) } +
            reading.tags.traps.map { Chip(Kind.HABIT, it, (Tagger.trapLabels[it] ?: it).replaceFirstChar { c -> c.uppercase() }) }
    }

    private fun label(theme: String) = (Tagger.themeLabels[theme] ?: theme).replaceFirstChar { it.uppercase() }

    /** Everything a note can be read as that this one wasn't, for adding by hand. */
    fun addable(reading: NoteReading): List<Chip> =
        (Tagger.emotions.keys - reading.tags.emotions.toSet()).map { Chip(Kind.FEELING, it, it.replaceFirstChar { c -> c.uppercase() }) } +
            (Tagger.themeLabels.keys - reading.tags.themes.toSet()).map { Chip(Kind.TOPIC, it, label(it)) } +
            (Tagger.trapLabels.keys - reading.tags.traps.toSet()).map { Chip(Kind.HABIT, it, Tagger.trapLabels.getValue(it).replaceFirstChar { c -> c.uppercase() }) }

    /** Takes a chip off the note, or puts one on. A person can't be corrected here: they're named in the note itself. */
    fun set(reading: NoteReading, chip: Chip, on: Boolean): NoteReading = when (chip.kind) {
        Kind.PERSON -> reading
        Kind.FEELING -> JournalNotes.setTag(reading, JournalNotes.FEELING, chip.id, on).let { if (!on && it.word?.let(Feelings::find)?.let(::tagOf) == chip.id) it.copy(word = null) else it }
        Kind.TOPIC -> JournalNotes.setTag(reading, JournalNotes.TOPIC, chip.id, on)
        Kind.HABIT -> JournalNotes.setTag(reading, JournalNotes.HABIT, chip.id, on)
    }

    // ---- Which note ----

    /** How long after being saved a note without a date still counts as the one being written. */
    private const val WRITING_MS = 10 * 60_000L
    private const val WRITING_WORDS = 12

    /**
     * The note to follow: the newest journal note, or one without a date that was saved in the
     * last few minutes when there's no journal note for today.
     */
    fun current(notes: List<Note>, today: Long, now: Long): Note? {
        val newest = JournalNotes.latest(notes, today)
        if (newest != null && JournalNotes.datedDay(newest) == today) return newest
        val fresh = notes.filter { it.savedAt > now - WRITING_MS && JournalNotes.body(it.text).split(Regex("\\s+")).count(String::isNotBlank) >= WRITING_WORDS }.maxByOrNull { it.savedAt }
        return fresh ?: newest
    }

    /** Every note with something in it, newest first. */
    fun shelf(notes: List<Note>, today: Long): List<Note> =
        notes.filter { JournalNotes.dayOf(it) <= today && JournalNotes.peek(it).isNotEmpty() }
            .sortedWith(compareByDescending<Note> { JournalNotes.dayOf(it) }.thenByDescending { it.savedAt }.thenBy { it.path })

    // ---- Beside it: been here before ----

    /** Something written earlier that's about the same things. [path] is the note it's from, or null for an answer written in the app. */
    data class Before(val day: Long, val quote: String, val also: String, val path: String?)

    private data class Earlier(val day: Long, val tags: Set<String>, val text: () -> String, val path: String?)

    private fun tagsOf(t: EntryTags, themes: Boolean = true): Set<String> =
        (t.emotions.map { "${JournalNotes.FEELING}:$it" } + t.traps.map { "${JournalNotes.HABIT}:$it" } + (if (themes) t.themes.map { "${JournalNotes.TOPIC}:$it" } else emptyList())).toSet()

    private fun say(tag: String): String = tag.substringAfter(':').let { id ->
        when (tag.substringBefore(':')) {
            JournalNotes.FEELING -> "feeling $id"
            JournalNotes.HABIT -> Tagger.trapLabels[id] ?: id
            else -> Tagger.themeLabels[id] ?: id
        }
    }

    private fun earlier(notes: List<Note>, state: JournalState, before: Long, not: String): List<Earlier> {
        val byId = notes.associateBy { JournalNotes.readingId(it.path) }
        return state.noteReadings.filter { !it.off && it.id != not && it.day <= before }.mapNotNull { r ->
            val n = byId[r.id] ?: return@mapNotNull null
            Earlier(r.day, tagsOf(r.tags) + r.tags.people.map { "who:${it.lowercase()}" }, { JournalNotes.body(n.text) }, n.path)
        } + state.entries.filter { it.text.isNotBlank() && it.tags != null && it.day <= before }.map { e ->
            Earlier(e.day, tagsOf(e.tags!!) + (e.tags.people + listOfNotNull(e.personName)).map { "who:${it.lowercase()}" }, { e.text }, null)
        }
    }

    /**
     * The earlier note or answer that has the most in common with this one, counting rarer things
     * for more. Null when nothing has at least two things in common, one of them more than a person.
     */
    fun before(note: Note, reading: NoteReading, notes: List<Note>, state: JournalState): Before? {
        if (reading.off) return null
        val mine = tagsOf(reading.tags) + JournalNotes.named(JournalNotes.body(note.text), state.profile.people).map { "who:${it.label.lowercase()}" }
        val all = earlier(notes, state, reading.day - 1, reading.id)
        if (mine.size < 2 || all.isEmpty()) return null
        val often = all.flatMap { it.tags }.groupingBy { it }.eachCount()
        fun weight(tag: String) = ln(1.0 + all.size / (often[tag] ?: 1).toDouble()) * if (tag.substringAfter(':') in everyday) 0.3 else 1.0
        return all.asSequence().map { e -> e to e.tags.intersect(mine) }
            .filter { (_, both) -> both.size >= 2 && both.any { !it.startsWith("who:") && it.substringAfter(':') !in everyday } }
            .sortedWith(compareByDescending<Pair<Earlier, Set<String>>> { (_, both) -> both.sumOf(::weight) }.thenByDescending { it.first.day })
            .take(5).firstNotNullOfOrNull { (e, both) ->
                val text = e.text()
                // Words that may be about a crisis aren't for quoting back.
                if (Safety.check(text) != Safety.Level.NONE) return@firstNotNullOfOrNull null
                val about = both.filter { !it.startsWith("who:") }.sortedByDescending(::weight)
                Before(e.day, telling(text, about) ?: return@firstNotNullOfOrNull null, "also about ${Wording.join(about.take(2).map(::say))}", e.path)
            }
    }

    private const val QUOTE_MAX = 170

    /** The part of an earlier piece of writing that says the most about [tags]. */
    private fun telling(text: String, tags: List<String>): String? {
        val lines = JournalNotes.sentences(text).map { it.second }.filter { s -> s.count { it.isLetter() } >= 8 }
        if (lines.isEmpty()) return null
        fun kind(c: Tagger.Cue) = when (c.kind) {
            Tagger.CueKind.FEELING -> JournalNotes.FEELING
            Tagger.CueKind.HABIT -> JournalNotes.HABIT
            Tagger.CueKind.TOPIC -> JournalNotes.TOPIC
        }
        val scores = lines.map { s -> Tagger.cues(s).map { "${kind(it)}:${it.label}" }.toSet().intersect(tags.toSet()).size }
        val at = scores.indices.maxBy { scores[it] * 100 - it }
        val next = lines.getOrNull(at + 1)
        val said = if (next != null && lines[at].length + next.length < QUOTE_MAX) "${lines[at]} $next" else lines[at]
        return if (said.length <= QUOTE_MAX) said else said.take(QUOTE_MAX).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…"
    }

    // ---- Beside it: keeps coming up ----

    /** Something in this note that other notes and answers lately have too. [days] are those days, this one included. */
    data class Repeat(val text: String, val days: List<Long>)

    const val REPEAT_DAYS = 30
    private const val REPEAT_FROM = 3
    private val times = listOf("", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")

    fun repeat(note: Note, reading: NoteReading, notes: List<Note>, state: JournalState): Repeat? {
        if (reading.off) return null
        // Counted in days, so three notes in one evening are once.
        val lately = earlier(notes, state, reading.day - 1, reading.id).filter { it.day > reading.day - REPEAT_DAYS }
        val best = tagsOf(reading.tags).filter { it.substringAfter(':') !in everyday }
            .map { tag -> tag to lately.filter { tag in it.tags }.map { it.day }.distinct() }
            .filter { it.second.size + 1 >= REPEAT_FROM }
            // Something in nearly everything they write says little, so feelings and habits go first, then whatever is in most.
            .maxWithOrNull(compareBy({ if (it.first.startsWith(JournalNotes.TOPIC)) 0 else 1 }, { it.second.size })) ?: return null
        val n = best.second.size + 1
        return Repeat("The ${times.getOrNull(n) ?: "${n}th"} time in a month you've written about ${say(best.first)}.", (best.second + reading.day).sorted())
    }

    // ---- Beside it: from the profiles ----

    /** A line from a profile that goes with the note. [dim] is the spectrum it's from, and [said] whether the person said it fits this note. */
    data class Known(val dim: String, val text: String, val early: Boolean, val said: Boolean?)

    /** When a note is about one of [tags], what each end of a spectrum has to say. A null end has nothing to add. */
    private class Says(val tags: Set<String>, val dim: String, val left: String?, val right: String?, val split: Boolean = false, val with: PersonRole? = null)

    private val saying = listOf(
        Says(setOf("trap:self-blame", "theme:self-criticism", "emotion:ashamed"), "kind.kind", "When things go wrong, you tend to be harder on yourself than you'd be on a friend.", "You're usually kind to yourself when things go wrong. This might be a time for that."),
        Says(setOf("theme:conflict", "emotion:angry"), "conf.timing", "When you disagree, you tend to step back first and come back to it later.", "When you disagree, you tend to want it sorted out there and then.", split = true),
        Says(setOf("theme:feeling-unheard"), "comm.direct", "You tend to hint and soften, so people can miss what you mean.", "You tend to say things plainly, so not being heard can sting.", split = true),
        Says(setOf("trap:mind-reading"), "comm.reading", "You tend to read between the lines, and that can turn into guessing.", "You like things spelled out. Asking them may settle it."),
        Says(setOf("theme:sensory", "emotion:overwhelmed"), "sens.level", null, "Noise, crowds and busy days take a lot out of you."),
        Says(setOf("theme:energy", "emotion:tired", "theme:after-work"), "type.ie", "Company uses up your energy, and quiet puts it back.", "Being around people tends to give you energy."),
        Says(setOf("emotion:hurt", "emotion:lonely", "emotion:anxious"), "att.worry.partner", null, "You can worry about the bond with a partner, even when things are fine.", with = PersonRole.PARTNER),
        Says(setOf("emotion:overwhelmed", "theme:needs", "emotion:tired"), "att.distance.partner", null, "You like your own space, even with someone close.", with = PersonRole.PARTNER),
        Says(setOf("emotion:hurt", "emotion:angry", "emotion:sad", "emotion:anxious"), "feel.express", "You tend to hold a feeling in, so other people may not know it's there.", "You tend to let feelings show."),
        Says(setOf("trap:catastrophising", "trap:all-or-nothing", "trap:should-statements", "theme:conflict"), "feel.reappraise", "A hard moment tends to stay with you for a while.", "You're good at finding another way to see a hard moment."),
        Says(setOf("theme:conflict"), "conf.aim", "When you disagree, being understood tends to matter more to you than finding a fix.", "When you disagree, you tend to go looking for a fix.", split = true),
        Says(setOf("emotion:overwhelmed", "emotion:anxious", "emotion:angry", "emotion:hurt"), "b5.sens", "You're usually even and steady, so this one stands out.", "You feel things strongly, the good and the hard."),
        Says(setOf("theme:work-stress"), "b5.consc", null, "You like things organised, so loose ends at work can weigh on you."),
        Says(setOf("theme:connection", "emotion:loved"), "love.time", null, "Time together is one of the things that feels like care to you."),
    )

    /**
     * The surest line from the person's profiles that goes with this note. One they already
     * answered here stays, so it doesn't change under them.
     */
    fun known(note: Note, reading: NoteReading, estimates: Map<String, Estimate>, state: JournalState): Known? {
        if (reading.off) return null
        val tags = tagsOf(reading.tags)
        val named = JournalNotes.named(JournalNotes.body(note.text), state.profile.people).map { it.id }.toSet()
        val roles = state.profile.people.filter { ConnectionWeb.personId(it.name) in named }.map { it.role }.toSet() +
            PersonRole.entries.filter { "role:${it.name.lowercase()}" in named }
        val lines = saying.filter { r -> r.tags.any { it in tags } && (r.with == null || r.with in roles) }.mapNotNull { r ->
            // How they are with this kind of person says more than how they are overall.
            val own = if (r.split) roles.firstNotNullOfOrNull { role -> estimates["${r.dim}.${Lenses.groupKey(role)}"]?.takeIf { it.clues >= Lenses.GROUP_MIN_CLUES } } else null
            val e = own ?: estimates[r.dim] ?: return@mapNotNull null
            if (e.dim.lens in state.profile.lensesOff) return@mapNotNull null
            val text = (if (e.usual <= LEANS_LEFT) r.left else if (e.usual >= LEANS_RIGHT) r.right else null) ?: return@mapNotNull null
            Known(e.dim.id, text, early = e.sure == Sureness.EARLY, said = reading.fits[e.dim.id]?.let { it != Lenses.NO_LEAN })
        }
        return lines.firstOrNull { it.said != null } ?: lines.firstOrNull { !it.early } ?: lines.firstOrNull()
    }

    private const val LEANS_LEFT = 38
    private const val LEANS_RIGHT = 62

    /** Whether a line from a profile fits what happened in the note. It counts as one clue for that spectrum. */
    fun fits(reading: NoteReading, known: Known, estimate: Estimate?, yes: Boolean): NoteReading {
        val usual = estimate?.usual ?: Lenses.NO_LEAN
        val value = when {
            !yes -> Lenses.NO_LEAN
            usual < Lenses.NO_LEAN -> minOf(usual, 25)
            else -> maxOf(usual, 75)
        }
        return reading.copy(fits = reading.fits + (known.dim to value))
    }

    // ---- Beside it: a closer word ----

    /** Words close to the one the person used. [said] is their own word, and [picked] the one they chose. */
    data class Closer(val said: String, val id: String, val words: List<Feeling>, val picked: Feeling?)

    /** The feelings under another one, as [Feelings] names them, to a word with its own explanation. */
    private val under = mapOf("tired" to "Drained", "afraid" to "Anxious", "worried" to "Anxious", "overloaded" to "Overwhelmed", "rejected" to "Hurt", "not mattering" to "Hurt", "alone with it" to "Lonely", "unappreciated" to "Resentful", "bored" to "Flat")

    /** The feeling word that best stands for each feeling the rules find. */
    private val standsFor = mapOf(
        "angry" to "Angry", "anxious" to "Anxious", "sad" to "Sad", "tired" to "Drained", "overwhelmed" to "Overwhelmed", "hurt" to "Hurt",
        "lonely" to "Lonely", "ashamed" to "Ashamed", "calm" to "Calm", "happy" to "Joyful", "loved" to "Close",
    )

    /** Which of the feelings the rules know a feeling word belongs with. */
    fun tagOf(f: Feeling): String = when (f.word) {
        "Angry", "Frustrated", "Irritated", "Resentful" -> "angry"
        "Anxious", "Tense", "Panicky", "Restless", "Jealous" -> "anxious"
        "Overwhelmed" -> "overwhelmed"
        "Sad", "Disappointed" -> "sad"
        "Lonely" -> "lonely"
        "Drained", "Flat", "Numb" -> "tired"
        "Hurt" -> "hurt"
        "Ashamed", "Guilty" -> "ashamed"
        "Calm", "Relaxed", "Peaceful", "Relieved" -> "calm"
        "Safe", "Close" -> "loved"
        else -> "happy"
    }

    /** Where on the feeling grid a feeling the rules found sits. */
    fun quadrantOf(tag: String): Quadrant? = standsFor[tag]?.let(Feelings::find)?.quadrant

    /**
     * The first hard feeling the note names, with up to four words that might say it better: ones
     * often found underneath it, then ones beside it on the feeling grid.
     */
    fun closer(note: Note, reading: NoteReading): Closer? {
        if (reading.off) return null
        val body = JournalNotes.body(note.text)
        val picked = reading.word?.let(Feelings::find)
        // Once a word is picked, the one it replaced is still the one that was written.
        val cue = Tagger.cues(body).firstOrNull { c ->
            c.kind == Tagger.CueKind.FEELING && (c.label in reading.tags.emotions || picked != null) && standsFor[c.label]?.let(Feelings::find)?.pleasant?.let { it < 0 } == true
        } ?: return null
        val said = body.substring(cue.from, cue.to).lowercase()
        val base = Feelings.words.firstOrNull { it.word.equals(said, ignoreCase = true) }
            ?: Feelings.words.firstOrNull { it.pleasant < 0 && said in it.cousins } ?: Feelings.find(standsFor[cue.label]) ?: return null
        val below = base.underneath.mapNotNull { Feelings.find(it) ?: Feelings.find(under[it.lowercase()]) }.take(2)
        val near = Feelings.near(base.energy, base.pleasant, 14).filter { it.pleasant < 0 }
        val words = (below + near).distinct().filter { it != base && !it.word.equals(said, ignoreCase = true) }
            // One the note names already isn't a closer word for this one.
            .filter { it == picked || tagOf(it) == cue.label || tagOf(it) !in reading.tags.emotions }.take(4)
        return Closer(said, cue.label, if (picked != null && picked !in words) (listOf(picked) + words).take(4) else words, picked)
    }

    /** The person's closer word takes the place of the feeling that was read. Picking the same one again puts it back. */
    fun pick(reading: NoteReading, closer: Closer, word: Feeling): NoteReading {
        val was = closer.picked?.let(::tagOf)
        val clean = if (was != null && was != closer.id) reading.copy(added = reading.added - "${JournalNotes.FEELING}:$was") else reading
        if (closer.picked == word) return JournalNotes.setTag(clean.copy(word = null), JournalNotes.FEELING, closer.id, true)
        val tag = tagOf(word)
        val off = if (tag == closer.id) clean else JournalNotes.setTag(clean, JournalNotes.FEELING, closer.id, false)
        return JournalNotes.setTag(off, JournalNotes.FEELING, tag, true).copy(word = word.word)
    }

    // ---- Beside it: when you've finished ----

    private val trapSkill = mapOf("mind-reading" to "thought-check", "catastrophising" to "thought-check", "all-or-nothing" to "thought-check", "should-statements" to "self-compassion-break", "self-blame" to "self-compassion-break")
    internal val feelingSkill = mapOf("angry" to "time-out", "anxious" to "worry-window", "overwhelmed" to "sensory-break", "tired" to "wind-down", "sad" to "one-small-thing", "hurt" to "clear-meaning", "lonely" to "one-small-thing", "ashamed" to "self-compassion-break", "loved" to "appreciation-note", "happy" to "appreciation-note")

    /** One skill that goes with the note. [helped] is how it went before, on average, when they've said. */
    data class Next(val item: LibraryItem, val why: String, val helped: Double?)

    /** Skills they've said helped go first, and ones that didn't are left out. */
    fun next(reading: NoteReading, state: JournalState, library: Map<String, LibraryItem>): Next? {
        if (reading.off) return null
        val t = reading.tags
        val ideas = t.traps.mapNotNull { trapSkill[it]?.let { s -> s to (Tagger.trapLabels[it] ?: it) } } +
            t.themes.filter { it !in everyday && t.tone != Tone.WARM }.mapNotNull { ConnectionWeb.growthPractice[it]?.let { s -> s to (Tagger.themeLabels[it] ?: it) } } +
            t.emotions.mapNotNull { feelingSkill[it]?.let { s -> s to "feeling $it" } } +
            t.themes.filter { it in everyday && t.tone != Tone.WARM }.mapNotNull { ConnectionWeb.growthPractice[it]?.let { s -> s to (Tagger.themeLabels[it] ?: it) } }
        val marks = state.practiceLogs.filter { it.helped != null }.groupBy { it.practiceId }.mapValues { (_, l) -> l.mapNotNull { it.helped }.average() }
        return ideas.distinctBy { it.first }.filter { (id, _) -> id in library && (marks[id] ?: 5.0) > 2.0 }
            .sortedByDescending { (id, _) -> if ((marks[id] ?: 0.0) >= 4.0) 1 else 0 }
            .firstOrNull()?.let { (id, why) -> Next(library.getValue(id), "For $why", marks[id]) }
    }

    // ---- The month ----

    /** One day on the calendar. [area] is how its check-ins felt, and [notes] how many notes are about it. */
    data class Day(val day: Long, val area: Quadrant?, val notes: Int)

    /** The weeks of the month [day] is in, Monday first, with null before the first and after the last. */
    fun month(state: JournalState, notes: List<Note>, day: Long): List<List<Day?>> {
        val first = java.time.LocalDate.ofEpochDay(day).withDayOfMonth(1)
        val checks = state.feelings.groupBy { it.day }
        val written = notes.groupingBy { JournalNotes.dayOf(it) }.eachCount()
        val days = (0 until first.lengthOfMonth()).map { first.toEpochDay() + it }
            .map { d -> Day(d, Feelings.average(checks[d].orEmpty())?.let { Quadrant.of(it.energy, it.pleasant) }, written[d] ?: 0) }
        val cells = List<Day?>(first.dayOfWeek.value - 1) { null } + days
        return cells.chunked(7).map { w -> w + List(7 - w.size) { null } }
    }
}
