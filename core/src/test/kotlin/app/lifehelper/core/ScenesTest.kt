package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScenesTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }
    private val scenes = library.filter { it.axis != null }

    private fun scene(axis: Axis, setting: Setting, n: Int = 0, format: Format = Format.THIS_OR_THAT) =
        scenes.filter { it.axis == axis && it.setting == setting && it.format == format && !it.imagined }[n]

    private fun pick(s: JournalState, item: LibraryItem, first: Boolean, day: Long) =
        ProfileLogic.answerQuickQuestion(s, item, listOf(item.choices[if (first) 0 else 1]), day)

    @Test fun libraryHasScenesAcrossSettings() {
        assertEquals(emptyList(), Library.validate(library))
        assertTrue(scenes.size >= 60, "scenes: ${scenes.size}")
        Axis.entries.forEach { axis ->
            val settings = scenes.filter { it.axis == axis }.groupingBy { it.setting }.eachCount().filterValues { it >= 2 }
            assertTrue(settings.size >= 3, "$axis is asked in too few settings: $settings")
        }
        val imagined = scenes.count { it.imagined }
        assertTrue(imagined in 8..scenes.size / 4, "imagined: $imagined")
        assertTrue(scenes.all { it.area?.lifestyle == true && it.id.startsWith(ProfileLogic.LIFESTYLE_PREFIX) })
    }

    @Test fun everyQuickQuestionReadsLikeAScene() {
        // The old one-liners ("Cook or order in?") are gone: each question now sets up a moment or asks it plainly.
        val quick = library.filter { it.type == ItemType.QUICK_QUESTION }
        val bare = quick.filter { it.text.length < 20 && it.format != Format.GRID }
        assertTrue(bare.size <= 3, "still bare: ${bare.map { it.id }}")
    }

    @Test fun firstAnswerOnAnAxisHasNoGuess() {
        val s = pick(JournalState(), scene(Axis.FAMILIAR_NEW, Setting.EVERYDAY), true, 10)
        assertTrue(Scenes.guesses(s, byId).isEmpty())
        assertNull(Scenes.latestToday(s, byId, 10))
    }

    @Test fun sameDayAnswersDontFeedTheGuess() {
        var s = pick(JournalState(), scene(Axis.FAMILIAR_NEW, Setting.EVERYDAY, 0), true, 10)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.EVERYDAY, 1), false, 10)
        assertTrue(Scenes.guesses(s, byId).isEmpty(), "a guess must only use what was known the day before")
    }

    @Test fun aWrongGuessIsRevealedAndSteersTheNextQuestion() {
        var s = pick(JournalState(), scene(Axis.FAMILIAR_NEW, Setting.EVERYDAY, 0), true, 10)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.EVERYDAY, 1), true, 11)
        val surprise = scene(Axis.FAMILIAR_NEW, Setting.MAKING)
        s = pick(s, surprise, false, 12)

        val guesses = Scenes.guesses(s, byId)
        assertEquals(listOf(Scenes.Outcome.RIGHT, Scenes.Outcome.WRONG), guesses.map { it.outcome })
        val (item, g) = assertNotNull(Scenes.latestToday(s, byId, 12))
        assertEquals(surprise.id, item.id)
        val line = Scenes.reveal(item, g)
        assertTrue(line.contains(surprise.choices[0]) && line.contains("surprised"), line)
        assertEquals(Scenes.Tally(1, 0, 1), Scenes.tally(guesses))

        assertEquals(setOf("axis:FAMILIAR_NEW"), Scenes.openMisses(s, byId, 13))
        val next = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 13, lifestyle = true))
        assertEquals(Axis.FAMILIAR_NEW, next.axis)

        // Answering another one settles the miss.
        s = pick(s, next, false, 13)
        assertTrue(Scenes.openMisses(s, byId, 14).isEmpty())
    }

    @Test fun dependsCountsAsHalfRight() {
        var s = pick(JournalState(), scene(Axis.QUIET_LIVELY, Setting.EVERYDAY), true, 10)
        val item = scene(Axis.QUIET_LIVELY, Setting.SHARED)
        s = ProfileLogic.answerQuickQuestion(s, item, listOf("Depends"), 11)
        assertEquals(Scenes.Outcome.CLOSE, Scenes.guesses(s, byId).single().outcome)
        assertTrue(Scenes.openMisses(s, byId, 12).isEmpty())
    }

    @Test fun answersThatDependOnTheSettingBecomeALineToKeepOrRemove() {
        var s = JournalState()
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.ARRANGING, 0), true, 1)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.ARRANGING, 1), true, 2)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.SHARED, 0), false, 3)
        assertTrue(Scenes.splits(s, byId).isEmpty(), "one answer in a setting is not enough")
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.SHARED, 1), false, 4)

        val split = Scenes.splits(s, byId).single()
        assertEquals(Setting.ARRANGING, split.low)
        assertEquals(Setting.SHARED, split.high)
        assertEquals(
            "You lean towards the familiar when you're the one arranging it, and towards something new when you're sharing it with others.",
            split.text,
        )

        s = Scenes.afterAnswer(s, byId, 4)
        val fact = s.profile.facts.single { it.id == split.id }
        assertEquals(FactStatus.NEW, fact.status)
        assertEquals(FactSource.PATTERN, fact.source)

        // Removed stays removed.
        s = ProfileLogic.setFactStatus(s, split.id, FactStatus.REMOVED)
        s = Scenes.afterAnswer(s, byId, 5)
        assertEquals(FactStatus.REMOVED, s.profile.facts.single { it.id == split.id }.status)
    }

    @Test fun answersThatAgreeEverywhereMakeNoSplit() {
        var s = JournalState()
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.ARRANGING, 0), true, 1)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.ARRANGING, 1), true, 2)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.SHARED, 0), true, 3)
        s = pick(s, scene(Axis.FAMILIAR_NEW, Setting.SHARED, 1), true, 4)
        assertTrue(Scenes.splits(s, byId).isEmpty())
    }

    @Test fun lensQuestionsAreGuessedFromTheLensReading() {
        // Three spectrums that feed the same lens the same way round.
        val trio = library.filter { it.format == Format.SPECTRUM && it.lenses.size == 1 && !it.lenses[0].reverse && it.area?.lifestyle == false }
            .groupBy { it.lenses[0].dim }.values.first { it.size >= 3 }
        var s = JournalState()
        s = ProfileLogic.answerSpectrum(s, trio[0], 10, 10, 10, 1)
        s = ProfileLogic.answerSpectrum(s, trio[1], 12, 12, 12, 2)
        s = ProfileLogic.answerSpectrum(s, trio[2], 90, 90, 90, 5)
        val g = Scenes.guesses(s, byId).single { it.questionId == trio[2].id }
        assertTrue(g.guessed < 30, "guessed ${g.guessed}")
        assertEquals(Scenes.Outcome.WRONG, g.outcome)
        assertTrue(Scenes.openMisses(s, byId, 6).isNotEmpty())
    }

    @Test fun questionsWidenAfterThreeFromOneArea() {
        val food = library.filter { it.area == ProfileArea.FOOD && it.axis == null && it.lenses.isEmpty() && it.format == Format.THIS_OR_THAT }
        assertTrue(food.size >= 1)
        val foodAny = library.filter { it.area == ProfileArea.FOOD && it.axis == null && it.lenses.isEmpty() }
        var s = JournalState()
        foodAny.take(3).forEachIndexed { i, q -> s = ProfileLogic.answerQuickQuestion(s, q, listOf(q.choices[0]), i + 1L) }
        val next = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 10, lifestyle = true))
        assertNotEquals(ProfileArea.FOOD, next.area)
    }

    @Test fun imaginedScenesComeNowAndThen() {
        val dream = scenes.first { it.imagined }
        var s = ProfileLogic.answerQuickQuestion(JournalState(), dream, listOf(dream.choices[0]), 1)
        repeat(Scenes.IMAGINED_EVERY - 1) { d ->
            val next = assertNotNull(ProfileLogic.nextQuickQuestion(s, library, 2L + d, lifestyle = true))
            assertFalse(next.imagined, "an imagined scene came back too soon: ${next.id}")
            s = ProfileLogic.answerQuickQuestion(s, next, listOf(next.choices.firstOrNull() ?: "Depends"), 2L + d)
        }
    }
}
