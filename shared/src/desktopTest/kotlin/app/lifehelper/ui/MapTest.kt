package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import app.lifehelper.core.ConnectionWeb
import app.lifehelper.core.Entry
import app.lifehelper.core.EntryTags
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.JournalLink
import app.lifehelper.core.JournalState
import app.lifehelper.core.Person
import app.lifehelper.core.PersonRole
import app.lifehelper.core.PracticeLog
import app.lifehelper.core.Profile
import app.lifehelper.core.Tone
import app.lifehelper.core.WebItem
import app.lifehelper.core.WebItemKind
import app.lifehelper.data.Repo
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The PC's Map screen: drawn at several window sizes, and used with a mouse. Pictures go to build/screens. */
class MapTest {
    private val pc = object : TestPc() {
        @Composable override fun notesAbout(links: List<JournalLink>): List<NotePeek> =
            links.map { NotePeek(it.day, "I said I was fine and then went quiet for an hour. I think I wanted to be asked twice.", it.noteTitle!!) {} }
    }

    @BeforeTest fun data() = startWith { sample() }

    @AfterTest fun clear() {
        Repo.update { JournalState() }
        resetPlaces()
    }

    private fun sample(more: Int = 0): JournalState {
        val today = Repo.today()
        val checks = (0L..69L).flatMap { ago ->
            val d = today - ago
            listOfNotNull(
                if (ago % 3 == 0L) FeelingCheck("p$ago", d, if (ago % 12 == 0L) 1200 else 700, d * 1000, if (ago % 12 == 0L) 50 else -30, if (ago % 12 == 0L) -50 else 45 + (ago % 5).toInt() * 6, tags = listOf("Partner")) else null,
                if (ago % 9 == 1L) FeelingCheck("q$ago", d, 1100, d * 1000 + 1, 45, -55, tags = listOf("Parent")) else null,
                if (ago % 8 == 2L && ago > 34) FeelingCheck("r$ago", d, 900, d * 1000 + 2, 60, 60, tags = listOf("Friend A")) else null,
                if (ago % 7 == 4L) FeelingCheck("w$ago", d, 960, d * 1000 + 3, 50, if (ago % 2 == 0L) -50 else 30, tags = listOf("Work stress")) else null,
            )
        }
        val saved = listOf("Partner" to PersonRole.PARTNER, "Friend A" to PersonRole.FRIEND, "Parent" to PersonRole.FAMILY) +
            (1..more).map { "Friend ${'B' + it}" to listOf(PersonRole.FRIEND, PersonRole.WORK, PersonRole.FAMILY)[it % 3] }
        val themes = listOf("conflict", "feeling-unheard", "energy", "needs", "after-work", "communication")
        return JournalState(
            feelings = checks,
            profile = Profile(
                people = saved.mapIndexed { i, (n, r) -> Person("$i", n, r) },
                webItems = listOf(WebItem("n1", WebItemKind.NEED, "Quiet time", "0"), WebItem("n2", WebItemKind.NEED, "Being asked first"), WebItem("t1", WebItemKind.TOPIC, "Holidays", "2")),
            ),
            entries = (0..11).map { i ->
                val (name, role) = saved[i % saved.size]
                Entry("e$i", today - 4L * i - 1, i.toLong(), "x", 3, 3, role, name, text = "Long walk, hardly spoke, and it was the best part of the week.", tags = EntryTags(themes = listOf(themes[i % 6], themes[(i + 1) % 6]), tone = if (i % 3 == 0) Tone.TENSE else Tone.WARM))
            },
            journalLinks = (0..5).map { i -> JournalLink("l$i", today - 6L * i - 2, saved[i % saved.size].first, saved[i % saved.size].second, listOf(themes[i]), if (i % 2 == 0) Tone.TENSE else Tone.WARM, noteTitle = "Note $i") },
            practiceLogs = listOf(PracticeLog("slow-breathing", today - 5, 1, 5), PracticeLog("slow-breathing", today - 20, 2, 4)),
        )
    }

    private fun map(name: String, width: Int, height: Int, use: (ImageComposeScene) -> Unit = {}) = drawApp(name, Tab.MAP, width, height, pc, use)

    @Test fun drawsAtEachWindowSize() {
        map("map-1920", 1920, 1040)
        map("map-1440", 1440, 810)
        map("map-1110", 1110, 720)
        map("map-2560", 2560, 1380)
    }

    @Test fun aBusyWebStillFits() {
        Repo.update { sample(more = 9) }
        map("map-busy", 1440, 810)
    }

    @Test fun drawsWithNothingSavedYet() {
        Repo.update { JournalState() }
        map("map-empty", 1600, 900)
    }

    @Test fun eachKindOfBubbleOpens() {
        val web = ConnectionWeb.build(Repo.state.value, Repo.byId, Repo.today())
        ConnectionWeb.Kind.entries.forEach { kind ->
            val node = web.nodes.first { it.kind == kind }
            Navigation.mapNode.value = node.id
            map("map-${kind.name.lowercase()}", 1600, 900)
        }
    }

    @Test fun aClickOpensABubbleAndTheMouseShowsWhatItGoesWith() {
        map("map-clicked", 1920, 1040) { scene ->
            // You are always in the middle.
            scene.click(776f, 540f)
            assertEquals(ConnectionWeb.ME, Navigation.mapNode.value)
        }
    }

    @Test fun slidingBackShowsAnEarlierWeek() {
        map("map-earlier", 1920, 1040) { scene ->
            scene.click(520f, 1000f)
            scene.sendPointerEvent(PointerEventType.Move, Offset(776f, 540f))
        }
    }

    @Test fun theConnectionWebLeadsHereOnABigWindowAndStaysAPageOnASmallerOne() {
        Navigation.insightsPage.value = MePage.WEEK
        drawApp("map-from-web", Tab.TODAY, 1600, 900, pc) { scene ->
            Navigation.request.value = Navigation.Me(MePage.WEB)
            scene.render(700_000_000)
        }
        assertEquals(MePage.WEEK, Navigation.insightsPage.value)
        map("map-unfolded", 840, 900)
        assertEquals(MePage.WEB, Navigation.insightsPage.value)
        assertNotEquals(MePage.WEB, Navigation.mePage.value)
    }
}
