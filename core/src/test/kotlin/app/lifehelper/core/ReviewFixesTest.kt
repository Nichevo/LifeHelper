package app.lifehelper.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One test for each problem found in the full review of December 2026. */
class ReviewFixesTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }

    private fun entry(id: String, day: Long, prompt: String = "bids-001", mood: Int = 3, stress: Int = 3, text: String = "", choice: String? = null) =
        Entry(id = id, day = day, createdAt = day * 1000, promptId = prompt, mood = mood, stress = stress, text = text, choice = choice)

    private fun check(id: String, day: Long, energy: Int = 50, pleasant: Int = -50, word: String? = null, underneath: String? = null, tags: List<String> = emptyList()) =
        FeelingCheck(id, day, 600, day * 1000, energy, pleasant, word = word, underneath = underneath, tags = tags)

    private fun emotions(text: String) = Tagger.tag(entry("a", 1, text = text), null, emptyList()).emotions
    private fun emotions(prompt: String, choice: String) = Tagger.tag(entry("a", 1, prompt, choice = choice), byId.getValue(prompt), emptyList()).emotions

    // ---- Safety ----

    @Test fun safetyCatchesOtherWordingsAndCurlyApostrophes() {
        listOf("I keep thinking about killing myself", "They'd be better off without me", "I don\u2019t want to live like this", "I was hurting myself again")
            .forEach { assertEquals(Safety.Level.URGENT, Safety.check(it), it) }
        listOf("He won\u2019t let me see my friends", "I'm scared of my partner", "She hit me that night")
            .forEach { assertEquals(Safety.Level.SUPPORT, Safety.check(it), it) }
    }

    @Test fun safetyIgnoresEverydayPhrasesButNotWhatComesWithThem() {
        assertEquals(Safety.Level.NONE, Safety.check("It hit me that I was just tired"))
        assertEquals(Safety.Level.NONE, Safety.check("I'm hopeless at cooking"))
        assertEquals(Safety.Level.SUPPORT, Safety.check("It hit me later: he hit me and I said nothing"))
    }

    // ---- Tags ----

    @Test fun commonWordsAreNotReadAsFeelings() {
        listOf("I sat down with a cup of tea", "We had to slow down", "The time alone was great", "I crossed the road and it was cross-country", "low pressure all day")
            .forEach { assertEquals(emptyList(), emotions(it), it) }
        assertEquals(listOf("sad"), emotions("I felt really down after lunch"))
        assertEquals(listOf("sad"), emotions("I'm a bit low"))
        assertEquals(listOf("lonely"), emotions("I felt so alone"))
        assertEquals(emptyList(), emotions("I didn't feel down"))
    }

    @Test fun tappedChoicesOnlyCountAsFeelingsWhenAFeelingWasAsked() {
        assertEquals(emptyList(), emotions("rel-work-4", "Written down"))
        assertEquals(emptyList(), emotions("nvc-needs-2", "Fun"))
        assertEquals(emptyList(), emotions("rel-nvc-6", "Tired"))
        assertEquals(listOf("sad"), emotions("mind-emotion-1", "Low"))
        assertEquals(listOf("happy"), emotions("self-mind-2", "Content"))
        assertEquals(listOf("lonely"), emotions("eft-softer-2", "Feeling alone"))
    }

    @Test fun thinkingTrapsReadCurlyApostrophes() {
        assertTrue("catastrophising" in ThinkingTraps.suggest("I can\u2019t cope"))
    }

    // ---- Patterns ----

    @Test fun nothingUnderneathIsNotAPattern() {
        val s = JournalState(feelings = (1..4).map { check("$it", 100, word = "Angry", underneath = Feelings.NOTHING_UNDERNEATH) })
        assertTrue(Patterns.find(s, byId, 100).none { it.id.startsWith("pattern:under") })
        assertNull(WeeklyReview.build(s, byId, 100).underneath)
        val hurt = JournalState(feelings = (1..4).map { check("$it", 100, word = "Angry", underneath = "Hurt") })
        assertTrue(Patterns.find(hurt, byId, 100).any { it.id == "pattern:under:angry:hurt" })
    }

    @Test fun oneLandedPromptIsNotAPatternAndOldWeeksStayEmpty() {
        val one = JournalState(entries = listOf(entry("a", 100).copy(landed = true)))
        assertTrue(Patterns.find(one, byId, 100).none { it.id.startsWith("pattern:approach") })
        val three = JournalState(entries = (0..2).map { entry("$it", 98L + it).copy(landed = true) })
        val living = Patterns.living(Patterns.apply(three, byId, 100), byId, 100).single()
        assertEquals(1, living.held)
    }

    @Test fun entriesAboutYourselfReadProperly() {
        val s = JournalState(entries = (1..3).map { entry("$it", 100).copy(personRole = PersonRole.SELF, tags = EntryTags(tone = Tone.WARM)) })
        assertTrue(Patterns.find(s, byId, 100).any { it.text == "Check-ins about yourself are mostly warm lately." })
    }

    // ---- Mood and stress ----

    @Test fun answersWithoutACheckInDontInventMoodOrStress() {
        val e = entry("a", 100).copy(moodKnown = false, stressKnown = false)
        val s = JournalState(entries = listOf(e))
        assertNull(Feelings.dayMood(s, 100))
        assertNull(Feelings.dayStress(s, 100))
        assertNull(Journal.moodToday(s, 100))
        assertNull(WidgetSummary.build(s, library, 100).avgStress)
        assertEquals(s, Journal.decode(Journal.encode(s)))
        // Entries saved before this was recorded still count.
        assertEquals(3.0, Feelings.dayStress(JournalState(entries = listOf(entry("b", 100))), 100))
    }

    // ---- Widgets, reminders and the weekly review ----

    @Test fun aFollowUpDoesNotCountAsTodaysAnswer() {
        val s = JournalState(entries = listOf(entry("a", 95), entry("b", 100).copy(followUpOf = "a")))
        assertFalse(WidgetSummary.build(s, library, 100).checkedIn)
        assertNotNull(WidgetSummary.build(s, library, 100).promptId)
        // The evening reminder is about any of the day's questions, and a follow-up is one of them.
        assertFalse(ReminderPlan.shouldShow(ReminderKind.EVENING, s, 100))
    }

    @Test fun widgetShowsTheWordingTheAppOpensWith() {
        val first = library.first { it.id == WidgetSummary.build(JournalState(), library, 100).promptId }
        val item = first.copy(variants = listOf("Another wording"))
        val s = JournalState(entries = listOf(entry("a", 10, item.id)))
        assertEquals("Another wording", WidgetSummary.build(s, listOf(item), 100).promptText)
    }

    @Test fun widgetAveragesMatchTheWeekTab() {
        val s = JournalState(feelings = listOf(check("a", 99, 50, -50), check("b", 99, 50, -50), check("c", 99, 50, -50), check("d", 100, -50, 50)))
        val days = (94L..100L).mapNotNull { Feelings.dayStress(s, it) }
        assertEquals(days.average(), WidgetSummary.build(s, library, 100).avgStress)
        assertEquals(2, Journal.daysCheckedInThisWeek(s, 100))
    }

    @Test fun aLateReviewBelongsToTheWeekJustGone() {
        fun end(y: Int, m: Int, d: Int) = LocalDate.ofEpochDay(WeeklyReview.noteWeekEnd(LocalDate.of(y, m, d).toEpochDay()))
        val sunday = LocalDate.of(2026, 12, 20)
        assertEquals(sunday, end(2026, 12, 20))
        assertEquals(sunday, end(2026, 12, 21))
        assertEquals(sunday, end(2026, 12, 22))
        assertEquals(sunday.plusDays(7), end(2026, 12, 23))
    }

    @Test fun aReminderLostToARestartIsCaughtUpOnce() {
        val s = ReminderSettings()
        val morning = s.reminders.first { it.kind == ReminderKind.MORNING }
        val due = LocalDateTime.of(2026, 12, 9, 8, 30)
        val now = due.plusMinutes(5)
        val yesterday = due.minusDays(1).plusMinutes(3)
        assertEquals(due, ReminderPlan.nextOrMissed(morning, s, now, yesterday))
        assertEquals(due.plusDays(1), ReminderPlan.nextOrMissed(morning, s, now, now.minusMinutes(1)))
        assertEquals(due.plusDays(1), ReminderPlan.nextOrMissed(morning, s, due.plusHours(3), yesterday))
        assertFalse(ReminderPlan.alreadyFired(morning, s, now, yesterday))
        assertTrue(ReminderPlan.alreadyFired(morning, s, now, now.minusMinutes(1)))
        // Moving a reminder a little later the same day still lets it come.
        assertFalse(ReminderPlan.alreadyFired(morning.copy(minute = 8 * 60 + 40), s, due.plusMinutes(11), now))
    }

    // ---- Questions ----

    @Test fun questionsInARowChangeFormat() {
        val item = { f: Format, n: Int -> LibraryItem("q-$f-$n", ItemType.QUICK_QUESTION, "?", Track.SELF, "x", area = ProfileArea.VALUES, format = f, choices = listOf("a", "b")) }
        val lib = (1..3).flatMap { listOf(item(Format.THIS_OR_THAT, it), item(Format.SPECTRUM, it)) }
        var s = JournalState()
        val formats = mutableListOf<Format?>()
        while (true) {
            val q = ProfileLogic.nextQuickQuestion(s, lib, 100, more = true) ?: break
            formats += q.format
            s = if (q.format == Format.SPECTRUM) ProfileLogic.answerSpectrum(s, q, 30, 30, 30, 100) else ProfileLogic.answerQuickQuestion(s, q, listOf("a"), 100)
        }
        assertEquals(6, formats.size)
        assertTrue(formats.zipWithNext().all { (a, b) -> a != b }, "$formats")
    }

    @Test fun aSentQuestionCanGoBackOnTheListUntilItIsAnswered() {
        val q = library.first { PartnerQuestions.canShare(it) }
        var s = PartnerQuestions.markSent(PartnerQuestions.add(JournalState(), listOf(q), 1), listOf(q.id), 1)
        assertNull(PartnerQuestions.unsend(s, q.id).partnerQuestions.single().sentDay)
        s = PartnerQuestions.answer(s, q.id, q.choices.take(1), null, 2)
        assertEquals(1, PartnerQuestions.unsend(s, q.id).partnerQuestions.single().sentDay)
    }

    @Test fun namesKeepTheirCapitalsInTheReading() {
        val feelings = (1L..12L).map { d ->
            if (d % 2 == 0L) check("$d", 80 + d, -50, 60, tags = listOf("Friend A")) else check("$d", 80 + d, 60, -60)
        }
        val line = Reading.build(JournalState(feelings = feelings), byId, 100).first { it.key == "helps" }
        assertTrue("Friend A" in line.text, line.text)
        assertEquals("slept badly", Feelings.tagText("Slept badly"))
    }
}
