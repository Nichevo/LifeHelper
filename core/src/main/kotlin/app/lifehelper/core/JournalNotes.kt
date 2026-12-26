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

    /** A link the person can add or skip. [excerpt] is what the note says about them, shown on the PC only. */
    data class Suggestion(val link: JournalLink, val excerpt: String) {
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

    /** Who a note is about, as (key, name, role), and the sentences about each. */
    private fun mentions(body: String, people: List<Person>): Map<Triple<String, String?, PersonRole?>, List<Int>> {
        val lines = sentences(body)
        val out = linkedMapOf<Triple<String, String?, PersonRole?>, MutableList<Int>>()
        val named = people.filter { it.role != PersonRole.SELF && it.name.isNotBlank() }
        named.forEach { p ->
            val cue = words(p.name.trim())
            lines.forEachIndexed { i, (_, s) -> if (cue.containsMatchIn(s)) out.getOrPut(Triple("p:${p.name.lowercase()}", p.name, p.role)) { mutableListOf() } += i }
        }
        roleWords.forEach { (role, cues) ->
            val only = named.filter { it.role == role }.singleOrNull()
            val key = if (only != null) Triple("p:${only.name.lowercase()}", only.name, role) else Triple("r:${role.name.lowercase()}", null, role)
            val regexes = cues.map(::words)
            lines.forEachIndexed { i, (_, s) -> if (regexes.any { it.containsMatchIn(s) }) out.getOrPut(key) { mutableListOf() } += i }
        }
        return out.mapValues { (_, v) -> v.distinct().sorted() }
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
                mentions(body, state.profile.people).mapNotNull { (who, at) ->
                    val id = linkId(note.path, who.first)
                    if (id in decided) return@mapNotNull null
                    // The sentence that names them and the one after it in the same paragraph, which often says how it went.
                    val excerpt = at.flatMap { i -> listOf(i, i + 1).filter { it < lines.size && lines[it].first == lines[i].first } }
                        .distinct().sorted().joinToString(" ") { lines[it].second }.let {
                        if (it.length <= EXCERPT_MAX) it else it.take(EXCERPT_MAX) + "…"
                    }
                    val (themes, tone) = Tagger.read(excerpt)
                    Suggestion(JournalLink(id, day, who.second, who.third, themes, tone, approved = true, noteTitle = note.title), excerpt)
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

    fun add(state: JournalState, link: JournalLink): JournalState =
        state.copy(journalLinks = state.journalLinks.filterNot { it.id == link.id } + link.copy(approved = true))

    /**
     * Skipped, or taken back out of the web: only the id and day are kept, so the same link
     * isn't offered again.
     */
    fun skip(state: JournalState, link: JournalLink): JournalState =
        state.copy(journalLinks = state.journalLinks.filterNot { it.id == link.id } + JournalLink(link.id, link.day, approved = false))
}
