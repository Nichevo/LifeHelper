package app.lifehelper.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoreTest {
    private val sample = """
        [
          {"id":"bids-001","type":"prompt","text":"When did someone reach for your attention today?",
           "track":"relationships","approach":"gottman","themes":["connection"],"people":["partner"],
           "choices":["I turned toward them","I half listened","I missed it"],"practice":"arrival-pause"},
          {"id":"stress-001","type":"prompt","text":"What is tomorrow's hardest moment, and your plan?",
           "track":"stress","approach":"stress-inoculation","themes":["work-stress"],
           "choices":["A meeting","A deadline","A conversation"]},
          {"id":"arrival-pause","type":"practice","text":"Turn toward the first bid when you get home.",
           "track":"relationships","approach":"gottman"},
          {"id":"qq-recharge-1","type":"quick_question","text":"After a long day, what helps you reset?",
           "track":"stress","approach":"behavioral-activation","area":"recharge"}
        ]
    """.trimIndent()

    @Test fun parsesAndValidatesSampleLibrary() {
        val items = Library.parse(sample)
        assertEquals(4, items.size)
        assertEquals(emptyList(), Library.validate(items))
    }

    @Test fun validationCatchesBrokenLinksAndDuplicates() {
        val items = Library.parse(sample)
        val broken = items + items.first().copy(practice = "missing")
        val problems = Library.validate(broken)
        assertTrue(problems.any { it.startsWith("duplicate id") })
        assertTrue(problems.any { "unknown practice" in it })
    }

    @Test fun highStressFavoursStressTrack() {
        val items = Library.parse(sample)
        val pick = Matcher(Random(1)).pick(items, MatchContext(today = 100, stress = 5))
        assertEquals("stress-001", pick?.item?.id)
        assertTrue(pick!!.reasons.contains("your stress is high today"))
    }

    @Test fun recentlyShownPromptsAreHeldBack() {
        val items = Library.parse(sample)
        val ctx = MatchContext(today = 100, personRole = PersonRole.PARTNER, lastShownDay = mapOf("bids-001" to 99L))
        val pick = Matcher(Random(1)).pick(items, ctx)
        assertEquals("stress-001", pick?.item?.id)
    }

    @Test fun safetyCheckFlagsUrgentText() {
        assertEquals(Safety.Level.URGENT, Safety.check("Some days I want to die"))
        assertEquals(Safety.Level.NONE, Safety.check("Work was busy but fine"))
    }

    @Test fun checkInRejectsOutOfRangeValues() {
        val result = runCatching { CheckIn(day = 1, mood = 6, stress = 2) }
        assertTrue(result.isFailure)
    }
}

class BundledLibraryTest {
    @Test fun bundledLibraryIsValid() {
        val file = java.io.File("../app/src/main/assets/library/library.json")
        val items = Library.parse(file.readText())
        assertEquals(emptyList(), Library.validate(items))
        assertTrue(items.count { it.type == ItemType.PROMPT } >= 10)
    }
}
