package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LensGuidesTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    @Test fun everyLensHasAnExplainerWithTypes() {
        for (lens in Lens.entries) {
            val g = LensGuides.of(lens)
            assertEquals(lens.title, g.title)
            assertTrue(g.types.size >= 2, "$lens has too few types")
            assertTrue(g.differences.isNotEmpty(), "$lens says nothing on differences")
            assertTrue(g.types.all { it.traits.isNotEmpty() || it.tagline.isNotBlank() })
            assertEquals(g.types.size, g.types.map { it.key }.toSet().size, "$lens has repeated keys")
        }
    }

    @Test fun myersBriggsCoversAllSixteenTypes() {
        val codes = LensGuides.of(Lens.TYPE).types.map { it.key }.filter { it.length == 4 }.toSet()
        assertEquals(16, codes.size)
    }

    @Test fun explainersCoverEverySpectrumEnd() {
        for (lens in listOf(Lens.COMMUNICATION, Lens.LEARNING, Lens.FEELINGS, Lens.SELF_KINDNESS)) {
            val keys = LensGuides.of(lens).types.map { it.key }.toSet()
            for (d in Lenses.dimsOf(lens).filter { it.base == null }) {
                assertTrue("${d.id}:left" in keys && "${d.id}:right" in keys, "${d.id} missing from explainer")
            }
        }
        val strengths = LensGuides.of(Lens.STRENGTHS).types.map { it.key }.toSet()
        assertEquals(Lenses.dimsOf(Lens.STRENGTHS).map { it.id }.toSet(), strengths)
        assertEquals(34, strengths.size)
    }

    @Test fun closestTypeShowsOnceLettersAreClear() {
        var s = JournalState()
        for (day in 100L..105L) {
            s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-ie-think"), 15, 15, 15, day)
        }
        val est = Lenses.estimates(s, byId, 106)
        assertEquals(emptySet(), LensGuides.closest(Lens.TYPE, est))
        val all = Lenses.dimsOf(Lens.TYPE).fold(s) { acc, d -> Lenses.setUsual(acc, d.id, 20, 106) }
        assertEquals(setOf("ISTJ"), LensGuides.closest(Lens.TYPE, Lenses.estimates(all, byId, 106)))
    }

    @Test fun strengthsAndHoganHaveAtLeastTwoQuestionsEach() {
        for (lens in listOf(Lens.STRENGTHS, Lens.HOGAN_HPI, Lens.HOGAN_HDS, Lens.HOGAN_MVPI)) {
            for (dim in Lenses.dimsOf(lens)) {
                val n = library.count { q -> q.lenses.any { it.dim == dim.id } }
                assertTrue(n >= 2, "${dim.id} has only $n questions")
            }
        }
    }

    @Test fun reportIsTheStartAndAnswersMoveIt() {
        // A made-up ranking with Woo first.
        val order = listOf("woo") + StrengthsFinder.themes.map { it.key }.filter { it != "woo" }
        val start = StrengthsFinder.importText(JournalState(), order.joinToString("\n"), 100).first
        val before = Lenses.estimates(start, byId, 100)
        assertEquals("sf.woo", Lenses.topStrengths(before, 1).single().dim.id)
        assertEquals(Sureness.SHAPING, before.getValue("sf.woo").sure)
        // Answers that say otherwise pull it down gradually, not all at once.
        var s = start
        for (day in 101L..104L) s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-sf-woo"), 10, 10, 10, day)
        val after = Lenses.estimates(s, byId, 105).getValue("sf.woo").usual
        assertTrue(after < before.getValue("sf.woo").usual - 20 && after > 30, "moved to $after")
        assertEquals(1, StrengthsFinder.reportRank(s, "sf.woo"))
    }

    @Test fun hoganReportStartsItsOwnScale() {
        val s = Hogan.importText(JournalState(), "PRUDENCE - LOW\nRESERVED - NO RISK", 100).first
        val est = Lenses.estimates(s, byId, 100)
        assertEquals(25, est.getValue("hogan.prudence").usual)
        assertEquals(15, est.getValue("hogan.reserved").usual)
        assertEquals(setOf("hpi.prudence:low"), LensGuides.closest(Lens.HOGAN_HPI, est))
        assertEquals(HoganBand.LOW, Hogan.reportBand(s, "hogan.prudence"))
    }
}

