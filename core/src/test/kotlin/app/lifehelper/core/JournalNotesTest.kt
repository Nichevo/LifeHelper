package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalNotesTest {
    private val today = LocalDate.parse("2026-12-21").toEpochDay()
    private fun day(s: String) = LocalDate.parse(s).toEpochDay()

    private val partner = Person("1", "Partner", PersonRole.PARTNER)
    private val friend = Person("2", "Friend A", PersonRole.FRIEND)
    private val state = JournalState(profile = Profile(people = listOf(partner, friend)))

    private val daily = JournalNotes.Note(
        "Daily/2026-12-20.md",
        """
        ---
        tags: daily
        ---
        # Morning
        Had an argument with [[Partner]] about the dishes. I felt hurt and ignored.
        Later met [[People/Friend A|Friend A]] for coffee, laughed a lot and felt calm.
        Work was busy.
        ```
        Partner code block should not count
        ```
        """.trimIndent(),
        modifiedDay = day("2026-12-21"),
    )

    @Test fun aLinkFindsItsWordsInTheNoteAgain() {
        val links = JournalNotes.suggest(listOf(daily), state, today).map { it.link }
        val said = JournalNotes.excerpts(listOf(daily), links, state.profile.people)
        val partners = links.single { it.personName == "Partner" }
        assertEquals("Had an argument with Partner about the dishes. I felt hurt and ignored.", said.getValue(partners.id).second)
        assertEquals(daily, said.getValue(partners.id).first)
        assertTrue(JournalNotes.excerpts(emptyList(), links, state.profile.people).isEmpty())
    }

    @Test fun aNoteIsAboutTheDayInItsNameThenItsFrontMatterThenWhenItChanged() {
        assertEquals(day("2026-12-20"), JournalNotes.dayOf(daily))
        assertEquals(day("2026-11-03"), JournalNotes.dayOf(JournalNotes.Note("Thoughts.md", "---\ndate: 2026-11-03\n---\nText", 5)))
        assertEquals(day("2026-10-01"), JournalNotes.dayOf(JournalNotes.Note("2026/2026-10-01 walk.md", "x", 5)))
        assertEquals(5, JournalNotes.dayOf(JournalNotes.Note("Thoughts.md", "No date here", 5)))
    }

    @Test fun theBodyHasOnlyTheNotesOwnWords() {
        val body = JournalNotes.body(daily.text)
        assertFalse(body.contains("tags"))
        assertFalse(body.contains("code block"))
        assertFalse(body.contains("[["))
        assertTrue(body.contains("Later met Friend A for coffee"))
        assertTrue(body.contains("Morning"))
        assertFalse(body.contains("#"))
    }

    @Test fun eachPersonANoteNamesGetsOneSuggestionWithWhatItSaysAboutThem() {
        val out = JournalNotes.suggest(listOf(daily), state, today)
        assertEquals(listOf("Partner", "Friend A"), out.map { it.link.personName })
        val p = out[0]
        assertEquals("Had an argument with Partner about the dishes. I felt hurt and ignored.", p.excerpt)
        assertTrue("conflict" in p.link.themes && "feeling-unheard" in p.link.themes, p.link.themes.toString())
        assertEquals(Tone.TENSE, p.link.tone)
        assertEquals(PersonRole.PARTNER, p.link.personRole)
        assertEquals("2026-12-20", p.link.noteTitle)
        assertEquals(day("2026-12-20"), p.link.day)
        val f = out[1]
        // The next line is another paragraph, so "Work was busy" isn't read as about them.
        assertEquals("Later met Friend A for coffee, laughed a lot and felt calm.", f.excerpt)
        assertEquals(listOf("connection"), f.link.themes)
        assertEquals(Tone.WARM, f.link.tone)
        assertNotEquals(p.link.id, f.link.id)
        assertEquals(p.link.id, JournalNotes.suggest(listOf(daily), state, today)[0].link.id, "ids must stay the same between reads")
    }

    @Test fun roleWordsPointAtTheOnlyPersonWithThatRoleOrAtTheGroup() {
        val note = JournalNotes.Note("2026-12-19.md", "My boss moved the deadline again. So frustrated.\n\nMy wife made dinner and I felt loved.", 0)
        val out = JournalNotes.suggest(listOf(note), state, today)
        val work = out.single { it.link.personRole == PersonRole.WORK }
        assertNull(work.link.personName)
        assertTrue("work-stress" in work.link.themes)
        assertEquals(Tone.TENSE, work.link.tone)
        val wife = out.single { it.link.personRole == PersonRole.PARTNER }
        assertEquals("Partner", wife.link.personName)
        assertEquals(Tone.WARM, wife.link.tone)
    }

    @Test fun namingSomeoneAndTheirRoleInOneNoteIsStillOneSuggestion() {
        val note = JournalNotes.Note("2026-12-18.md", "Partner was late. My partner said sorry and we talked.", 0)
        assertEquals(1, JournalNotes.suggest(listOf(note), state, today).size)
    }

    @Test fun onlyNotesInsideTheWindowAndNotYetDecided() {
        val old = daily.copy(path = "Daily/2026-09-01.md")
        val out = JournalNotes.suggest(listOf(old, daily), state, today)
        assertEquals(2, out.size)
        assertTrue(out.all { it.link.day == day("2026-12-20") })
        assertEquals(4, JournalNotes.suggest(listOf(old, daily), state, today, days = 365).size)

        val added = JournalNotes.add(state, out[0].link)
        val skipped = JournalNotes.skip(added, out[1].link)
        assertTrue(JournalNotes.suggest(listOf(daily), skipped, today).isEmpty())
        val kept = skipped.journalLinks.single { !it.approved }
        assertEquals(JournalLink(out[1].link.id, out[1].link.day, approved = false), kept)
    }

    @Test fun addedLinksFeedTheWebAndSkippedOnesDont() {
        val out = JournalNotes.suggest(listOf(daily), state, today)
        val s = JournalNotes.skip(JournalNotes.add(state, out[0].link), out[1].link)
        val signals = ConnectionWeb.signals(s, emptyMap()).filter { it.source == ConnectionWeb.Source.NOTE }
        assertEquals(1, signals.size)
        assertEquals("Partner", signals[0].who?.label)
        assertEquals(Tone.TENSE, signals[0].tone)
        val web = ConnectionWeb.build(s, emptyMap(), today)
        assertEquals("From 1 Obsidian note in the last 30 days.", web.basis)
        assertTrue(web.edges.any { it.to == ConnectionWeb.personId("Partner") || it.from == ConnectionWeb.personId("Partner") })
    }

    @Test fun linkedNamesTheAppDoesntKnowAreOfferedAsPeople() {
        val notes = listOf(
            JournalNotes.Note("2026-12-10.md", "Saw [[Friend B]] and [[Partner]]. Thought about [[anxiety]]. See [[2026-12-09]].", 0),
            JournalNotes.Note("2026-12-12.md", "[[Friend B]] again, and [[Coach]].", 0),
            JournalNotes.Note("2026-12-13.md", "[[Coach]] called.", 0),
            JournalNotes.Note("2026-12-14.md", "[[Once Only]]", 0),
        )
        assertEquals(listOf("Coach" to 2, "Friend B" to 2), JournalNotes.newNames(notes, state, today))
        assertEquals(listOf("Friend B" to 2), JournalNotes.newNames(notes, state, today, ignore = setOf("coach")))
    }

    @Test fun theModelsReadingWinsWhereItHasOne() {
        val s = JournalNotes.suggest(listOf(daily), state, today)[1]
        val refined = JournalNotes.withModel(s, """{"emotions":["calm"],"themes":["connection","energy","made-up"],"traps":[],"tone":"mixed"}""")
        assertEquals(listOf("connection", "energy"), refined.link.themes)
        assertEquals(Tone.MIXED, refined.link.tone)
        assertTrue(refined.link.byModel)
        assertEquals(s, JournalNotes.withModel(s, "not json"))
        assertTrue(JournalNotes.modelPrompt(s).contains("Friend A for coffee"))
    }

    @Test fun linksAddedOnEachDeviceAreBothKeptBySync() {
        val out = JournalNotes.suggest(listOf(daily), state, today)
        val pc = JournalNotes.add(state, out[0].link)
        val pcLater = JournalNotes.add(pc, out[1].link)
        val phone = JournalNotes.skip(pc, out[0].link) // taken back out on the phone
        val merged = Sync.merge(Sync.Snapshot("phone", 3, phone), pc, Sync.Snapshot("pc", 2, pcLater)).state
        assertEquals(2, merged.journalLinks.size)
        assertFalse(merged.journalLinks.single { it.id == out[0].link.id }.approved)
        assertTrue(merged.journalLinks.single { it.id == out[1].link.id }.approved)
    }

    @Test fun clearLinksAreAddedForThePersonAndUnsureOnesAreAsked() {
        val note = JournalNotes.Note(
            "2026-12-17.md",
            "Partner and I laughed at dinner and I felt close.\n\nMy friend called and I felt hurt.\n\nMy boss was harsh and I felt stressed.",
            0,
        )
        val out = JournalNotes.suggest(listOf(note), state, today)
        // Named as saved: clear. "My boss" goes to the work group: clear about who.
        assertTrue(out.single { it.link.personName == "Partner" }.sure)
        assertTrue(out.single { it.link.personRole == PersonRole.WORK }.sure)
        // "My friend" with one friend saved may be someone else.
        val friendLink = out.single { it.link.personName == "Friend A" }
        assertFalse(friendLink.sure)
        assertTrue(friendLink.unsureWhy!!.contains("only friend"), friendLink.unsureWhy)

        val (added, links) = JournalNotes.autoAdd(state, out)
        assertEquals(2, links.size)
        assertTrue(added.journalLinks.all { it.approved && it.auto })
        assertEquals(listOf("Friend A"), JournalNotes.suggest(listOf(note), added, today).map { it.link.personName })

        // Taking out what was added for them leaves links they added themselves.
        val mine = JournalNotes.add(added, friendLink.link)
        val back = JournalNotes.takeOutAuto(mine)
        assertEquals(listOf(friendLink.link.id), back.journalLinks.filter { it.approved }.map { it.id })
        assertTrue(JournalNotes.suggest(listOf(note), back, today).isEmpty(), "taken out links aren't offered again")
        val one = JournalNotes.takeOutAuto(mine, setOf(links[0].id))
        assertEquals(2, one.journalLinks.count { it.approved })
    }

    @Test fun namesThatAreEverydayWordsOrNotWrittenAsSavedAreAsked() {
        val people = JournalState(profile = Profile(people = listOf(Person("1", "Will", PersonRole.FRIEND), Person("2", "Friend C", PersonRole.FRIEND))))
        val n1 = JournalNotes.Note("2026-12-16.md", "I will try harder and I felt hopeful.", 0)
        val will = JournalNotes.suggest(listOf(n1), people, today).single()
        assertFalse(will.sure)
        assertTrue(will.unsureWhy!!.contains("everyday word"))
        val n2 = JournalNotes.Note("2026-12-15.md", "friend c was kind and I felt grateful.", 0)
        val lower = JournalNotes.suggest(listOf(n2), people, today).single()
        assertFalse(lower.sure)
        val n3 = JournalNotes.Note("2026-12-14.md", "Friend C was kind and I felt grateful.", 0)
        assertTrue(JournalNotes.suggest(listOf(n3), people, today).single().sure)
    }

    @Test fun manyLinksCanBeAddedOrSkippedAtOnce() {
        val out = JournalNotes.suggest(listOf(daily), state, today)
        val all = JournalNotes.addAll(state, out.map { it.link })
        assertEquals(2, all.journalLinks.count { it.approved && !it.auto })
        val none = JournalNotes.skipAll(all, out.map { it.link })
        assertTrue(none.journalLinks.none { it.approved })
        assertTrue(none.journalLinks.all { it.personName == null })
    }
}
