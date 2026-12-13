package app.lifehelper.core

import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeelingsTest {
    private var n = 0
    private fun check(day: Long, minute: Int, energy: Int, pleasant: Int, word: String? = null, tags: List<String> = emptyList(), body: List<String> = emptyList()) =
        FeelingCheck("c${n++}", day, minute, day * 100_000 + minute, energy, pleasant, word = word, tags = tags, body = body)

    @Test fun quadrantsMoodAndStressFollowTheGrid() {
        val woundUp = check(1, 600, 100, -100)
        val settled = check(1, 600, -100, 100)
        assertEquals(Quadrant.WOUND_UP, woundUp.quadrant)
        assertEquals(Quadrant.SETTLED, settled.quadrant)
        assertEquals(Quadrant.LIT_UP, check(1, 600, 30, 30).quadrant)
        assertEquals(Quadrant.LOW, check(1, 600, -30, -30).quadrant)
        assertEquals(1, woundUp.mood)
        assertEquals(5, woundUp.stress)
        assertEquals(5, settled.mood)
        assertEquals(1, settled.stress)
        assertEquals(3, check(1, 600, 0, 0).mood)
    }

    @Test fun badValuesAreRefused() {
        assertFailsWith<IllegalArgumentException> { check(1, 600, 101, 0) }
        assertFailsWith<IllegalArgumentException> { check(1, 24 * 60, 0, 0) }
        assertFailsWith<IllegalArgumentException> { FeelingCheck("x", 1, 0, 0, 0, 0, intensity = 11) }
    }

    @Test fun nearWordsComeFromTheTappedArea() {
        val words = Feelings.near(60, -60, n = 4)
        assertEquals(4, words.size)
        assertTrue(words.all { it.quadrant == Quadrant.WOUND_UP }, words.toString())
        assertEquals(10, Feelings.inQuadrant(Quadrant.WOUND_UP).size)
        // Every unpleasant word has something underneath and an opposite action.
        Feelings.words.filter { it.pleasant < 0 }.forEach {
            assertTrue(it.underneath.isNotEmpty(), it.word)
            assertNotNull(it.opposite, it.word)
        }
        assertEquals(Feelings.words.size, Feelings.words.map { it.word }.toSet().size)
    }

    @Test fun panicNeedsTwoSignsTogether() {
        assertFalse(Feelings.looksLikePanic(listOf("Sweating")))
        assertFalse(Feelings.looksLikePanic(listOf("Sweating", "Heavy")))
        assertTrue(Feelings.looksLikePanic(listOf("Racing heart", "Sweating")))
        assertTrue(Feelings.looksLikePanic(emptyList(), "Panicky"))
    }

    @Test fun dayPartsAndDayPath() {
        assertEquals(DayPart.MORNING, DayPart.of(8 * 60))
        assertEquals(DayPart.MIDDAY, DayPart.of(12 * 60 + 30))
        assertEquals(DayPart.AFTERNOON, DayPart.of(17 * 60 + 45))
        assertEquals(DayPart.EVENING, DayPart.of(21 * 60))
        assertEquals(DayPart.EVENING, DayPart.of(2 * 60))
        var s = JournalState()
        s = Feelings.add(s, check(10, 20 * 60, -40, 40))
        s = Feelings.add(s, check(10, 8 * 60, 50, -50))
        s = Feelings.add(s, check(9, 8 * 60, 50, -50))
        assertEquals(listOf(8 * 60, 20 * 60), Feelings.dayPath(s, 10).map { it.minute })
        val week = Feelings.weekByPart(s, 10)
        assertEquals(7, week.size)
        assertEquals(Quadrant.WOUND_UP, week.last().second[DayPart.MORNING.ordinal]?.quadrant)
        assertNull(week.last().second[DayPart.MIDDAY.ordinal])
    }

    @Test fun checkInsCountAsMoodForWidgetsAndReminders() {
        var s = JournalState()
        assertTrue(ReminderPlan.shouldShow(ReminderKind.MORNING, s, 10))
        s = Feelings.add(s, check(10, 9 * 60, 80, -80))
        assertEquals(1, Journal.moodToday(s, 10))
        assertFalse(ReminderPlan.shouldShow(ReminderKind.MORNING, s, 10))
        val w = WidgetSummary.build(s, emptyList(), 10)
        assertEquals(Quadrant.WOUND_UP, w.quadrantToday)
        assertNotNull(w.weekStress.last())
        assertEquals(1, w.checkInsToday)
        assertEquals(1, w.checkInsWeek)
        assertEquals(1, w.daysThisWeek)
        assertEquals(listOf(1, 0, 0, 0), w.quadrantsWeek)
        val later = WidgetSummary.build(Feelings.add(Feelings.add(s, check(9, 20 * 60, -40, 40)), check(2, 600, -40, 40)), emptyList(), 10)
        assertEquals(listOf(1, 0, 0, 1), later.quadrantsWeek)
        assertEquals(listOf(80 to -80), later.pathToday)
        val path = WidgetSummary.build(Feelings.add(s, check(10, 12 * 60, -40, 40)), emptyList(), 10).pathToday
        assertEquals(listOf(80 to -80, -40 to 40), path)
        assertEquals(s, Journal.decode(Journal.encode(s)))
    }

    @Test fun partSummaryNeedsEnoughCheckIns() {
        var s = JournalState()
        for (d in 1L..4L) s = Feelings.add(s, check(d, 15 * 60, 60, -60))
        for (d in 1L..2L) s = Feelings.add(s, check(d, 20 * 60, -50, 50))
        assertEquals("Afternoons are usually wound up.", Feelings.partSummary(s, 5))
        assertNull(Feelings.partSummary(JournalState(), 5))
    }

    @Test fun factorsCompareDaysWithAndWithout() {
        var s = JournalState()
        // Outdoors days are calm; other days are wound up.
        for (d in 1L..6L) s = Feelings.add(s, check(d, 12 * 60, -50, 50, tags = listOf("Outdoors")))
        for (d in 7L..12L) s = Feelings.add(s, check(d, 12 * 60, 60, -60))
        val found = FactorPatterns.find(s, 12)
        val outdoors = found.first { it.tag == "Outdoors" }
        assertTrue(outdoors.helps)
        assertFalse(outdoors.early)
        assertEquals(6, outdoors.daysWith)
        assertTrue(outdoors.headline().contains("6 of 6"), outdoors.headline())
    }

    @Test fun readingBuildsLinesFromOwnData() {
        var s = JournalState()
        val wed = LocalDate.of(2026, 12, 9).toEpochDay() // a Wednesday
        for (i in 0 until 4) s = Feelings.add(s, check(wed - 7 * i, 18 * 60, 50, -70, word = "Resentful", body = listOf("Tight chest", "Clenched jaw")))
        val lines = Reading.build(s, emptyMap(), wed)
        val lately = lines.first { it.key == "lately" }
        assertEquals("Resentful moments cluster on weekday evenings.", lately.text)
        assertEquals(4, lately.sources.size)
        assertTrue(lines.first { it.key == "feelings" }.text.contains("chest"))
        assertTrue(lines.first { it.key == "stuck" }.text.contains("pull away"), lines.toString())
        // Editing and hiding lines.
        s = Reading.edit(s, "lately", "Evenings after work are the hard bit.")
        s = Reading.edit(s, "stuck", "")
        val edited = Reading.build(s, emptyMap(), wed)
        assertEquals("Evenings after work are the hard bit.", edited.first { it.key == "lately" }.text)
        assertTrue(edited.none { it.key == "stuck" })
        s = Reading.edit(s, "stuck", null)
        assertTrue(Reading.build(s, emptyMap(), wed).any { it.key == "stuck" })
    }

    @Test fun trapsAreSuggestedFromWords() {
        val t = ThinkingTraps.suggest("I always have to organise everything, nobody else bothers.")
        assertTrue("all-or-nothing" in t)
        assertTrue("should-statements" in t)
        assertTrue("mind-reading" in ThinkingTraps.suggest("They don't think about me"))
        assertTrue(ThinkingTraps.suggest("A quiet walk was nice.").isEmpty())
        assertEquals(10, ThinkingTraps.all.size)
    }

    @Test fun toolsSaveAndRoundTrip() {
        var s = JournalState()
        s = Tools.saveThoughtRecord(s, ThoughtRecord("t", 1, 1, thought = "x", before = 7, after = 4, traps = listOf("mind-reading")))
        s = Tools.saveUnpack(s, Unpack("u", 1, 1, feeling = "Resentful", fits = "partly"))
        s = Tools.setHowItWent(s, "u", "better")
        s = Feelings.logPanic(s, PanicLog("p", 1, 600, 1, outcome = "easing"))
        s = Tools.toggleSavedCard(s, "fun:1")
        assertEquals("better", s.unpacks.single().howItWent)
        assertEquals(listOf("fun:1"), s.savedCards)
        assertEquals(s, Journal.decode(Journal.encode(s)))
        assertEquals(emptyList(), Tools.toggleSavedCard(s, "fun:1").savedCards)
    }

    @Test fun bundledConversationCardsAreValid() {
        val decks = ConversationCards.parse(File("../app/src/main/assets/library/cards.json").readText())
        assertEquals(emptyList(), ConversationCards.validate(decks))
        assertTrue(decks.size >= 5)
    }
}

