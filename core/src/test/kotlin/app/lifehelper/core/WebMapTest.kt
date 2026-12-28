package app.lifehelper.core

import app.lifehelper.core.ConnectionWeb.Kind
import app.lifehelper.core.ConnectionWeb.Node
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebMapTest {
    private var n = 0
    private val today = 20_000L
    private fun check(day: Long, energy: Int, pleasant: Int, tags: List<String>, minute: Int = 600) =
        FeelingCheck("c${n++}", day, minute, day * 100_000 + n, energy, pleasant, tags = tags)

    private val people = listOf(Person("1", "Partner", PersonRole.PARTNER), Person("2", "Friend A", PersonRole.FRIEND))
    private fun state(checks: List<FeelingCheck>) = JournalState(feelings = checks, profile = Profile(people = people))
    private fun node(id: String, s: JournalState) = ConnectionWeb.build(s, emptyMap(), today).node(id)!!

    /** You, [people] people, and [others] topics, needs and helpers shared out between them. */
    private fun web(people: Int, others: Int): ConnectionWeb.Web {
        val who = (1..people).map { Node("person:$it", "Friend $it", Kind.PERSON, it, listOf("Family", "Friends", "Work")[it % 3]) }
        val rest = (1..others).map { Node("topic:$it", listOf("conflict", "feeling unheard", "Two-minute slow breathing", "energy")[it % 4], listOf(Kind.TOPIC, Kind.NEED, Kind.HELPER)[it % 3], it % 7) }
        val edges = who.map { ConnectionWeb.Edge(ConnectionWeb.ME, it.id, Tone.WARM, 1) } +
            rest.mapIndexed { i, t -> ConnectionWeb.Edge(if (i % 2 == 0 && people > 0) who[i % people].id else ConnectionWeb.ME, t.id, Tone.TENSE, 1) }
        return ConnectionWeb.Web(listOf(Node(ConnectionWeb.ME, "Me", Kind.ME, 9)) + who + rest, edges, emptyList())
    }

    @Test fun bubblesNeverOverlapAndStayInTheWindow() {
        listOf(0 to 0, 1 to 0, 3 to 4, 5 to 9, 8 to 16, 14 to 22).forEach { (p, o) ->
            listOf(660f to 520f, 1000f to 620f, 1500f to 860f, 2100f to 1200f).forEach { (w, h) ->
                val spots = WebMap.place(listOf(web(p, o)), w, h).spots
                assertEquals(p + o + 1, spots.size)
                val all = spots.values.toList()
                all.forEach { s -> assertTrue(s.x - s.r >= 0 && s.y - s.r >= 0 && s.x + s.r <= w && s.y + s.r <= h, "$p people, $o others, $w x $h: $s is outside") }
                for (i in all.indices) for (j in i + 1 until all.size) {
                    val d = hypot(all[i].x - all[j].x, all[i].y - all[j].y)
                    assertTrue(d >= all[i].r + all[j].r, "$p people, $o others, $w x $h: ${spots.keys.toList()[i]} and ${spots.keys.toList()[j]} overlap")
                }
            }
        }
    }

    @Test fun theSameWebAlwaysLandsTheSameWay() =
        assertEquals(WebMap.place(listOf(web(5, 9)), 1300f, 800f).spots, WebMap.place(listOf(web(5, 9)), 1300f, 800f).spots)

    @Test fun aSmallWebHasNoLineBehindABubble() {
        val web = web(3, 4)
        val spots = WebMap.place(listOf(web), 1300f, 800f).spots
        web.edges.forEach { e ->
            val a = spots.getValue(e.from)
            val b = spots.getValue(e.to)
            (spots - e.from - e.to).forEach { (id, c) ->
                val steps = 200
                val nearest = (0..steps).minOf { t -> hypot(a.x + (b.x - a.x) * t / steps - c.x, a.y + (b.y - a.y) * t / steps - c.y) }
                assertTrue(nearest > c.r, "${e.from} to ${e.to} runs behind $id")
            }
        }
    }

    @Test fun placingABusyWebIsQuickEnoughToResizeTheWindow() {
        val busy = web(12, 18)
        WebMap.place(listOf(busy), 1300f, 800f)
        val start = System.nanoTime()
        WebMap.place(listOf(busy), 1310f, 800f)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1_000)
    }

    @Test fun aBubbleFitsItsLongestWord() {
        val small = WebMap.radius(Node("a", "conflict", Kind.TOPIC, 0), 10)
        assertTrue(WebMap.radius(Node("a", "communication", Kind.TOPIC, 0), 10) > small)
        assertTrue(WebMap.radius(Node("b", "Partner", Kind.PERSON, 10), 10) > WebMap.radius(Node("b", "Partner", Kind.PERSON, 1), 10))
    }

    @Test fun lookingBackShowsOnlyWhatWasThereThen() {
        val s = state(listOf(check(today - 30, 0, 60, listOf("Partner")), check(today - 29, 0, 60, listOf("Partner")), check(today - 1, 0, -60, listOf("Partner")), check(today - 1, 0, 60, listOf("Friend A"))))
        val frames = WebMap.history(s, emptyMap(), today)
        assertEquals(5, frames.size)
        assertEquals(today, frames.last().day)
        assertEquals(2, frames.first().web.node("person:partner")!!.weight)
        assertEquals(0, frames.first().web.node("person:friend a")!!.weight)
        assertEquals(3, frames.last().web.node("person:partner")!!.weight)
        assertEquals("Today", WebMap.frameLabel(frames.last(), today))
        assertEquals(1, WebMap.history(state(listOf(check(today - 5, 0, 0, listOf("Partner")))), emptyMap(), today).size)
    }

    @Test fun aPersonSaysHowItFeelsAndWhenItsTense() {
        val evening = 20 * 60
        val checks = (1L..6L).map { check(today - it * 5, -40, 60, listOf("Partner")) } +
            listOf(check(today - 2, 60, -60, listOf("Partner"), evening), check(today - 12, 60, -60, listOf("Partner"), evening))
        val s = state(checks)
        val about = WebMap.about(s, emptyMap(), node("person:partner", s), today)
        assertEquals("8 moments in two months, 2 of them this week", about.counted)
        assertEquals("8 moments in two months, 2 of them that week", WebMap.about(s, emptyMap(), node("person:partner", s), today, lookingBack = true).counted)
        assertEquals("Mostly settled. The tense times mostly come in the evening.", about.felt)
        assertEquals(8, about.checks.size)
        assertTrue("Partner" in assertNotNull(about.question))
    }

    @Test fun whatWasWrittenIsQuotedNewestFirst() {
        val s = JournalState(
            profile = Profile(people = people),
            entries = listOf(
                Entry("a", today - 9, 1, "x", 3, 3, PersonRole.PARTNER, "Partner", text = "First. ".repeat(60)),
                Entry("b", today - 3, 2, "x", 3, 3, PersonRole.PARTNER, "Partner", text = "Second."), Entry("c", today - 2, 3, "x", 3, 3, PersonRole.FRIEND, "Friend A", text = "Not them."),
            ),
            journalLinks = listOf(JournalLink("l", today - 1, "Partner", PersonRole.PARTNER, noteTitle = "Sunday", tone = Tone.WARM)),
        )
        val about = WebMap.about(s, emptyMap(), node("person:partner", s), today)
        assertEquals(listOf(today - 3, today - 9), about.quotes.map { it.day })
        assertTrue(about.quotes[1].text.endsWith("…") && about.quotes[1].text.length <= 171)
        assertEquals(listOf("Sunday"), about.notes.map { it.noteTitle })
    }

    @Test fun someoneWithNothingYetStillHasAQuestion() {
        val s = state(emptyList())
        val about = WebMap.about(s, emptyMap(), node("person:friend a", s), today)
        assertNull(about.counted)
        assertNull(about.felt)
        assertTrue("Friend A" in about.question!!)
        assertNull(WebMap.about(s, emptyMap(), node(ConnectionWeb.ME, s), today).question)
    }
}
