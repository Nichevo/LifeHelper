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
        val linked = library.flatMap { it.lenses }.map { it.dim }.toSet()
        val missing = Lenses.dims.map { it.id }.filter { it !in linked }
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