class SpectrumQuestionsTest {
    private val library = Library.parse(File("../app/src/main/assets/library/library.json").readText())
    private val spectrum = library.first { it.format == Format.SPECTRUM && it.area?.lifestyle == true }
    private val grid = library.first { it.format == Format.GRID }

    @Test fun libraryHasSpectrumsAndGrids() {
        assertEquals(emptyList(), Library.validate(library))
        assertTrue(library.count { it.format == Format.SPECTRUM } >= 20)
        assertTrue(library.count { it.format == Format.GRID } >= 5)
    }

    @Test fun spectrumAnswerKeepsDotBandAndHistory() {
        var s = ProfileLogic.answerSpectrum(JournalState(), spectrum, usual = 70, low = 50, high = 95, today = 10)
        val a = s.profile.answers.single()
        assertEquals(70, a.usual)
        assertEquals(50, a.low)
        assertEquals(95, a.high)
        val fact = s.profile.facts.single()
        assertTrue(fact.text.contains("closer to ${spectrum.choices[1].lowercase()}"), fact.text)
        assertTrue(fact.text.contains("depends on the day"), fact.text)
        s = ProfileLogic.answerSpectrum(s, spectrum, usual = 10, low = 10, high = 10, today = 40)
        assertEquals(1, s.profile.answerHistory.size)
        assertEquals(70, s.profile.answerHistory.single().usual)
        assertEquals(1, s.profile.facts.size)
        assertFalse(s.profile.facts.single().text.contains("depends"))
        assertEquals(s, Journal.decode(Journal.encode(s)))
    }