class HoganTest {
    private val sample = """
        PRUDENCE - LOW
        SOCIABILITY - HIGH
        CAUTIOUS - NO RISK
        MISCHIEVIOUS - HIGH RISK
        COLOURFUL - MODERATE RISK
        HEDONISM - HIGH   
        Some other line - HIGH
        SECURITY - HIGH RISK
    """.trimIndent()

    @Test fun readsBandsFromReportHeadings() {
        val found = Hogan.parse(sample)
        assertEquals(HoganBand.LOW, found["hpi.prudence"])
        assertEquals(HoganBand.HIGH, found["hpi.sociability"])
        assertEquals(HoganBand.NO_RISK, found["hds.cautious"])
        assertEquals(HoganBand.HIGH_RISK, found["hds.mischievous"])
        assertEquals(HoganBand.MODERATE_RISK, found["hds.colorful"])
        assertEquals(HoganBand.HIGH, found["mvpi.hedonism"])
        assertEquals(HoganBand.AVERAGE, Hogan.parse("AFFILIATION - MODERATE")["mvpi.affiliation"])
        // A risk zone isn't a valid MVPI band.
        assertTrue("mvpi.security" !in found)
        assertEquals(6, found.size)
    }

    @Test fun resultsAddCluesToMatchingLenses() {
        val (s, n) = Hogan.importText(JournalState(), sample, 200)
        assertEquals(6, n)
        val clues = Hogan.clues(s)
        assertEquals(25, clues.single { it.dim == "b5.consc" }.value)
        assertEquals(25, clues.single { it.dim == "hogan.prudence" }.value)
        assertEquals(75, clues.single { it.dim == "type.jp" }.value)
        assertEquals(78, clues.single { it.dim == "b5.extra" }.value)
        assertTrue(clues.filter { it.id.startsWith("h:hds.") }.all { it.dim.startsWith("hogan.") })
        assertTrue(clues.all { it.source == ClueSource.ASSESSMENT && it.day == 200L })
    }

    @Test fun everyScaleHasAnExplainer() {
        for (inv in Hogan.Inventory.entries) {
            val g = Hogan.guide(inv)
            assertEquals(Hogan.scalesOf(inv).size * 2, g.types.size)
        }
        assertEquals(7, Hogan.scalesOf(Hogan.Inventory.HPI).size)
        assertEquals(11, Hogan.scalesOf(Hogan.Inventory.HDS).size)
        assertEquals(10, Hogan.scalesOf(Hogan.Inventory.MVPI).size)
    }

    @Test fun clearingRemovesEverything() {
        val s = Hogan.clear(Hogan.importText(JournalState(), sample, 200).first)
        assertTrue(s.profile.hogan.isEmpty())
        assertTrue(Hogan.clues(s).isEmpty())
    }
}

class StrengthsFinderTest {
    @Test fun hasThirtyFourThemesInFourDomains() {
        assertEquals(34, StrengthsFinder.themes.size)
        assertEquals(StrengthsFinder.domains.toSet(), StrengthsFinder.themes.map { it.domain }.toSet())
        assertTrue(StrengthsFinder.themes.flatMap { it.links }.all { it in Lenses.byId })
        assertTrue(StrengthsFinder.themes.all { it.traits.size >= 2 })
    }

    @Test fun readsNumberedOrPlainLists() {
        assertEquals(listOf("woo", "focus", "empathy"), StrengthsFinder.parse("2. Focus\n1 Woo\nEmpathy 3\nnot a theme"))
        assertEquals(listOf("harmony", "self-assurance"), StrengthsFinder.parse("Harmony\nSelf Assurance"))
    }

    @Test fun topAndBottomThemesBecomeClues() {
        val order = StrengthsFinder.themes.map { it.key }.sortedBy { if (it == "woo") 0 else if (it == "developer") 2 else 1 }
        var s = JournalState()
        for (k in order) s = StrengthsFinder.toggle(s, k, 300)
        val clues = StrengthsFinder.clues(s)
        assertEquals(92, clues.single { it.dim == "sf.woo" }.value)
        assertEquals(8, clues.single { it.dim == "sf.developer" }.value)
        // Significance is in the top ten here only if sorted there; check a cross-lens clue instead.
        assertTrue(clues.any { it.dim == "val.learning" })
        assertTrue(clues.all { it.source == ClueSource.STRENGTHS_REPORT })
        // Taking a theme out moves the rest up.
        val fewer = StrengthsFinder.toggle(s, "woo", 301)
        assertEquals(33, fewer.profile.themeRanks.size)
    }
}
