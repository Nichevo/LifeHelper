package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickStackTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun answer(s: JournalState, slot: QuickStack.Slot, day: Long): JournalState = when (slot) {
        is QuickStack.Slot.FollowUp -> Journal.addEntry(
            s,
            Entry(id = "fu-${slot.original.id}", day = day, createdAt = day * 1000 + 1, promptId = slot.item.id, mood = 3, stress = 3, choice = "Better", followUpOf = slot.original.id),
        )
        is QuickStack.Slot.Worry -> WorryMap.rate(s, slot.question.risk.id, 5, 5, 5, day)
        else -> ProfileLogic.answerQuickQuestion(s, slot.item, listOf(slot.item.choices.first()), day)
    }

    @Test fun oneCardWalksThroughTheDaysSetThenOffersMore() {
        val prompt = library.first { it.followUp != null }
        var s = Journal.addEntry(JournalState(), Entry(id = "orig", day = 100, createdAt = 100_000, promptId = prompt.id, mood = 3, stress = 3))

        var t = QuickStack.build(s, library, byId, 105)
        assertIs<QuickStack.Slot.AboutYou>(t.current)
        assertEquals(1, t.position)
        assertEquals(4, t.total)
        assertEquals(3, t.upNext.size)
        assertNull(t.more)

        s = answer(s, t.current!!, 105)
        t = QuickStack.build(s, library, byId, 105)
        assertIs<QuickStack.Slot.JustForFun>(t.current)
        assertEquals(2, t.position)
        assertEquals(4, t.total)

        s = QuickStack.skip(s, t.current!!, 105)
        t = QuickStack.build(s, library, byId, 105)
        assertIs<QuickStack.Slot.Worry>(t.current)
        assertEquals(3, t.position)

        s = answer(s, t.current!!, 105)
        t = QuickStack.build(s, library, byId, 105)
        assertIs<QuickStack.Slot.FollowUp>(t.current)
        assertEquals(4, t.position)
        assertEquals(4, t.total)

        s = answer(s, t.current!!, 105)
        t = QuickStack.build(s, library, byId, 105)
        assertNull(t.current)
        assertEquals(4, t.total)
        assertEquals(3, t.answeredToday)
        val more = assertNotNull(t.more)

        // Extras keep coming, never repeat one from today, and alternate kinds.
        s = answer(s, more, 105)
        val next = assertNotNull(QuickStack.build(s, library, byId, 105).more)
        assertTrue(next.item.id != more.item.id)
        assertTrue(next::class != more::class)
    }

    @Test fun withNoFollowUpTheSetIsThree() {
        val t = QuickStack.build(JournalState(), library, byId, 5)
        assertIs<QuickStack.Slot.AboutYou>(t.current)
        assertEquals(3, t.total)
        assertIs<QuickStack.Slot.Worry>(t.upNext.last())
    }

    @Test fun doneForNowLastsTheDay() {
        var s = QuickStack.pause(JournalState(), 5)
        assertTrue(QuickStack.build(s, library, byId, 5).paused)
        assertFalse(QuickStack.build(s, library, byId, 6).paused)
        s = QuickStack.resume(s, 5)
        assertFalse(QuickStack.build(s, library, byId, 5).paused)
    }
}
