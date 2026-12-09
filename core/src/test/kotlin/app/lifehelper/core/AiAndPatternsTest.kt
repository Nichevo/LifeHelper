package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiAndPatternsTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun entry(id: String, day: Long, text: String, stress: Int = 3, mood: Int = 3, name: String? = null) =
        Entry(id = id, day = day, createdAt = day * 1000, promptId = "bids-001", mood = mood, stress = stress, text = text, personName = name)

    @Test fun taggerMatchesWholeWordsOnly() {
        val tags = Tagger.tag(entry("a", 1, "Tomorrow I'll be fine, the meeting ran long and I felt anxious"), null, emptyList())
        assertTrue("work-stress" in tags.themes)
        assertFalse("conflict" in tags.themes) // "row" inside "tomorrow"
        assertTrue("anxious" in tags.emotions)
        assertEquals(Tone.TENSE, tags.tone)
    }

    @Test fun taggerFindsSavedPeopleAndTraps() {
        val people = listOf(Person("p", "Friend A", PersonRole.FRIEND))
        val tags = Tagger.tag(entry("a", 1, "friend a probably thinks I never listen. It's my fault."), null, people)
        assertEquals(listOf("Friend A"), tags.people)
        assertTrue("mind-reading" in tags.traps)
        assertTrue("self-blame" in tags.traps)
    }

    @Test fun parseTagsKeepsOnlyKnownValues() {
        val raw = "Sure! {\"emotions\":[\"Anxious\",\"bored\"],\"themes\":[\"work-stress\",\"space\"],\"traps\":[],\"tone\":\"tense\"} done"
        val tags = assertNotNull(ModelText.parseTags(raw))
        assertEquals(listOf("anxious"), tags.emotions)
        assertEquals(listOf("work-stress"), tags.themes)
        assertEquals(Tone.TENSE, tags.tone)
        assertTrue(tags.byModel)
        assertNull(ModelText.parseTags("no json here"))
        assertNull(ModelText.parseTags("{\"emotions\": [\"anxious\""))
    }

    @Test fun reflectionCheckEnforcesOneQuestionAndRules() {
        val good = "You noticed the evening felt rushed. Naming the need for quiet is the first step. What small request could help tomorrow?"
        assertEquals(good, ModelText.checkReflection("\"$good\""))
        assertNull(ModelText.checkReflection("Too short?"))
        assertNull(ModelText.checkReflection("$good And another one?"))
        assertNull(ModelText.checkReflection("You wrote about a hard day and it sounds toxic to me honestly. What will you do next?"))
        assertNull(ModelText.checkReflection("You noticed the evening felt rushed and noisy. That is a useful thing to know about yourself."))
    }

    @Test fun modelCanRaiseButNotLowerSafety() {
        assertEquals(Safety.Level.URGENT, ModelText.combineSafety(Safety.Level.NONE, ModelText.parseSafety("URGENT.")))
        assertEquals(Safety.Level.URGENT, ModelText.combineSafety(Safety.Level.URGENT, ModelText.parseSafety("NONE")))
        assertEquals(Safety.Level.SUPPORT, ModelText.combineSafety(Safety.Level.SUPPORT, ModelText.parseSafety("gibberish")))
    }

    @Test fun patternsFindThemeStressAndAreOfferedOnce() {
        var s = JournalState()
        val today = 100L
        listOf(
            entry("1", 95, "work deadline", stress = 5),
            entry("2", 96, "work meeting", stress = 5),
            entry("3", 97, "the boss again", stress = 4),
            entry("4", 98, "nice walk", stress = 1),
            entry("5", 99, "quiet evening reading", stress = 1),
        ).forEach { e -> s = Journal.addEntry(s, e.copy(tags = Tagger.tag(e, null, emptyList()))) }
        s = Patterns.apply(s, byId, today)
        val fact = s.profile.facts.firstOrNull { it.id == "pattern:theme-stress-high:work-stress" }
        assertNotNull(fact)
        assertEquals(FactSource.PATTERN, fact.source)
        assertEquals(FactStatus.NEW, fact.status)

        s = ProfileLogic.setFactStatus(s, fact.id, FactStatus.REMOVED)
        s = Patterns.apply(s, byId, today)
        assertEquals(1, s.profile.facts.count { it.id == fact.id })
        assertEquals(FactStatus.REMOVED, s.profile.facts.first { it.id == fact.id }.status)
    }

    @Test fun patternsNoticeHelpfulPractices() {
        var s = JournalState()
        s = Journal.logPractice(s, PracticeLog("slow-breathing", 90, 1, helped = 5))
        s = Journal.logPractice(s, PracticeLog("slow-breathing", 91, 2, helped = 4))
        val found = Patterns.find(s, byId, 92)
        assertTrue(found.any { it.id == "pattern:practice-helps:slow-breathing" })
    }

    @Test fun settingsSurviveRoundTrip() {
        val s = JournalState(settings = Settings(useOnDeviceModel = false))
        assertEquals(s, Journal.decode(Journal.encode(s)))
        assertTrue(Journal.decode("{}").settings.useOnDeviceModel)
    }
}
