package app.lifehelper.core

import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.serialization.Serializable

/**
 * A link from a note in the person's own journal (an Obsidian vault on the PC) to someone in
 * their life, with the themes and tone of what the note says about them. Only links the person
 * added count; skipped ones are kept, without details, so they aren't suggested again. The
 * note's text is never saved, only its title.
 */
@Serializable
data class JournalLink(
    val id: String,
    val day: Long,
    val personName: String? = null,
    val personRole: PersonRole? = null,
    val themes: List<String> = emptyList(),
    val tone: Tone? = null,
    val approved: Boolean = true,
    val noteTitle: String? = null,
    val byModel: Boolean = false,
    /** Added by the app because the link was clear, not by the person. Easy to find and take out. */
    val auto: Boolean = false,
)

/**
 * What one journal note is about, read on the PC: its topics, feelings, thinking habits and tone,
 * whether or not it mentions anyone. Notes about how the person is handling things count as much as
 * notes about other people. The note's text is never saved, only its title and a short fingerprint
 * of it, so a note that changes is read again. A note the person takes out keeps only its id and
 * day, with [off] set, so it isn't read again.
 *
 * [added] and [removed] are the person's own corrections, as "emotion:tired", "theme:energy" or
 * "trap:mind-reading". They hold when the note is read again.
 */
@Serializable
data class NoteReading(
    val id: String,
    val day: Long,
    val noteTitle: String? = null,
    val tags: EntryTags = EntryTags(),
    /** Changes when the note's words change. */
    val stamp: String? = null,
    val off: Boolean = false,
    val added: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    /** A closer word for the feeling in the note, picked by the person from [Feelings.words]. */
    val word: String? = null,
    /** Lines from their profiles the person said fit this note, or didn't: the spectrum's id to where it puts them, 0 to 100. */
    val fits: Map<String, Int> = emptyMap(),
) {
    /** True when the person has said something about this reading themselves. */
    val theirs: Boolean get() = added.isNotEmpty() || removed.isNotEmpty() || word != null || fits.isNotEmpty()
}

/**
 * Reads journal notes (Markdown, as Obsidian keeps them) for the people they mention and
 * suggests links for the connection web. Everything here is rules; the PC can refine a
 * suggestion's themes and tone with its model.
 */
object JournalNotes {
    /**
     * One note: its path inside the vault (with / between folders), its text, and the day it was
     * last changed. [savedAt] is the moment it was, in milliseconds, or 0 when that isn't known.
     */
    data class Note(val path: String, val text: String, val modifiedDay: Long, val savedAt: Long = 0) {
        val title: String get() = path.substringAfterLast('/').removeSuffix(".md")
    }

    /**
     * A link the person can add or skip. [excerpt] is what the note says about them, shown on the
     * PC only. [sure] is true when it is clear who the note means, so the link can be added
     * without asking; otherwise [unsureWhy] says what isn't clear.
     */
    data class Suggestion(val link: JournalLink, val excerpt: String, val sure: Boolean = false, val unsureWhy: String? = null) {
        /** True when the rules found neither a theme nor a tone. */
        val empty: Boolean get() = link.themes.isEmpty() && link.tone == null
    }

    /** Days back that notes are read from, unless the person picks another. */
    const val DEFAULT_DAYS = 60

