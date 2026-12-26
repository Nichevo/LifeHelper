package app.lifehelper.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AnswerImportTest {
    private val today = LocalDate.parse("2026-12-26").toEpochDay()
    private val text = """
        # A sample made up for the test
        answer | 2026-12-02 | Food | Toast or cereal? | Toast
        answer | 2026-12-03 | Work/life | Morning or evening meetings? | Morning
        answer | not a date | Leisure | Park or beach? | Beach
        learned | Travel | Likes a calm pace with a few highlights a day
        learned | Music | Sample conclusion
        nonsense line
        answer | 2026-12-04 | Food | missing an answer
    """.trimIndent()

    @Test fun answersComeInAsYoursAndConclusionsAsThingsToCheck() {
        val (s, r) = AnswerImport.apply(JournalState(), text, today)
        assertEquals(AnswerImport.Result(answers = 3, learned = 2, skipped = 2, alreadyThere = 0), r)
        val facts = s.profile.facts
        val toast = facts.single { it.value == "Toast" }
        assertEquals("Toast or cereal: toast", toast.text)
        assertEquals(FactStatus.CONFIRMED, toast.status)
        assertEquals(ProfileArea.FOOD, toast.area)
        assertEquals(LocalDate.parse("2026-12-02").toEpochDay(), toast.day)
        assertEquals(ProfileArea.WORK_LIFE, facts.single { it.value == "Morning" }.area)
        assertEquals(today, facts.single { it.value == "Beach" }.day)
        val travel = facts.single { it.text.startsWith("Travel:") }
        assertEquals(FactStatus.NEW, travel.status)
        assertNull(travel.area)
        assertEquals(FactSource.IMPORTED, travel.source)
    }

    @Test fun bringingTheSameTextInTwiceAddsNothing() {
        val (once, _) = AnswerImport.apply(JournalState(), text, today)
        val (twice, r) = AnswerImport.apply(once, text, today)
        assertEquals(once, twice)
        assertEquals(5, r.alreadyThere)
    }

    @Test fun areasMatchByNameOrLabel() {
        assertEquals(ProfileArea.TRAVEL, AnswerImport.areaFor("travel"))
        assertEquals(ProfileArea.SOCIAL, AnswerImport.areaFor("Social style"))
        assertEquals(ProfileArea.WORK_LIFE, AnswerImport.areaFor("Work and life"))
        assertNull(AnswerImport.areaFor("Something else"))
    }
}
