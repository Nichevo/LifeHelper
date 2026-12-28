package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensesTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun spectrum(s: JournalState, id: String, usual: Int, day: Long) =
        ProfileLogic.answerSpectrum(s, byId.getValue(id), usual, usual, usual, day)

    @Test fun everyLensHasQuestionsForEverySpectrum() {
        val linked = library.flatMap { it.lenses }.flatMap { Lenses.targets(it.dim) }.toSet()
        val missing = Lenses.dims.filter { it.base == null }.map { it.id }.filter { it !in linked }
        assertEquals(emptyList(), missing)
    }

    @Test fun spectrumAnswerBecomesAClue() {
        val s = spectrum(JournalState(), "qq-lens-ie-think", 20, 100)
        val clues = Lenses.clues(s, byId).filter { it.dim == "type.ie" }
        assertEquals(1, clues.size)
        assertEquals(20, clues.single().value)
        assertEquals(ClueSource.QUESTION, clues.single().source)
    }

    @Test fun reversedLinkFlipsTheAnswer() {
        // "Push to sort it now" is the left pole of the question but the right end of the spectrum.
        val s = spectrum(JournalState(), "qq-spec-conflict-disagreeing", 10, 100)
        assertEquals(90, Lenses.clues(s, byId).single { it.dim == "conf.timing" }.value)
    }

    @Test fun choiceAnswersUseTheirValues() {
        val s = ProfileLogic.answerQuickQuestion(JournalState(), byId.getValue("qq-care-1"), listOf("Time together"), 100)
        val clues = Lenses.clues(s, byId).associateBy { it.dim }
        assertEquals(85, clues.getValue("love.time").value)
        // Choices not picked count a little towards "matters less".
        assertEquals(45, clues.getValue("love.gifts").value)
        assertTrue(clues.getValue("love.gifts").weight < clues.getValue("love.time").weight)
    }

    @Test fun sureGrowsAsCluesAgree() {
        var s = JournalState()
        val ids = listOf("qq-lens-jp-deadline", "qq-lens-jp-open-day", "life-spec-routines-days")
        s = spectrum(s, ids[0], 25, 10)
        val early = Lenses.estimates(s, byId, 10).getValue("type.jp")
        assertEquals(Sureness.EARLY, early.sure)
        // Answering again keeps the old answer as history, so it still counts as a clue.
        var day = 20L
        repeat(3) { i -> ids.forEach { s = spectrum(s, it, 22 + i, day); day += 3 } }
        val firm = Lenses.estimates(s, byId, day).getValue("type.jp")
        assertEquals(Sureness.FIRM, firm.sure)
        assertTrue(firm.usual in 15..35)
        assertEquals("??", Lenses.typeLetters(Lenses.estimates(s, byId, day)).take(2))
        assertEquals('J', Lenses.typeLetters(Lenses.estimates(s, byId, day))[3])
    }

    @Test fun disagreeingCluesKeepItUnsure() {
        var s = JournalState()
        listOf(10, 90, 15, 85, 20, 80, 50).forEachIndexed { i, v -> s = spectrum(s, "qq-lens-kind-voice", v, 10L + i * 5) }
        val e = Lenses.estimates(s, byId, 60).getValue("kind.kind")
        assertEquals(Sureness.SHAPING, e.sure)
        assertTrue(e.high - e.low >= 40, "a wide band shows it depends")
    }

    @Test fun yourOwnSettingWinsAndConfirms() {
        var s = spectrum(JournalState(), "qq-lens-sens-noise", 30, 10)
        s = Lenses.setUsual(s, "sens.level", 80, 11)
        val e = Lenses.estimates(s, byId, 11).getValue("sens.level")
        assertTrue(e.usual >= 70)
        assertTrue(e.setByYou)
        assertEquals(Sureness.FIRM, e.sure)
        s = Lenses.resetDim(s, "sens.level")
        assertEquals(30, Lenses.estimates(s, byId, 11).getValue("sens.level").usual)
    }

    @Test fun rejectedCluesStopCounting() {
        val s = spectrum(JournalState(), "qq-lens-sens-noise", 30, 10)
        val clue = Lenses.clues(s, byId).single { it.dim == "sens.level" }
        val after = Lenses.rejectClue(s, clue.id)
        assertNull(Lenses.estimates(after, byId, 10)["sens.level"])
        assertNotNull(Lenses.estimates(Lenses.restoreClue(after, clue.id), byId, 10)["sens.level"])
    }

    @Test fun historyAndShiftShowChangeOverTime() {
        var s = JournalState()
        val start = java.time.LocalDate.of(2026, 6, 1).toEpochDay()
        repeat(4) { i -> s = spectrum(s, "qq-lens-kind-voice", 20, start + i) }
        repeat(6) { i -> s = spectrum(s, "qq-lens-kind-friend", 80, start + 150 + i) }
        val today = start + 160
        val dim = Lenses.byId.getValue("kind.kind")
        val hist = Lenses.history(dim, s, byId, today)
        assertEquals(6, hist.size)
        assertTrue(hist.first().second!! < hist.last().second!!)
        assertNotNull(Lenses.shift(dim, s, byId, today))
    }

    @Test fun aNewProfileShowsMovementWithinWeeks() {
        var s = JournalState()
        val start = 1000L
        val dim = Lenses.byId.getValue("kind.kind")
        repeat(3) { i -> s = spectrum(s, "qq-lens-kind-voice", 20, start + i) }
        // Too soon after the first reading to say anything.
        assertNull(Lenses.move(dim, Lenses.clues(s, byId), s.profile.lensEdits, start + 4))
        repeat(6) { i -> s = spectrum(s, "qq-lens-kind-friend", 80, start + 14 + i) }
        val today = start + 21
        val m = assertNotNull(Lenses.move(dim, Lenses.clues(s, byId), s.profile.lensEdits, today))
        assertTrue(m.fromStart && m.moved && m.now > m.then, m.toString())
        assertTrue(m.line().contains("first took shape"), m.line())
        assertTrue(Lenses.moves(s, byId, today).any { it.dim == dim })
        val weeks = Lenses.weekly(dim, Lenses.clues(s, byId), s.profile.lensEdits, today)
        assertEquals(8, weeks.size)
        assertTrue(weeks.last().second!! > weeks.first { it.second != null }.second!!)
        // Hidden profiles are left out.
        assertTrue(Lenses.moves(Lenses.setLensOff(s, dim.lens, true), byId, today).none { it.dim == dim })
    }

    @Test fun nextQuestionAimsAtTheLeastKnownSpectrum() {
        var s = JournalState()
        // Fill in everything except the sensory spectrum.
        library.filter { it.type == ItemType.QUICK_QUESTION && it.area?.lifestyle == false && it.format == Format.SPECTRUM }
            .filter { q -> q.lenses.none { it.dim == "sens.level" } }
            .forEachIndexed { i, q -> s = spectrum(s, q.id, 50, i.toLong()) }
        val next = ProfileLogic.nextQuickQuestion(s, library, 1000)
        assertNotNull(next)
        assertTrue(next.lenses.isNotEmpty())
    }

    @Test fun monthlyCheckInPatternsGiveClues() {
        var s = JournalState()
        val day = java.time.LocalDate.of(2026, 11, 3).toEpochDay()
        repeat(3) { i ->
            s = Feelings.add(s, FeelingCheck("n$i", day + i, 600, (day + i) * 1000, 40, -60, tags = listOf("Noise or crowds")))
        }
        val clue = Lenses.clues(s, byId).single { it.dim == "sens.level" }
        assertEquals(ClueSource.CHECK_IN, clue.source)
        assertTrue(clue.value > 60)
    }

    @Test fun newFieldsSurviveSaving() {
        var s = spectrum(JournalState(), "qq-lens-sens-noise", 30, 10)
        s = Lenses.confirm(s, "sens.level", 12)
        s = Lenses.rejectClue(s, "x")
        s = Lenses.setLensOff(s, Lens.TYPE, true)
        assertEquals(s, Journal.decode(Journal.encode(s)))
    }
}

class UnderstandingTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun entry(id: String, day: Long, text: String, prompt: String = "bids-001") =
        Entry(id = id, day = day, createdAt = day * 1000, promptId = prompt, mood = 3, stress = 3, text = text)

    @Test fun negatedFeelingsAreNotTagged() {
        val tags = Tagger.tag(entry("a", 1, "I wasn\u2019t angry, just tired."), null, emptyList())
        assertTrue("angry" !in tags.emotions)
        assertTrue("tired" in tags.emotions)
    }

    @Test fun everydayHaveToIsNotAShouldRule() {
        val plain = Tagger.tag(entry("a", 1, "I have to go shopping later and I never got to the bank."), null, emptyList())
        assertTrue(plain.traps.isEmpty())
        val rule = Tagger.tag(entry("b", 1, "I should have known better. You always do this."), null, emptyList())
        assertTrue("should-statements" in rule.traps)
        assertTrue("all-or-nothing" in rule.traps)
    }

    @Test fun correctionsTeachTheTagger() {
        val e = entry("a", 1, "Feeling a bit down about the weather").let { it.copy(tags = Tagger.tag(it, null, emptyList())) }
        assertTrue("sad" in e.tags!!.emotions)
        val s = Tagger.learnFrom(JournalState(entries = listOf(e)), e)
        val again = Tagger.tag(entry("b", 2, "down to the shops"), null, emptyList(), s.profile.tagIgnores)
        assertTrue("sad" !in again.emotions)
    }

    @Test fun checkInsCountInTheWeeklyReview() {
        var s = JournalState()
        repeat(4) { i ->
            s = Feelings.add(s, FeelingCheck("c$i", 10L + i, 19 * 60, (10L + i) * 1000, 60, -60, word = "Frustrated", underneath = "Not mattering", tags = listOf("Work stress"), body = listOf("Tense shoulders")))
        }
        val r = WeeklyReview.build(s, byId, 16)
        assertEquals(4, r.checkIns)
        assertEquals(0, r.entries)
        assertNotNull(r.avgStress)
        assertTrue(r.topThemes.isNotEmpty())
        assertTrue(r.summary.contains("4 feeling check-ins"))
        assertNotNull(r.underneath)
        assertNotNull(r.hardTime)
    }

    @Test fun checkInsSteerPromptThemes() {
        val s = Feelings.add(JournalState(), FeelingCheck("c", 10, 600, 10_000, 50, -50, tags = listOf("Noise or crowds")))
        assertTrue("sensory" in Journal.recentThemes(s, byId, 10, 7))
    }

    @Test fun profileShapesPromptChoice() {
        var s = JournalState()
        listOf("qq-spec-conflict-disagreeing", "qq-grid-conflict-after-a-disagreement").forEach { id ->
            val item = byId.getValue(id)
            s = if (item.format == Format.GRID) ProfileLogic.answerGrid(s, item, 90, 50, 5) else ProfileLogic.answerSpectrum(s, item, 90, 90, 90, 5)
        }
        s = Lenses.confirm(s, "conf.timing", 6)
        val themes = ProfileThemes.from(s, byId, 6)
        assertTrue(themes.getValue("conflict").contains("step back"))
        val ctx = Journal.matchContext(s, library, 6, null, null)
        val scored = Matcher(kotlin.random.Random(1)).rank(library, ctx).first { "conflict" in it.item.themes }
        assertTrue(scored.reasons.any { it.contains("step back") })
    }

    @Test fun reflectionsRememberWhatHelped() {
        val item = byId.getValue("bids-001")
        val practice = library.first { it.type == ItemType.PRACTICE }
        var s = Journal.addEntry(JournalState(), entry("old", 10, "busy evening"))
        s = Journal.logPractice(s, PracticeLog(practice.id, 11, 11_000, helped = 5))
        val line = Memory.recall(s, byId, item, 30)
        assertNotNull(line)
        assertTrue(line.contains(practice.title!!))
        assertTrue(Reflections.forEntry(item, null, "x", line).contains(line))
    }

    @Test fun patternsAreRecheckedAndFade() {
        var s = JournalState()
        // Four Mondays of hard check-ins with tense shoulders, then nothing for weeks.
        val monday = java.time.LocalDate.of(2026, 9, 7).toEpochDay()
        repeat(5) { i ->
            s = Feelings.add(s, FeelingCheck("c$i", monday + i, 600, (monday + i) * 1000, 50, -50, body = listOf("Tense shoulders")))
        }
        s = Patterns.apply(s, byId, monday + 5)
        assertTrue(s.profile.facts.any { it.id == "pattern:body:tense shoulders" })
        val later = Patterns.living(s, byId, monday + 80)
        val living = later.single { it.fact.id == "pattern:body:tense shoulders" }
        assertEquals(Patterns.Trend.FADING, living.trend)
        assertTrue(living.askStillTrue)
        val kept = Patterns.keep(s, living.fact.id, monday + 80)
        assertTrue(!Patterns.living(kept, byId, monday + 81).single { it.fact.id == living.fact.id }.askStillTrue)
        assertTrue(Patterns.letFade(s, living.fact.id).profile.activeFacts().none { it.id == living.fact.id })
    }

    @Test fun answersThatMovedShowUp() {
        var s = JournalState()
        val item = byId.getValue("qq-lens-kind-voice")
        s = ProfileLogic.answerSpectrum(s, item, 20, 20, 20, 10)
        s = ProfileLogic.answerSpectrum(s, item, 60, 60, 60, 100)
        val moved = Changes.answersMoved(s, byId).single()
        assertEquals(20, moved.then)
        assertEquals(60, moved.now)
    }
}

class ChainTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())

    @Test fun questionsCanBeChained() {
        var s = JournalState()
        val first = ProfileLogic.nextQuickQuestion(s, library, 50)!!
        s = ProfileLogic.skipQuickQuestion(s, first, 50)
        assertNull(ProfileLogic.nextQuickQuestion(s, library, 50))
        val seen = mutableSetOf(first.id)
        repeat(5) {
            val next = ProfileLogic.nextQuickQuestion(s, library, 50, more = true)
            assertNotNull(next)
            assertTrue(next.id !in seen, "no repeats in one day")
            seen += next.id
            s = ProfileLogic.answerQuickQuestion(s, next, next.choices.take(1), 50)
        }
    }
}

class CommunicationAndLearningTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    @Test fun bothLensesHaveSeveralQuestionsPerSpectrum() {
        for (lens in listOf(Lens.COMMUNICATION, Lens.LEARNING)) {
            for (dim in Lenses.dimsOf(lens)) {
                if (dim.base != null) continue
                val n = library.count { q -> q.lenses.any { dim.id in Lenses.targets(it.dim) } }
                assertTrue(n >= 2, "${dim.id} has only $n questions")
            }
        }
    }

    @Test fun answersFillTheNewSpectrums() {
        var s = ProfileLogic.answerSpectrum(JournalState(), byId.getValue("qq-lens-comm-hints"), 85, 85, 85, 100)
        s = ProfileLogic.answerQuickQuestion(s, byId.getValue("life-learn-instr"), listOf("Figure it out"), 101)
        val clues = Lenses.clues(s, byId).associateBy { it.dim }
        assertEquals(85, clues.getValue("comm.reading").value)
        assertEquals(80, clues.getValue("learn.doing").value)
    }
}

class DiscTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    @Test fun styleNeedsAFewCluesAndComesFromBothSpectrums() {
        var s = JournalState()
        assertNull(Lenses.discStyle(Lenses.estimates(s, byId, 200)))
        val grid = byId.getValue("qq-lens-disc-grid")
        // Leaning to people and steady: S.
        listOf("qq-lens-disc-project", "qq-lens-disc-good-day", "qq-lens-disc-praise").forEachIndexed { i, id ->
            s = ProfileLogic.answerSpectrum(s, byId.getValue(id), 80, 80, 80, 100L + i)
        }
        listOf("qq-lens-disc-group", "qq-lens-disc-speed", "qq-lens-disc-pushback").forEachIndexed { i, id ->
            s = ProfileLogic.answerSpectrum(s, byId.getValue(id), 20, 20, 20, 110L + i)
        }
        s = ProfileLogic.answerGrid(s, grid, 80, 20, 120)
        assertEquals(Lenses.DiscStyle.S, Lenses.discStyle(Lenses.estimates(s, byId, 130)))
    }
}

class GroupReadingTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    @Test fun everyGroupReadingHasQuestions() {
        val linked = library.flatMap { it.lenses }.map { it.dim }.toSet()
        val missing = Lenses.dims.filter { it.base != null }.map { it.id }.filter { it !in linked }
        assertEquals(emptyList(), missing)
    }

    @Test fun groupAnswersFeedTheGroupAndTheOverallSpectrum() {
        var s = ProfileLogic.answerSpectrum(JournalState(), byId.getValue("qq-lens-comm-ask-work"), 90, 90, 90, 100)
        val est = Lenses.estimates(s, byId, 101)
        assertEquals(90, est.getValue("comm.direct.work").usual)
        assertEquals(90, est.getValue("comm.direct").usual)
        assertNull(est["comm.direct.partner"])
        // One answer is not enough for its own dot; two are.
        assertTrue(Lenses.shownGroups("comm.direct", est).isEmpty())
        s = ProfileLogic.answerQuickQuestion(s, byId.getValue("qq-lens-comm-bother-work"), listOf("Say so"), 102)
        assertEquals(listOf("comm.direct.work"), Lenses.shownGroups("comm.direct", Lenses.estimates(s, byId, 103)).map { it.dim.id })
    }

    @Test fun generalAnswersDoNotMakeGroupDots() {
        val s = ProfileLogic.answerSpectrum(JournalState(), byId.getValue("qq-lens-comm-ask"), 20, 20, 20, 100)
        val est = Lenses.estimates(s, byId, 101)
        assertEquals(20, est.getValue("comm.direct").usual)
        assertTrue(Lenses.dims.filter { it.base != null }.none { it.id in est })
    }

    @Test fun workAndPartnerCanDiffer() {
        var s = JournalState()
        for ((i, k) in listOf("work", "partner").withIndex()) {
            val bold = if (k == "work") 85 else 20
            val people = if (k == "work") 20 else 85
            s = ProfileLogic.answerGrid(s, byId.getValue("qq-lens-disc-grid-$k"), people, bold, 100L + i)
            s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-disc-lead-$k"), bold, bold, bold, 102L + i)
        }
        s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-disc-time-partner"), 85, 85, 85, 104)
        s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-disc-project"), 20, 20, 20, 105)
        val est = Lenses.estimates(s, byId, 106)
        assertEquals(Lenses.DiscStyle.D, Lenses.discStyle(est, PersonRole.WORK))
        assertEquals(Lenses.DiscStyle.S, Lenses.discStyle(est, PersonRole.PARTNER))
    }
}