    private val datePattern = Regex("(\\d{4})-(\\d{2})-(\\d{2})")
    private val frontDate = Regex("^(?:date|created|day):\\s*\"?(\\d{4}-\\d{2}-\\d{2})", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** The day a note is about: a date in its name, else one in its front matter, else when it last changed. */
    fun dayOf(note: Note): Long = datedDay(note) ?: note.modifiedDay

    /** The date a note carries in its name, front matter or folder, as journal notes do. Null when it has none. */
    fun datedDay(note: Note): Long? {
        fun parse(m: MatchResult?): Long? = m?.let { runCatching { LocalDate.parse(it.groupValues[0].takeLast(10)).toEpochDay() }.getOrNull() }
        return parse(datePattern.find(note.title))
            ?: frontMatter(note.text)?.let { parse(frontDate.find(it)?.let { m -> datePattern.find(m.value) }) }
            ?: parse(datePattern.find(note.path))
    }

    /**
     * The newest journal note with something in it. Notes that carry a date come first, so a
     * shopping list edited today doesn't stand in for the journal.
     */
    fun latest(notes: List<Note>, today: Long): Note? {
        val written = notes.filter { dayOf(it) <= today && peek(it).isNotEmpty() }
        return written.filter { datedDay(it) != null }.maxWithOrNull(compareBy({ dayOf(it) }, { it.modifiedDay }, { it.savedAt }))
            ?: written.maxWithOrNull(compareBy({ it.modifiedDay }, { it.savedAt }))
    }

    private val heading = Regex("(?m)^ {0,3}#{1,6}[ \\t].*$")

    /** The first lines of a note without its headings, cut at a whole word. */
    fun peek(note: Note, max: Int = 220): String {
        val t = body(heading.replace(note.text, "")).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return if (t.length <= max) t else t.take(max).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…"
    }

    internal fun frontMatter(text: String): String? {
        if (!text.startsWith("---")) return null
        val end = text.indexOf("\n---", 3)
        return if (end < 0) null else text.substring(3, end)
    }

    private val wikiLink = Regex("!?\\[\\[([^\\]|#]+)(?:#[^\\]|]*)?(?:\\|([^\\]]+))?]]")
    private val mdLink = Regex("\\[([^\\]]+)]\\([^)]*\\)")

    /** The note without its front matter, code, comments and link syntax, with its headings and lists still marked. */
    internal fun words(text: String, embeds: Boolean = true): String {
        var t = text.replace("\r\n", "\n")
        frontMatter(t)?.let { t = t.substring(it.length + 3).removePrefix("\n---").trimStart('-') }
        t = t.replace(Regex("```.*?```", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("%%.*?%%", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
        if (!embeds) t = t.replace(Regex("!\\[\\[[^\\]]*]]|!\\[[^\\]]*]\\([^)]*\\)"), "")
        t = wikiLink.replace(t) { m -> m.groupValues[2].ifBlank { m.groupValues[1].substringAfterLast('/') } }
        return mdLink.replace(t) { it.groupValues[1] }
    }

    /** The note's own words: no front matter, code, comments or link syntax. */
    fun body(text: String): String =
        words(text).replace(Regex("(?m)^\\s*(#+|[-*+]|\\d+\\.)\\s+(\\[[ xX]]\\s+)?"), "").replace(Regex("[*_`>]"), "")

    /** Names in [[links]], for spotting people the app doesn't know yet. */
    fun linkTargets(text: String): List<String> =
        wikiLink.findAll(text).map { it.groupValues[1].substringAfterLast('/').trim() }.toList()

    /** Words that point at someone by role. "Partner" means the one saved partner, when there is one. */
    private val roleWords: Map<PersonRole, List<String>> = mapOf(
        PersonRole.PARTNER to listOf("my partner", "my wife", "my husband", "my girlfriend", "my boyfriend", "my fiancée", "my fiance", "my fiancé"),
        PersonRole.FAMILY to listOf(
            "my mum", "my mom", "my dad", "my mother", "my father", "my parents", "my sister", "my brother",
            "my son", "my daughter", "my kids", "my family", "my nan", "my grandma", "my grandad", "my grandpa",
        ),
        PersonRole.FRIEND to listOf("my friend", "my friends", "a friend", "my mate", "my mates"),
        PersonRole.WORK to listOf("my boss", "my manager", "my coworker", "my co-worker", "my colleague", "my colleagues", "my team", "a colleague", "a coworker"),
    )

    private fun cue(cue: String) = Regex("(?<![\\p{L}'])" + Regex.escape(cue) + "(?![\\p{L}'])", RegexOption.IGNORE_CASE)

    /** Sentences, each with the number of the paragraph (or line) it is in. */
    internal fun sentences(text: String): List<Pair<Int, String>> =
        text.split(Regex("\\n+")).flatMapIndexed { p, para ->
            para.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }.map { p to it }
        }

    /**
     * First names that are also everyday words. A note can say "I will" or "in May" without
     * meaning anyone, so links found by these names are asked about, not added.
     */
    private val everydayNames = setOf(
        "will", "may", "june", "april", "august", "grace", "joy", "hope", "faith", "mark", "bill", "rose",
        "summer", "autumn", "winter", "dawn", "art", "frank", "jack", "ray", "max", "pat", "sue", "rob",
        "sky", "amber", "ruby", "iris", "holly", "ivy", "lily", "daisy", "violet", "river", "storm", "sunny",
        "honey", "angel", "buddy", "chip", "chase", "drew", "gene", "guy", "miles", "norm", "penny", "wade",
        "cliff", "dean", "grant", "hunter", "lance", "nick", "page", "pierce", "rich", "rocky", "rusty",
        "sandy", "chance", "cash", "carol", "kit", "peg", "crystal", "eve", "fern", "glen", "heath", "melody",
        "misty", "olive", "patience", "pearl", "sage", "scout", "star", "bob", "sam", "jean", "rae", "bo",
    )

    /** Who a note is about, and how it was found. */
    private class Found {
        val at = sortedSetOf<Int>()
        var sure = false
        var why: String? = null
        fun mark(sure: Boolean, why: String?) {
            if (sure) this.sure = true else if (this.why == null) this.why = why
        }
    }

    /** Who a note is about, as (key, name, role), with the sentences about each and whether it is clear. */
    private fun mentions(body: String, people: List<Person>): Map<Triple<String, String?, PersonRole?>, Found> {
        val lines = sentences(body)
        val out = linkedMapOf<Triple<String, String?, PersonRole?>, Found>()
        val named = people.filter { it.role != PersonRole.SELF && it.name.isNotBlank() }
        val sameName = named.groupingBy { it.name.trim().lowercase() }.eachCount().filterValues { it > 1 }.keys
        named.forEach { p ->
            val name = p.name.trim()
            val cue = cue(name)
            val asWritten = Regex("(?<![\\p{L}'])" + Regex.escape(name) + "(?![\\p{L}'])")
            lines.forEachIndexed { i, (_, s) ->
                if (!cue.containsMatchIn(s)) return@forEachIndexed
                val f = out.getOrPut(Triple("p:${name.lowercase()}", p.name, p.role)) { Found() }
                f.at += i
                val first = name.substringBefore(' ').lowercase()
                f.mark(
                    sure = asWritten.containsMatchIn(s) && name.length >= 3 && first !in everydayNames && name.lowercase() !in sameName,
                    why = when {
                        name.lowercase() in sameName -> "More than one person is saved as $name."
                        first in everydayNames || name.length < 3 -> "\u201C$name\u201D is also an everyday word."
                        else -> "Only written as \u201C${cue.find(s)?.value}\u201D, which may not mean them."
                    },
                )
            }
        }
        roleWords.forEach { (role, cues) ->
            val only = named.filter { it.role == role }.singleOrNull()
            val key = if (only != null) Triple("p:${only.name.lowercase()}", only.name, role) else Triple("r:${role.name.lowercase()}", null, role)
            val regexes = cues.map(::cue)
            lines.forEachIndexed { i, (_, s) ->
                if (regexes.none { it.containsMatchIn(s) }) return@forEachIndexed
                val f = out.getOrPut(key) { Found() }
                f.at += i
                // "My wife" can only mean the one partner saved. "My sister" with one family
                // member saved may still be someone else. A link to the whole group is never wrong about who.
                f.mark(
                    sure = only == null || role == PersonRole.PARTNER,
                    why = "Not named. ${only?.name} is the only ${roleNoun(role)} saved, but the note may mean someone else.",
                )
            }
        }
        return out
    }

    /** Someone named in a piece of writing, from [from] up to [to]. [id] is their place on the connection web. */
    data class Named(val id: String, val label: String, val from: Int, val to: Int)

    /** Where a piece of writing clearly names someone saved, or points at one by role ("my partner"). */
    fun named(text: String, people: List<Person>): List<Named> {
        val saved = people.filter { it.role != PersonRole.SELF && it.name.isNotBlank() }
        val byName = saved.filter { p -> p.name.trim().length >= 3 && p.name.trim().substringBefore(' ').lowercase() !in everydayNames }.flatMap { p ->
            Regex("(?<![\\p{L}'])" + Regex.escape(p.name.trim()) + "(?![\\p{L}'])").findAll(text).map { Named(ConnectionWeb.personId(p.name), p.name.trim(), it.range.first, it.range.last + 1) }
        }
        val byRole = roleWords.flatMap { (role, cues) ->
            val only = saved.singleOrNull { it.role == role }?.takeIf { role == PersonRole.PARTNER }
            cues.flatMap { c ->
                cue(c).findAll(text).map {
                    if (only != null) Named(ConnectionWeb.personId(only.name), only.name.trim(), it.range.first, it.range.last + 1)
                    else Named("role:${role.name.lowercase()}", roleNoun(role).replaceFirstChar { ch -> ch.uppercase() }, it.range.first, it.range.last + 1)
                }
            }
        }
        return (byName + byRole).sortedBy { it.from }
    }

    private fun roleNoun(role: PersonRole) = when (role) {
        PersonRole.FAMILY -> "family member"
        PersonRole.FRIEND -> "friend"
        PersonRole.WORK -> "work person"
        PersonRole.PARTNER -> "partner"
        else -> "person"
    }

    /** The same note and person always give the same id, so a link is suggested once. */
    fun linkId(path: String, key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$path|$key".toByteArray())
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private const val EXCERPT_MAX = 700

    /** The sentences that name them and the one after each in the same paragraph, which often says how it went. */
    private fun excerpt(lines: List<Pair<Int, String>>, found: Found): String =
        found.at.flatMap { i -> listOf(i, i + 1).filter { it < lines.size && lines[it].first == lines[i].first } }
            .distinct().sorted().joinToString(" ") { lines[it].second }
            .let { if (it.length <= EXCERPT_MAX) it else it.take(EXCERPT_MAX) + "…" }

    /** What the note behind each link says about that person, by link id. Links whose note isn't in [notes] are left out. */
    fun excerpts(notes: List<Note>, links: List<JournalLink>, people: List<Person>): Map<String, Pair<Note, String>> {
        val wanted = links.map { it.id }.toSet()
        val titles = links.mapNotNull { it.noteTitle }.toSet()
        return notes.filter { it.title in titles }.flatMap { note ->
            val body = body(note.text)
            val lines = sentences(body)
            mentions(body, people).mapNotNull { (who, found) ->
                linkId(note.path, who.first).takeIf { it in wanted }?.let { it to (note to excerpt(lines, found)) }
            }
        }.toMap()
    }

    /**
     * Suggestions from notes about days after [today] minus [days], newest first. Leaves out
     * links already added or skipped.
     */
    fun suggest(notes: List<Note>, state: JournalState, today: Long, days: Int = DEFAULT_DAYS): List<Suggestion> {
        val decided = state.journalLinks.map { it.id }.toSet()
        return notes.mapNotNull { n -> (dayOf(n) to n).takeIf { (d, _) -> d in (today - days + 1)..today } }
            .sortedWith(compareByDescending<Pair<Long, Note>> { it.first }.thenBy { it.second.path })
            .flatMap { (day, note) ->
                val body = body(note.text)
                val lines = sentences(body)
                mentions(body, state.profile.people).mapNotNull { (who, found) ->
                    val id = linkId(note.path, who.first)
                    if (id in decided) return@mapNotNull null
                    val excerpt = excerpt(lines, found)
                    val (themes, tone) = Tagger.read(excerpt)
                    Suggestion(
                        JournalLink(id, day, who.second, who.third, themes, tone, approved = true, noteTitle = note.title),
                        excerpt,
                        sure = found.sure,
                        unsureWhy = if (found.sure) null else found.why,
                    )
                }
            }
    }

    /**
     * Names linked in at least [minNotes] notes that aren't saved people: maybe people the app
     * should know about. Ones that look like dates or are in [ignore] are left out.
     */
    fun newNames(notes: List<Note>, state: JournalState, today: Long, days: Int = DEFAULT_DAYS, ignore: Set<String> = emptySet(), minNotes: Int = 2): List<Pair<String, Int>> {
        val known = state.profile.people.map { it.name.lowercase() }.toSet()
        val name = Regex("^\\p{Lu}[\\p{L}'-]*(?: \\p{Lu}[\\p{L}'-]*){0,2}$")
        return notes.filter { dayOf(it) in (today - days + 1)..today }
            .flatMap { n -> linkTargets(n.text).distinct() }
            .filter { it.matches(name) && it.lowercase() !in known && it.lowercase() !in ignore && !datePattern.containsMatchIn(it) }
            .groupingBy { it }.eachCount()
            .filter { it.value >= minNotes }
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
    }

    /** The model's reading of an excerpt, as the same tags the journal uses. */
    fun modelPrompt(s: Suggestion): String =
        ModelText.tagPrompt("A note from my own journal, the part about ${s.link.personName ?: "my " + s.link.personRole?.name?.lowercase()}", null, s.excerpt)

    /** Model themes and tone win where present; the rules fill gaps. */
    fun withModel(s: Suggestion, raw: String?): Suggestion {
        val tags = ModelText.parseTags(raw) ?: return s
        return s.copy(link = s.link.copy(themes = tags.themes.ifEmpty { s.link.themes }, tone = tags.tone ?: s.link.tone, byModel = true))
    }

    fun add(state: JournalState, link: JournalLink): JournalState = addAll(state, listOf(link))

    /** Adds many links at once, such as every one about the same person. */
    fun addAll(state: JournalState, links: List<JournalLink>): JournalState {
        val ids = links.map { it.id }.toSet()
        return state.copy(journalLinks = state.journalLinks.filterNot { it.id in ids } + links.map { it.copy(approved = true) })
    }

    /** The clear suggestions worth adding: who they are about is clear, and something was read from them. */
    fun clear(suggestions: List<Suggestion>): List<Suggestion> = suggestions.filter { it.sure && !it.empty }

    /** Adds the clear suggestions, marked as added by the app. Returns the new state and what was added. */
    fun autoAdd(state: JournalState, suggestions: List<Suggestion>): Pair<JournalState, List<JournalLink>> {
        val links = clear(suggestions).map { it.link.copy(auto = true) }
        return (if (links.isEmpty()) state else addAll(state, links)) to links
    }

    /**
     * Reads the links the app added again from their notes as they are now, since a note can be
     * added to all day. Ones the person added, and ones the model read, stay as they are.
     */
    fun freshen(state: JournalState, notes: List<Note>): JournalState {
        val mine = state.journalLinks.filter { it.approved && it.auto && !it.byModel }
        if (mine.isEmpty()) return state
        val said = excerpts(notes, mine, state.profile.people)
        val new = mine.mapNotNull { l ->
            val (themes, tone) = Tagger.read(said[l.id]?.second ?: return@mapNotNull null)
            l.copy(themes = themes, tone = tone).takeIf { it != l && (themes.isNotEmpty() || tone != null) }
        }.associateBy { it.id }
        return if (new.isEmpty()) state else state.copy(journalLinks = state.journalLinks.map { new[it.id] ?: it })
    }

    /** Takes out links the app added: those in [ids], or every one when [ids] is null. */
    fun takeOutAuto(state: JournalState, ids: Set<String>? = null): JournalState =
        skipAll(state, state.journalLinks.filter { it.approved && it.auto && (ids == null || it.id in ids) })

    /**
     * Skipped, or taken back out of the web: only the id and day are kept, so the same link
     * isn't offered again.
     */
    fun skip(state: JournalState, link: JournalLink): JournalState = skipAll(state, listOf(link))

    fun skipAll(state: JournalState, links: List<JournalLink>): JournalState {
        val ids = links.map { it.id }.toSet()
        return state.copy(journalLinks = state.journalLinks.filterNot { it.id in ids } + links.map { JournalLink(it.id, it.day, approved = false) })
    }

    // ---- Whole notes: what the person is dealing with --------------------------------------

    /** Notes shorter than this say too little to read anything from. */
    private const val MIN_WORDS = 12
    /** Most topics and feelings kept from one note, the ones that come up in the most paragraphs. */
    private const val MAX_TOPICS = 4
    /** Longest piece of a note the AI reads at once. A longer note is read in pieces, a few paragraphs at a time. */
    const val PIECE_CHARS = 1500

    fun readingId(path: String): String = linkId(path, "note")

    fun stampOf(body: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(body.trim().toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    /** Paragraphs, or lines: in a daily note each bullet is often its own thought. */
    private fun paragraphs(body: String): List<String> =
        body.split(Regex("\\n+")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun tagText(text: String, people: List<Person>): EntryTags =
        Tagger.tag(Entry(id = "", day = 0, createdAt = 0, promptId = "", mood = 3, stress = 3, text = text), null, people)

    /** Keeps what comes up in the most paragraphs, so one passing word doesn't make a topic. */
    private fun mostOften(lists: List<List<String>>, max: Int): List<String> =
        lists.flatMap { it.distinct() }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(max).map { it.key }

    /** The rules' reading of a whole note: topics and feelings by paragraph, tone and habits over all of it. */
    fun readBody(body: String, people: List<Person>): EntryTags {
        val paras = paragraphs(body).map { tagText(it, people) }
        val all = tagText(body, people)
        return all.copy(
            themes = mostOften(paras.map { it.themes }, MAX_TOPICS).sorted(),
            emotions = mostOften(paras.map { it.emotions }, MAX_TOPICS),
        )
    }

    /**
     * Readings of notes about days after [today] minus [days] that are new or have changed since
     * they were last read, newest first. Notes the person took out, very short notes and notes
     * nothing could be read from are left out.
     */
    fun readNotes(notes: List<Note>, state: JournalState, today: Long, days: Int = DEFAULT_DAYS): List<NoteReading> {
        val have = state.noteReadings.associateBy { it.id }
        return notes.mapNotNull { n -> (dayOf(n) to n).takeIf { (d, _) -> d in (today - days + 1)..today } }
            .sortedWith(compareByDescending<Pair<Long, Note>> { it.first }.thenBy { it.second.path })
            .mapNotNull { (day, note) ->
                val id = readingId(note.path)
                val old = have[id]
                if (old?.off == true) return@mapNotNull null
                val body = body(note.text)
                val stamp = stampOf(body)
                if (old != null && old.stamp == stamp && old.day == day) return@mapNotNull null
                if (body.split(Regex("\\s+")).count { it.isNotBlank() } < MIN_WORDS) return@mapNotNull null
                val tags = readBody(body, state.profile.people)
                if (tags.themes.isEmpty() && tags.emotions.isEmpty() && tags.traps.isEmpty() && old?.theirs != true) return@mapNotNull null
                corrected((old ?: NoteReading(id, day)).copy(day = day, noteTitle = note.title, tags = tags, stamp = stamp))
            }
    }

    /**
     * How a note reads right now, whether or not that has been saved: the saved reading while the
     * note's words are the same, or else the rules' own.
     */
    fun readingNow(note: Note, state: JournalState): NoteReading {
        val id = readingId(note.path)
        val saved = state.noteReadings.firstOrNull { it.id == id }
        if (saved?.off == true) return saved
        val body = body(note.text)
        val stamp = stampOf(body)
        if (saved != null && saved.stamp == stamp) return saved
        return corrected((saved ?: NoteReading(id, 0)).copy(day = dayOf(note), noteTitle = note.title, tags = readBody(body, state.profile.people), stamp = stamp))
    }

    /** The person's own corrections, put over whatever was read from the note. */
    private fun corrected(r: NoteReading): NoteReading {
        if (r.added.isEmpty() && r.removed.isEmpty()) return r
        fun fix(kind: String, read: List<String>) = (read + r.added.filter { it.startsWith("$kind:") }.map { it.substringAfter(':') }).distinct().filter { "$kind:$it" !in r.removed }
        val emotions = fix(FEELING, r.tags.emotions)
        val tone = if (emotions == r.tags.emotions) r.tags.tone else Tagger.toneOf(emotions, Entry(id = "", day = 0, createdAt = 0, promptId = "", mood = 3, stress = 3))
        return r.copy(tags = r.tags.copy(emotions = emotions, themes = fix(TOPIC, r.tags.themes), traps = fix(HABIT, r.tags.traps), tone = tone, confirmed = true))
    }

    const val FEELING = "emotion"
    const val TOPIC = "theme"
    const val HABIT = "trap"

    /** Saves what the person says about a note: [reading] is how it reads now, and [change] their correction. */
    fun correct(state: JournalState, reading: NoteReading, change: (NoteReading) -> NoteReading): JournalState {
        val new = change(reading)
        // One they added and then thought better of goes again.
        val gone = reading.added - new.added.toSet()
        fun left(kind: String, tags: List<String>) = tags.filter { "$kind:$it" !in gone }
        val tags = new.tags.copy(emotions = left(FEELING, new.tags.emotions), themes = left(TOPIC, new.tags.themes), traps = left(HABIT, new.tags.traps))
        return saveReadings(state, listOf(corrected(new.copy(tags = tags))))
    }

    /** One thing the note is, or isn't, about: [kind] is [FEELING], [TOPIC] or [HABIT]. */
    fun setTag(reading: NoteReading, kind: String, label: String, on: Boolean): NoteReading {
        val tag = "$kind:$label"
        val read = label in when (kind) { FEELING -> reading.tags.emotions; TOPIC -> reading.tags.themes; else -> reading.tags.traps }
        return if (on) reading.copy(added = if (read || tag in reading.added) reading.added else reading.added + tag, removed = reading.removed - tag) else reading.copy(added = reading.added - tag, removed = (reading.removed - tag) + tag)
    }

    /** Saves new and changed readings in place of the old ones. */
    fun saveReadings(state: JournalState, readings: List<NoteReading>): JournalState {
        if (readings.isEmpty()) return state
        val ids = readings.map { it.id }.toSet()
        return state.copy(noteReadings = state.noteReadings.filterNot { it.id in ids } + readings)
    }

    /** Takes a note out of everything it fed. Only its id and day are kept, so it isn't read again. */
    fun takeOutReading(state: JournalState, id: String): JournalState =
        state.copy(noteReadings = state.noteReadings.map { if (it.id == id) NoteReading(it.id, it.day, off = true) else it })

    /** Puts one note that was taken out back, to be read again. */
    fun restoreReading(state: JournalState, id: String): JournalState =
        state.copy(noteReadings = state.noteReadings.filterNot { it.id == id && it.off })

    /** Leaves a note out before anything was saved about it. */
    fun leaveOut(state: JournalState, reading: NoteReading): JournalState = saveReadings(state, listOf(NoteReading(reading.id, reading.day, off = true)))

    /** Puts every note that was taken out back, to be read again. */
    fun restoreReadings(state: JournalState): JournalState =
        state.copy(noteReadings = state.noteReadings.filterNot { it.off })

    /** Readings in use for days in [range]. */
    fun readingsIn(state: JournalState, range: LongRange): List<NoteReading> =
        state.noteReadings.filter { !it.off && it.day in range }

    /** A note's text in pieces of at most [PIECE_CHARS], split between paragraphs where it can be. */
    fun pieces(body: String, max: Int = PIECE_CHARS): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        paragraphs(body).flatMap { p -> if (p.length <= max) listOf(p) else p.chunked(max) }.forEach { p ->
            if (cur.isNotEmpty() && cur.length + p.length + 1 > max) { out += cur.toString(); cur.clear() }
            if (cur.isNotEmpty()) cur.append("\n")
            cur.append(p)
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /** What the AI is asked about one piece of a note. */
    fun notePrompt(piece: String): String =
        ModelText.tagPrompt("A note from my own journal, about what I'm dealing with or thinking about", null, piece)

    /**
     * The AI's reading of each piece of a note, put together. Where it read nothing usable, the
     * rules' reading stays. People always come from the rules.
     */
    fun withModel(r: NoteReading, raws: List<String?>): NoteReading {
        val parsed = raws.mapNotNull { ModelText.parseTags(it) }
        if (parsed.isEmpty()) return r
        val tone = parsed.mapNotNull { it.tone }.distinct().let { if (it.size > 1) Tone.MIXED else it.firstOrNull() }
        val model = EntryTags(
            emotions = mostOften(parsed.map { it.emotions }, MAX_TOPICS),
            themes = mostOften(parsed.map { it.themes }, MAX_TOPICS).sorted(),
            traps = parsed.flatMap { it.traps }.distinct(),
            tone = tone,
            byModel = true,
        )
        return corrected(r.copy(tags = ModelText.mergeTags(r.tags, model, emptyList())))
    }
}
