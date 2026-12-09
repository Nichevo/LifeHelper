package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VarietyTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun entry(id: String, day: Long, prompt: String, followUpOf: String? = null) =
        Entry(id = id, day = day, createdAt = day * 1000 + id.hashCode() % 100, promptId = prompt, mood = 3, stress = 3, followUpOf = followUpOf)

    @Test fun libraryIsBigAndVaried() {
        val prompts = library.filter { it.type == ItemType.PROMPT }
        assertTrue(prompts.size >= 240, "prompts: ${prompts.size}")
        assertTrue(prompts.count { it.variants.isNotEmpty() } >= 80)
        assertTrue(prompts.count { it.followUp != null } >= 40)
        assertTrue(prompts.mapNotNull { it.format }.toSet().size >= 4)
        assertEquals(prompts.size, prompts.map { it.id }.toSet().size)
        prompts.filter { it.format == Format.CHOICE || it.format == Format.SCALE }.forEach { assertTrue(it.choices.isNotEmpty(), it.id) }
    }

    @Test fun lifestyleQuestionsAreWellFormed() {
        val life = library.filter { it.type == ItemType.QUICK_QUESTION && it.area?.lifestyle == true }
        assertTrue(life.size >= 40)
        life.forEach {
            assertTrue(it.id.startsWith(ProfileLogic.LIFESTYLE_PREFIX), it.id)
            assertNotNull(it.title, it.id)
            if (it.format == Format.THIS_OR_THAT) assertEquals(2, it.choices.size, it.id)
        }
        assertTrue(library.none { it.type == ItemType.QUICK_QUESTION && it.area?.lifestyle == false && it.id.startsWith(ProfileLogic.LIFESTYLE_PREFIX) })
    }

    @Test fun wordingsRotate() {
        val item = library.first { it.variants.size >= 2 }
        var s = JournalState()
        assertEquals(0, Variety.wordingIndex(s, item))
        s = Journal.addEntry(s, entry("a", 1, item.id))
        assertEquals(1, Variety.wordingIndex(s, item))
        assertEquals(item.variants[0], Variety.text(item, 1))
        assertEquals(item.text, Variety.text(item, 99))
    }

    @Test fun deeperPromptsUnlockWithUse() {
        var s = JournalState()
        val shallow = Matcher().rank(library, Journal.matchContext(s, library, 100, null, null))
        assertTrue(shallow.all { it.item.depth == 1 })
        val rel = library.filter { it.type == ItemType.PROMPT && it.track == Track.RELATIONSHIPS && it.depth == 1 }
        rel.take(Variety.DEPTH_2_AFTER).forEachIndexed { i, p -> s = Journal.addEntry(s, entry("e$i", i.toLong(), p.id)) }
        assertEquals(2, Variety.maxDepth(s, byId)[Track.RELATIONSHIPS])
        assertEquals(1, Variety.maxDepth(s, byId)[Track.STRESS])
        assertEquals(Variety.DEPTH_3_AFTER - Variety.DEPTH_2_AFTER, Variety.toNextLevel(s, byId, Track.RELATIONSHIPS))
        val ranked = Matcher().rank(library, Journal.matchContext(s, library, 100, null, null))
        assertTrue(ranked.any { it.item.depth == 2 && it.item.track == Track.RELATIONSHIPS })
        assertTrue(ranked.none { it.item.depth == 2 && it.item.track == Track.STRESS })
    }

    @Test fun followUpsComeAfterFourDaysOncePerDay() {
        val item = library.first { it.followUp != null }
        var s = Journal.addEntry(JournalState(), entry("orig", 100, item.id))
        assertNull(Variety.dueFollowUp(s, byId, 102))
        val due = assertNotNull(Variety.dueFollowUp(s, byId, 105))
        assertEquals("orig", due.first.id)
        assertNull(Variety.dueFollowUp(s, byId, 120))
        s = Variety.skipFollowUp(s, "orig", 105)
        assertNull(Variety.dueFollowUp(s, byId, 106))
        s = Journal.addEntry(JournalState(), entry("orig", 100, item.id))
        s = Journal.addEntry(s, entry("fu", 105, item.id, followUpOf = "orig"))
        assertNull(Variety.dueFollowUp(s, byId, 106))
    }

    @Test fun lifestyleAndReflectiveQuestionsAreSeparateEachDay() {
        var s = JournalState()
        val q = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        val l = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 5, lifestyle = true))
        assertTrue(l.area!!.lifestyle && !q.area!!.lifestyle)
        s = ProfileLogic.answerQuickQuestion(s, l, listOf(l.choices.first()), 5)
        assertNull(ProfileLogic.nextQuickQuestion(s, library, 5, lifestyle = true))
        assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        val fact = ProfileLogic.lifestyleSummary(s).single().second.single()
        assertTrue(fact.text.startsWith(l.title!!), fact.text)
        s = ProfileLogic.skipQuickQuestion(s, q, 5)
        assertNull(ProfileLogic.nextQuickQuestion(s, library, 5))
        assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 6, lifestyle = true))
    }
}
