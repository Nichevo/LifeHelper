package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalProfileTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun entry(id: String, day: Long, prompt: String, landed: Boolean? = null) =
        Entry(id = id, day = day, createdAt = day * 1000, promptId = prompt, mood = 3, stress = 3, landed = landed)

    @Test fun stateRoundTripsThroughJson() {
        var s = JournalState()
        s = Journal.addEntry(s, entry("e1", 10, "bids-001", landed = true).copy(text = "hello", tags = EntryTags(themes = listOf("x"))))
        s = Journal.logPractice(s, PracticeLog("arrival-pause", 10, 10_000, helped = 4))
        s = ProfileLogic.addPerson(s, Person("p1", "Partner", PersonRole.PARTNER))
        assertEquals(s, Journal.decode(Journal.encode(s)))
    }

    @Test fun answeringMarksPromptShown() {
        val s = Journal.addEntry(JournalState(), entry("e1", 10, "bids-001"))
        assertEquals(10L, s.shown["bids-001"])
        assertEquals(1, Journal.entriesForDay(s, 10).size)
    }

    @Test fun approachFeedbackNeedsTwoMissesBeforeDemoting() {
        var s = JournalState()
        s = Journal.addEntry(s, entry("a", 1, "bids-001", landed = true))
        s = Journal.addEntry(s, entry("b", 2, "cbt-001", landed = false))
        var (landed, missed) = Journal.approachFeedback(s, byId)
        assertEquals(setOf("gottman"), landed)
        assertTrue(missed.isEmpty())
        s = Journal.addEntry(s, entry("c", 3, "cbt-001", landed = false))
        missed = Journal.approachFeedback(s, byId).second
        assertEquals(setOf("cbt"), missed)
    }

    @Test fun quickQuestionOncePerDayAndSpreadsAcrossAreas() {
        var s = JournalState()
        val q1 = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        s = ProfileLogic.answerQuickQuestion(s, q1, listOf(q1.choices.first()), 5)
        assertNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        val q2 = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 6))
        assertTrue(q2.area != q1.area)
        val fact = s.profile.facts.single()
        assertEquals(FactStatus.CONFIRMED, fact.status)
        assertEquals(q1.area, fact.area)
    }

    @Test fun skippingCountsAsDoneForToday() {
        var s = JournalState()
        val q = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        s = ProfileLogic.skipQuickQuestion(s, q, 5)
        assertNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        assertTrue(s.profile.answers.isEmpty())
    }

    @Test fun removedFactsAreHidden() {
        var s = JournalState()
        val q = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        s = ProfileLogic.answerQuickQuestion(s, q, listOf(q.choices.first()), 5)
        s = ProfileLogic.setFactStatus(s, s.profile.facts.single().id, FactStatus.REMOVED)
        assertTrue(s.profile.activeFacts().isEmpty())
    }

    @Test fun focusFeedsMatchContext() {
        val s = ProfileLogic.setFocus(JournalState(), setOf(FocusArea.CLOSENESS))
        val ctx = Journal.matchContext(s, library, today = 5, stress = 2, personRole = null)
        assertTrue("connection" in ctx.focusThemes)
        assertFalse("work-stress" in ctx.focusThemes)
    }

    @Test fun reflectionsUseLiteralLanguageAndOneQuestion() {
        val text = Reflections.forEntry(byId.getValue("bids-001"), "I missed it", "")
        assertTrue(text.startsWith("You picked"))
        assertEquals(1, text.count { it == '?' })
    }

    @Test fun crisisLinesFallBackWhenCountryUnknown() {
        assertTrue(CrisisLines.forCountry("NZ").any { it.phone == "1737" })
        assertTrue(CrisisLines.forCountry("ZZ").isNotEmpty())
    }
}
