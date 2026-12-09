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

class WeeklyReviewTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun e(id: String, day: Long, stress: Int, themes: List<String>) =
        Entry(id, day, day * 1000, "bids-001", mood = 3, stress = stress, tags = EntryTags(themes = themes))

    @Test fun reviewCountsTheWeekAndComparesStress() {
        var s = JournalState()
        listOf(e("a", 90, 2, listOf("connection")), e("b", 95, 4, listOf("work-stress")), e("c", 96, 5, listOf("work-stress")), e("d", 97, 3, listOf("body")))
            .forEach { s = Journal.addEntry(s, it) }
        s = Journal.logPractice(s, PracticeLog("control-circle", 96, 1, helped = 5))
        val r = WeeklyReview.build(s, byId, 97)
        assertEquals(3, r.daysAnswered)
        assertEquals(4.0, r.avgStress)
        assertEquals(2.0, r.stressChange)
        assertEquals("work-stress", r.topThemes.first())
        assertEquals(byId["control-circle"]?.title, r.bestPractice)
        assertEquals("control-circle", r.suggestions.first().practiceId)
        assertTrue("higher than the week before" in r.summary)
    }

    @Test fun emptyWeekIsGentle() {
        val r = WeeklyReview.build(JournalState(), byId, 50)
        assertEquals(0, r.entries)
        assertTrue(r.summary.startsWith("No entries"))
    }

    @Test fun modelSummaryCannotInventNumbers() {
        var s = JournalState()
        s = Journal.addEntry(s, e("b", 95, 4, listOf("work-stress")))
        val r = WeeklyReview.build(s, byId, 97)
        assertNotNull(WeeklyReview.checkSummary("You checked in on 1 day this week, and work stress was the main topic. Stress sat at 4.0 out of 5.", r))
        assertNull(WeeklyReview.checkSummary("You checked in on 6 days this week and stress fell a lot, which is great progress overall.", r))
        assertNull(WeeklyReview.checkSummary("How was your week? You checked in once and work stress was the main topic for you.", r))
    }

    @Test fun intentionComesFromRecentNote() {
        var s = Journal.saveWeeklyNote(JournalState(), WeeklyNote(weekEnd = 90, createdAt = 1, intention = "Take the arrival pause"))
        assertEquals("Take the arrival pause", Journal.currentIntention(s, 95))
        assertNull(Journal.currentIntention(s, 120))
        s = Journal.saveWeeklyNote(s, WeeklyNote(weekEnd = 90, createdAt = 2, intention = "Other"))
        assertEquals(1, s.weeklyNotes.size)
        assertEquals(s, Journal.decode(Journal.encode(s)))
    }
}

class ConnectionWebTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun e(id: String, day: Long, tone: Tone, themes: List<String>, name: String? = null, role: PersonRole? = null) =
        Entry(id, day, day * 1000, "bids-001", mood = 3, stress = 3, personName = name, personRole = role,
            tags = EntryTags(themes = themes, tone = tone))

    @Test fun webLinksPeopleTopicsAndFindsGrowth() {
        var s = ProfileLogic.addPerson(JournalState(), Person("p", "Partner", PersonRole.PARTNER))
        listOf(
            e("1", 95, Tone.TENSE, listOf("conflict"), name = "Partner"),
            e("2", 96, Tone.TENSE, listOf("conflict"), name = "Partner"),
            e("3", 97, Tone.WARM, listOf("connection"), name = "Partner"),
            e("4", 98, Tone.WARM, listOf("connection"), role = PersonRole.FRIEND),
        ).forEach { s = Journal.addEntry(s, it) }
        s = Journal.logPractice(s, PracticeLog("slow-breathing", 97, 1, helped = 5))

        val web = ConnectionWeb.build(s, byId, 100)
        assertNotNull(web.node("person:partner"))
        assertNotNull(web.node("role:friend"))
        assertNotNull(web.node("helper:slow-breathing"))
        val conflict = web.edges.first { it.from == "person:partner" && it.to == "topic:conflict" }
        assertEquals(Tone.TENSE, conflict.tone)
        assertEquals(2, conflict.count)
        assertEquals(Tone.MIXED, web.edges.first { it.from == ConnectionWeb.ME && it.to == "person:partner" }.tone)
        val g = web.growth.single()
        assertEquals("soft-startup", g.practiceId)
        assertTrue("Partner" in g.text)
    }

    @Test fun peopleAreGroupedAndCustomGroupsWin() {
        var s = ProfileLogic.addPerson(JournalState(), Person("p", "Partner", PersonRole.PARTNER))
        s = ProfileLogic.addPerson(s, Person("c", "Friend A", PersonRole.FRIEND, category = "Club"))
        s = ProfileLogic.addCategory(s, "Neighbours")
        s = ProfileLogic.addCategory(s, "family")
        s = Journal.addEntry(s, e("1", 99, Tone.WARM, listOf("connection"), role = PersonRole.WORK))
        val web = ConnectionWeb.build(s, byId, 100)
        assertEquals("Partner", web.node("person:partner")?.group)
        assertEquals("Club", web.node("person:friend a")?.group)
        assertEquals("Work", web.node("role:work")?.group)
        assertEquals(setOf("Partner", "Club", "Work"), web.groups().keys)
        assertEquals(listOf("Partner", "Family", "Work", "Friends", "Neighbours", "Club"), ProfileLogic.categories(s))
        val work = web.onlyGroup("Work")
        assertEquals(setOf(ConnectionWeb.ME, "role:work", "topic:connection"), work.nodes.map { it.id }.toSet())
    }

    @Test fun manualItemsAndLinkEdits() {
        var s = ProfileLogic.addPerson(JournalState(), Person("p", "Partner", PersonRole.PARTNER))
        s = ProfileLogic.addWebItem(s, WebItem("n", WebItemKind.NEED, "Quiet time"))
        s = ProfileLogic.addWebItem(s, WebItem("t", WebItemKind.TOPIC, "Holidays", personId = "p"))
        s = Journal.addEntry(s, e("1", 99, Tone.TENSE, listOf("conflict"), name = "Partner"))
        var web = ConnectionWeb.build(s, byId, 100)
        assertTrue(web.node("need:quiet time")!!.manual)
        assertNotNull(web.edges.firstOrNull { it.from == ConnectionWeb.ME && it.to == "need:quiet time" })
        assertNotNull(web.edges.firstOrNull { it.from == "person:partner" && it.to == "topic:holidays" })

        s = ProfileLogic.editLink(s, ConnectionWeb.ME, "person:partner", Tone.WARM, hidden = false)
        s = ProfileLogic.editLink(s, "person:partner", "topic:conflict", null, hidden = true)
        web = ConnectionWeb.build(s, byId, 100)
        val me = web.edges.first { it.to == "person:partner" }
        assertEquals(Tone.WARM, me.tone)
        assertTrue(me.edited)
        assertNull(web.edges.firstOrNull { it.to == "topic:conflict" })

        s = ProfileLogic.editLink(s, ConnectionWeb.ME, "person:partner", null, hidden = false)
        assertEquals(Tone.TENSE, ConnectionWeb.build(s, byId, 100).edges.first { it.to == "person:partner" }.tone)
        s = ProfileLogic.removePerson(s, "p")
        assertTrue(s.profile.webItems.none { it.personId == "p" })
        assertEquals(s, Journal.decode(Journal.encode(s)))
    }

    @Test fun roleOnlyAnswersJoinTheOnlySavedPersonWithThatRole() {
        var s = Journal.addEntry(JournalState(), e("1", 98, Tone.WARM, listOf("connection"), role = PersonRole.PARTNER))
        s = Journal.addEntry(s, e("2", 99, Tone.WARM, listOf("connection"), role = PersonRole.FRIEND))
        s = ProfileLogic.addPerson(s, Person("p", "Partner Name", PersonRole.PARTNER))
        s = ProfileLogic.addPerson(s, Person("a", "Friend A", PersonRole.FRIEND))
        s = ProfileLogic.addPerson(s, Person("b", "Friend B", PersonRole.FRIEND))
        val web = ConnectionWeb.build(s, byId, 100)
        assertNull(web.node("role:partner"))
        assertEquals(1, web.node("person:partner name")?.weight)
        assertNotNull(web.node("role:friend"))
    }

    @Test fun emptyStateGivesJustMe() {
        val web = ConnectionWeb.build(JournalState(), byId, 10)
        assertEquals(listOf(ConnectionWeb.ME), web.nodes.map { it.id })
        assertTrue(web.edges.isEmpty())
    }
}

class LibraryAndBackupTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())

    @Test fun everyPromptApproachHasAReflectionLens() {
        val missing = library.filter { it.type == ItemType.PROMPT }.map { it.approach }.toSet() - Reflections.approaches
        assertEquals(emptySet(), missing)
    }

    @Test fun libraryCoversEveryAreaAndTrack() {
        assertTrue(library.count { it.type == ItemType.PROMPT } >= 60)
        assertTrue(library.count { it.type == ItemType.LEARN } >= 15)
        ProfileArea.entries.forEach { a -> assertTrue(library.count { it.area == a } >= 4, "area $a") }
        Track.entries.forEach { t -> assertTrue(library.any { it.type == ItemType.PROMPT && it.track == t }, "track $t") }
    }

    @Test fun learnCardFollowsFocusAndRests() {
        var s = ProfileLogic.setFocus(JournalState(), setOf(FocusArea.CONFLICT))
        val card = assertNotNull(Learn.pick(s, library, 100))
        assertTrue("conflict" in card.themes)
        s = Journal.markShown(s, card.id, 100)
        assertTrue(Learn.seenToday(s, library, 100))
        val next = assertNotNull(Learn.pick(s, library, 101))
        assertTrue(next.id != card.id)
    }

    @Test fun backupRoundTripsAndRejectsWrongPassphrase() {
        val data = Backup.encrypt("{\"entries\":[]}", "correct horse".toCharArray())
        assertEquals("{\"entries\":[]}", Backup.decrypt(data, "correct horse".toCharArray()))
        kotlin.test.assertFailsWith<Backup.WrongPassphrase> { Backup.decrypt(data, "wrong horse!".toCharArray()) }
        kotlin.test.assertFailsWith<Backup.WrongPassphrase> { Backup.decrypt(byteArrayOf(1, 2, 3), "correct horse".toCharArray()) }
    }
}