    @Test fun gridAnswerDescribesBothAxes() {
        val s = ProfileLogic.answerGrid(JournalState(), grid, x = 90, y = 10, today = 3)
        val text = s.profile.facts.single().text
        assertTrue(text.contains(grid.choices[1].lowercase()) && text.contains(grid.choices[2].lowercase()), text)
        assertEquals(10, s.profile.answers.single().y)
    }

    @Test fun lifestyleFormatsRotate() {
        var s = JournalState()
        var last: Format? = null
        for (day in 1L..8L) {
            val q = ProfileLogic.nextQuickQuestion(s, library, day, lifestyle = true)!!
            if (last != null) assertTrue(q.format != last, "day $day repeated $last")
            last = q.format
            s = when (q.format) {
                Format.SPECTRUM -> ProfileLogic.answerSpectrum(s, q, 50, 50, 50, day)
                Format.GRID -> ProfileLogic.answerGrid(s, q, 50, 50, day)
                else -> ProfileLogic.answerQuickQuestion(s, q, listOf(q.choices.first()), day)
            }
        }
    }
}

class PartnerQuestionsTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())

    @Test fun suggestsAMixAndNeverRepeats() {
        val first = PartnerQuestions.suggest(JournalState(), library, 4, seed = 1)
        assertEquals(4, first.size)
        assertTrue(first.all { PartnerQuestions.canShare(it) })
        assertTrue(first.any { it.format == Format.THIS_OR_THAT })
        assertTrue(first.any { it.format == Format.SPECTRUM })
        val s = PartnerQuestions.add(JournalState(), first, 10)
        val second = PartnerQuestions.suggest(s, library, 4, seed = 1)
        assertTrue(second.none { it in first })
    }

    @Test fun messageListsOptionsAndHasNoAnswers() {
        val tot = library.first { it.format == Format.THIS_OR_THAT }
        val spec = library.first { it.format == Format.SPECTRUM }
        val msg = PartnerQuestions.message(listOf(tot, spec), "Friend A")
        assertTrue(msg.startsWith("Hi Friend A!"))
        assertTrue(msg.contains("1. ${tot.text}") && msg.contains(tot.choices.joinToString(" or ")))
        assertTrue(msg.contains("1 = ${spec.choices[0]}, 5 = ${spec.choices[1]}"))
    }

    @Test fun answersAreSavedAndCompared() {
        val tot = library.first { it.format == Format.THIS_OR_THAT && it.area?.lifestyle == true }
        var s = PartnerQuestions.add(JournalState(), listOf(tot), 10)
        s = PartnerQuestions.markSent(s, listOf(tot.id), 10)
        assertEquals(10, s.partnerQuestions.single().sentDay)
        s = ProfileLogic.answerQuickQuestion(s, tot, listOf(tot.choices[0]), 11)
        s = PartnerQuestions.answer(s, tot.id, listOf(tot.choices[1]), null, 12)
        assertEquals("Different answers: worth a chat", PartnerQuestions.compare(s, s.partnerQuestions.single(), tot))
        s = PartnerQuestions.answer(s, tot.id, listOf(tot.choices[0]), null, 12)
        assertEquals("Same answer", PartnerQuestions.compare(s, s.partnerQuestions.single(), tot))
        assertEquals(s, Journal.decode(Journal.encode(s)))
        assertEquals(100, PartnerQuestions.fromFive(5))
        assertEquals(0, PartnerQuestions.fromFive(1))
    }
}
