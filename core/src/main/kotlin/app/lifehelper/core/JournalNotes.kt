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
 * Reads journal notes (Markdown, as Obsidian keeps them) for the people they mention and
 * suggests links for the connection web. Everything here is rules; the PC can refine a
 * suggestion's themes and tone with its model.
 */
object JournalNotes {
    /** One note: its path inside the vault (with / between folders), its text, and the day it was last changed. */
    data class Note(val path: String, val text: String, val modifiedDay: Long) {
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
    fun dayOf(note: Note): Long {
        fun parse(m: MatchResult?): Long? = m?.let { runCatching { LocalDate.parse(it.groupValues[0].takeLast(10)).toEpochDay() }.getOrNull() }
        return parse(datePattern.find(note.title))
            ?: frontMatter(note.text)?.let { parse(frontDate.find(it)?.let { m -> datePattern.find(m.value) }) }
            ?: parse(datePattern.find(note.path))
            ?: note.modifiedDay
    }

    private fun frontMatter(text: String): String? {
        if (!text.startsWith("---")) return null
        val end = text.indexOf("\n---", 3)
        return if (end < 0) null else text.substring(3, end)
    }

    private val wikiLink = Regex("!?\\[\\[([^\\]|#]+)(?:#[^\\]|]*)?(?:\\|([^\\]]+))?]]")
    private val mdLink = Regex("\\[([^\\]]+)]\\([^)]*\\)")

    /** The note's own words: no front matter, code, comments or link syntax. */
    fun body(text: String): String {
        var t = text.replace("\r\n", "\n")
        frontMatter(t)?.let { t = t.substring(it.length + 3).removePrefix("\n---").trimStart('-') }
        t = t.replace(Regex("```.*?```", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("%%.*?%%", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
        t = wikiLink.replace(t) { m -> m.groupValues[2].ifBlank { m.groupValues[1].substringAfterLast('/') } }
        t = mdLink.replace(t) { it.groupValues[1] }
        return t.replace(Regex("(?m)^\\s*(#+|[-*+]|\\d+\\.)\\s+(\\[[ xX]]\\s+)?"), "").replace(Regex("[*_`>]"), "")
    }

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

    private fun words(cue: String) = Regex("(?<![\\p{L}'])" + Regex.escape(cue) + "(?![\\p{L}'])", RegexOption.IGNORE_CASE)

    /** Sentences, each with the number of the paragraph (or line) it is in. */
    private fun sentences(text: String): List<Pair<Int, String>> =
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
            val cue = words(name)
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
            val regexes = cues.map(::words)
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

    private fun roleNoun(role: PersonRole) = when (role) {
        PersonRole.FAMILY -> "family member"
        PersonRole.FRIEND -> "friend"
        PersonRole.WORK -> "work person"
        else -> "person"
    }

    /** The same note and person always give the same id, so a link is suggested once. */
    fun linkId(path: String, key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$path|$key".toByteArray())
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private const val EXCERPT_MAX = 700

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
                    val at = found.at.toList()
                    val id = linkId(note.path, who.first)
                    if (id in decided) return@mapNotNull null
                    // The sentence that names them and the one after it in the same paragraph, which often says how it went.
                    val excerpt = at.flatMap { i -> listOf(i, i + 1).filter { it < lines.size && lines[it].first == lines[i].first } }
                        .distinct().sorted().joinToString(" ") { lines[it].second }.let {
                        if (it.length <= EXCERPT_MAX) it else it.take(EXCERPT_MAX) + "…"
                    }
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
}
