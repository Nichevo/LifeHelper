package app.lifehelper.ui

import androidx.compose.ui.ImageComposeScene
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.JournalState
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.PracticeLog
import app.lifehelper.core.Profile
import app.lifehelper.core.Settings
import app.lifehelper.core.ThoughtRecord
import app.lifehelper.core.Toolkit
import app.lifehelper.core.Unpack
import app.lifehelper.data.Repo
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The PC's Tools screen: drawn at several window sizes, and used with a mouse. Pictures go to build/screens. */
class ToolBenchTest {
    private val pc = TestPc()

    @BeforeTest fun data() = startWith { sample() }

    @AfterTest fun clear() {
        Repo.update { JournalState() }
        resetPlaces()
    }

    private fun sample(): JournalState {
        val today = Repo.today()
        fun at(ago: Long) = (today - ago) * 100_000
        fun log(id: String, ago: Long, helped: Int?) = PracticeLog(id, today - ago, at(ago), helped)
        return JournalState(
            feelings = (0L..40L step 3).map { ago -> FeelingCheck("f$ago", today - ago, 1040, at(ago) + 50, -55, -45, "Drained") } +
                (1L..40L step 3).map { ago -> FeelingCheck("g$ago", today - ago, 700, at(ago) + 60, -40, 50, "Calm", tags = listOf("Outdoors")) },
            practiceLogs = listOf(
                log("self-compassion-break", 6, 5), log("self-compassion-break", 12, 4), log("control-circle", 9, 3), log("control-circle", 15, 2),
                log("slow-breathing", 5, 4), log("slow-breathing", 8, 5), log("slow-breathing", 11, 4), log("thought-check", 21, 2), log("repair-script", 4, 4),
            ),
            unpacks = listOf(
                Unpack("u1", today - 9, at(9), feeling = "Drained", toldMyself = "They must think I don't care", fits = "partly", opposite = "Stay in the room and say one true sentence.", howItWent = "better"),
                Unpack("u2", today - 3, at(3), feeling = "Hurt", opposite = "Ask once, plainly, for what I needed."),
            ),
            thoughtRecords = listOf(ThoughtRecord("t1", today - 7, at(7), feeling = "Anxious", before = 7, thought = "I always get this wrong.", fairer = "I got this one wrong, and said sorry.", after = 4)),
            profile = Profile(people = listOf(Person("1", "Partner", PersonRole.PARTNER))),
            settings = Settings(pinnedTools = listOf("control-circle")),
        )
    }

    private fun tools(name: String, width: Int, height: Int, open: String? = null, need: Need? = null, use: (ImageComposeScene) -> Unit = {}) {
        drawApp(name, Tab.TOOLS, width, height, pc) { scene ->
            if (open != null || need != null) {
                Navigation.toolsNeed.value = need
                Navigation.request.value = if (open != null) Navigation.Practice(open) else Navigation.ToolsHome
                scene.render(700_000_000)
                scene.render(900_000_000)
            }
            use(scene)
        }
    }

    @Test fun drawsAtEachWindowSize() {
        tools("tools-1920", 1920, 1040, Toolkit.UNPACK)
        tools("tools-1440", 1440, 810, Toolkit.UNPACK)
        tools("tools-1110", 1110, 720, Toolkit.UNPACK)
        tools("tools-2560", 2560, 1380, Toolkit.UNPACK)
    }

    @Test fun startsOnWhatFitsTodaysCheckIn() {
        tools("tools-start", 1600, 900)
    }

    @Test fun drawsWithNothingSavedYet() {
        Repo.update { JournalState() }
        tools("tools-empty", 1600, 900)
    }

    @Test fun eachNeedOpensOnItsFirstTool() {
        Need.entries.forEach { n -> tools("tools-need-${n.name.lowercase()}", 1600, 900, need = n) }
    }

    @Test fun eachKindOfToolOpens() {
        listOf("slow-breathing", "control-circle", "tool:thought", "tool:cards", "tool:partner", "tool:worry", "go:patterns", "go:week", "go:people").forEach { id ->
            tools("tools-open-${id.substringAfter(':')}", 1920, 1040, id)
        }
        tools("tools-open-worry-narrow", 1110, 720, "tool:worry")
        tools("tools-open-cards-narrow", 1110, 720, "tool:cards")
        tools("tools-open-cards-wide", 2560, 1380, "tool:cards")
    }

