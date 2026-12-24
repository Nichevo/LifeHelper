package app.lifehelper.core

import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Bugs found by running the app's screens: answers saved as the wrong statement, wording, and overlapping dots. */
class ScreenReviewTest {
    private val library = Library.parse(File("../app/src/main/assets/library/library.json").takeIf { it.exists() }?.readText() ?: File("app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun answer(id: String, vararg picks: String, state: JournalState = JournalState()) =
        ProfileLogic.answerQuickQuestion(state, byId.getValue(id), picks.toList(), 100)

    private fun texts(s: JournalState) = s.profile.facts.map { it.text }

    @Test fun answersKeepTheMeaningOfTheirQuestion() {
        assertEquals(listOf("Helps you feel settled: quiet"), texts(answer("qq-sensory-2", "Quiet")))
        assertEquals(listOf("How you usually show care: fixing problems"), texts(answer("qq-care-2", "Fixing problems")))
        assertEquals(listOf("Wears you down: noise"), texts(answer("qq-sensory-1", "Noise")))
    }

    @Test fun everyTapQuestionHasItsOwnLeadIn() {
        val missing = library.filter { it.type == ItemType.QUICK_QUESTION && it.title == null }.map { it.id }
        assertEquals(emptyList(), missing)
    }

    @Test fun savedWrongStatementsAreRepairedButEditedOnesAreKept() {
        val s = answer("qq-care-1", "Kind words", state = answer("qq-sensory-2", "Quiet"))
        val facts = s.profile.facts.map {
            if (it.questionId == "qq-sensory-2") it.copy(text = "Wears you down: quiet") else it.copy(text = "My own words", source = FactSource.YOU)
        }
        val fixed = ProfileLogic.refreshFacts(s.copy(profile = s.profile.copy(facts = facts)), byId)
        assertEquals(listOf("Helps you feel settled: quiet", "My own words"), texts(fixed))
        assertEquals(fixed, ProfileLogic.refreshFacts(fixed, byId))
    }

    @Test fun refreshingLeavesSpectrumAndGridAnswersAsSaved() {
        var s = JournalState()
        library.filter { it.format == Format.SPECTRUM }.take(20).forEach { s = ProfileLogic.answerSpectrum(s, it, 30, 5, 70, 100) }
        library.filter { it.format == Format.GRID }.forEach { s = ProfileLogic.answerGrid(s, it, 30, 80, 100) }
        assertEquals(s, ProfileLogic.refreshFacts(s, byId))
    }

    @Test fun preferNotToSayIsNotAFact() {
        assertEquals(emptyList(), texts(answer("qq-family-1", "Prefer not to say")))
    }

    @Test fun capitalsSurviveMidSentence() {
        assertEquals("I forget to eat", Wording.midSentence("I forget to eat"))
        assertEquals("it's vivid, I can picture it", Wording.midSentence("It's vivid, I can picture it"))
        assertEquals("TV or podcast", Wording.midSentence("TV or podcast"))
        assertEquals("a call", Wording.midSentence("A call"))
    }

    @Test fun onlyNeedsGoOnTheWebAsNeeds() {
        assertTrue(ConnectionWeb.needQuestions.all { it in byId })
        var s = answer("qq-recharge-4", "Under 30 minutes")
        s = answer("qq-care-2", "Fixing problems", state = s)
        s = answer("qq-recharge-1", "Quiet time alone", state = s)
        val needs = ConnectionWeb.build(s, byId, 100).nodes.filter { it.kind == ConnectionWeb.Kind.NEED }.map { it.label }
        assertEquals(listOf("Quiet time alone"), needs)
    }

    private fun toned(tone: Tone, day: Long) = (1..4).map {
        Entry(id = "$tone$it", promptId = "p", day = day, createdAt = it.toLong(), mood = 3, stress = 3, personName = "Friend A", personRole = PersonRole.FRIEND, tags = EntryTags(tone = tone))
    }

    @Test fun aNewToneReplacesTheOldOne() {
        val warm = Patterns.apply(JournalState(entries = toned(Tone.WARM, 100)), byId, 100)
        assertTrue(texts(warm).any { "mostly warm" in it })
        val tense = Patterns.apply(warm.copy(entries = toned(Tone.TENSE, 200)), byId, 200)
        assertTrue(texts(tense).any { "mostly tense" in it })
        assertFalse(texts(tense).any { "mostly warm" in it })
    }

    @Test fun aPatternSeenOnlyLatelyIsNotCalledSteady() {
        val s = Patterns.apply(JournalState(entries = toned(Tone.WARM, 100)), byId, 100)
        assertEquals(Patterns.Trend.NEW, Patterns.living(s, byId, 107).first { "mostly warm" in it.fact.text }.trend)
    }

    @Test fun dotsAreMovedApartOnlyWhenTheyOverlap() {
        val at = listOf(5.0 to 5.0, 5.0 to 5.0, 5.2 to 5.1, 10.0 to 10.0, 10.0 to 10.0, 1.0 to 9.0)
        val out = WorryMap.spread(at, 0.8)
        for (i in out.indices) for (j in i + 1 until out.size) {
            assertTrue(hypot(out[i].first - out[j].first, out[i].second - out[j].second) > 0.75, "$i $j $out")
        }
        assertEquals(1.0 to 9.0, out.last())
        assertTrue(out.all { it.first in 0.0..10.0 && it.second in 0.0..10.0 })
    }
}