    @Test fun unpackingAFeelingStepByStepSavesIt() {
        tools("tools-unpack-story", 1920, 1040, Toolkit.UNPACK) { scene ->
            scene.tap("Drained")
            scene.tap("Next: the story")
        }
        tools("tools-unpack-facts", 1920, 1040, Toolkit.UNPACK) { scene ->
            scene.tap("Drained")
            scene.tap("Where, when, and who said or did what.")
            scene.type("We ate without talking much.")
            scene.tap("The facts")
            scene.tap("Partly")
        }
    }

    /** Half-written text is still there after a look at another tool, and saving it starts the next one empty. */
    @Test fun aHalfFilledToolIsKeptUntilItIsSaved() {
        val before = Repo.state.value.unpacks.size
        tools("tools-unpack-kept", 1920, 1040, Toolkit.UNPACK) { scene ->
            scene.tap("Where, when, and who said or did what.")
            scene.type("We ate without talking much.")
            scene.tap("Thought record")
            scene.tap("Unpack a feeling")
        }
        tools("tools-unpack-saved", 1920, 1040, Toolkit.UNPACK) { scene ->
            scene.tap("Where, when, and who said or did what.")
            scene.type("We ate without talking much.")
            scene.tap("The facts")
            scene.tap("Save")
            assertEquals("We ate without talking much.", Repo.state.value.unpacks.last().happened)
            scene.tap("Thought record")
            scene.tap("Unpack a feeling")
            scene.tap("Where, when, and who said or did what.")
            scene.type("They rang back.")
            scene.tap("The facts")
            scene.tap("Save")
        }
        assertEquals(before + 2, Repo.state.value.unpacks.size)
        assertEquals("They rang back.", Repo.state.value.unpacks.last().happened)
    }

    @Test fun aThoughtIsLookedAtStepByStep() {
        tools("tools-thought-trap", 1920, 1040, Toolkit.THOUGHT) { scene ->
            scene.tap("The thought")
            scene.tap("\"I always get this wrong.\"")
            scene.type("I always ruin it, they must be sick of me.")
            scene.tap("Trap")
        }
        listOf("Feeling", "Evidence", "Fairer").forEach { step ->
            tools("tools-thought-${step.lowercase()}", 1920, 1040, Toolkit.THOUGHT) { scene -> scene.tap(step) }
        }
    }

    @Test fun ratingASkillLogsItOnceAndItCanBeTakenBack() {
        val before = Repo.state.value.practiceLogs.size
        tools("tools-rated", 1600, 900, "self-compassion-break") { scene ->
            scene.tap("Quite a bit") // 4
            assertEquals(4, Repo.state.value.practiceLogs.last().helped)
            scene.tap("A lot") // 5, in its place
            assertEquals(before + 1, Repo.state.value.practiceLogs.size)
            assertEquals(5, Repo.state.value.practiceLogs.last().helped)
        }
        tools("tools-taken-back", 1600, 900, "five-senses") { scene ->
            scene.tap("A lot")
            assertEquals("five-senses", Repo.state.value.practiceLogs.last().practiceId)
            scene.tap("I didn't do it, take it back")
        }
        assertEquals(before + 1, Repo.state.value.practiceLogs.size)
    }

    @Test fun searchFindsToolsUnderEveryNeed() {
        tools("tools-search", 1600, 900) { scene ->
            scene.tap("The search box") { it.startsWith("Search ") }
            scene.type("repair")
        }
    }

    @Test fun pickingANeedAndAToolOpensThemBesideTheList() {
        tools("tools-picked", 1600, 900) { scene ->
            scene.tap(Need.CONNECT.title)
            assertEquals(Need.CONNECT, Navigation.toolsNeed.value)
            scene.tap("Soft start-up rewrite")
        }
        assertEquals("soft-startup", Repo.state.value.settings.recentTools.first())
    }

    @Test fun aPageShownHereMovesToItsOwnTabInASmallerWindow() {
        tools("tools-patterns-unfolded", 840, 900, "go:patterns")
        assertEquals(MePage.PATTERNS, Navigation.insightsPage.value)
    }
}
