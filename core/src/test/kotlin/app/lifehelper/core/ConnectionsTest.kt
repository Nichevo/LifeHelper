package app.lifehelper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectionsTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }
    private val today = 200L

    /** Answers spectrum questions about [dim], again if there are too few, so the dot lands at [value]. */
    private fun answer(s: JournalState, dim: String, value: Int, times: Int = 2, from: Long = 150): JournalState {
        val items = library.filter { i -> i.format == Format.SPECTRUM && i.lenses.any { it.dim == dim && it.weight >= 0.7 } }
        assertTrue(items.isNotEmpty(), "no spectrum question for $dim")
        return (0 until times).fold(s) { acc, n ->
            val item = items[n % items.size]
            val v = if (item.lenses.first { it.dim == dim }.reverse) 100 - value else value
            ProfileLogic.answerSpectrum(acc, item, v, v, v, from + n)
        }
    }

    private fun hogan(s: JournalState, key: String, band: HoganBand) = Hogan.setBand(s, key, band, 150)
    private fun view(s: JournalState, topic: String) = Connections.views(s, byId, today).firstOrNull { it.topic.id == topic }

    @Test fun topicsPointAtRealSpectrums() {
        Connections.topics.forEach { t ->
            t.members.forEach { assertNotNull(Lenses.byId[it.dim], it.dim) }
            assertTrue(t.core.map { Lenses.byId.getValue(it.dim).lens }.distinct().size >= 2, t.id)
            assertEquals(t.members.size, t.members.map { it.dim }.distinct().size, t.id)
        }
        assertEquals(Connections.topics.size, Connections.byId.size)
    }

    @Test fun nothingShowsUntilTwoProfilesHaveLooked() {
        assertTrue(Connections.views(JournalState(), byId, today).isEmpty())
        assertTrue(Connections.portraits(JournalState(), byId, today).isEmpty())
        // One Hogan scale also feeds the Big Five. That is the same result twice, not two profiles agreeing.
        assertTrue(Connections.views(hogan(JournalState(), "hpi.sociability", HoganBand.HIGH), byId, today).isEmpty())
    }

    @Test fun profilesThatAgreeSaySo() {
        val s = hogan(answer(JournalState(), "b5.sens", 85), "hpi.adjustment", HoganBand.LOW)
        val v = view(s, "stress")!!
        // A low adjustment score means feeling pressure keenly, so it is flipped onto the topic's scale.
        assertEquals(75, v.readings.first { it.key == "hogan.adjustment" }.value)
        assertEquals(Connections.Together.AGREE, v.together)
        assertNull(v.gap)
        assertEquals("Both lean towards feeling it strongly.", v.line)
    }

    @Test fun profilesThatPullApartGiveAGapAndSteerTheNextQuestion() {
        val s = hogan(answer(JournalState(), "conf.timing", 90), "hds.reserved", HoganBand.HIGH_RISK)
        val gap = Connections.nextGap(s, byId, today)!!
        assertEquals("retreat", gap.topic.id)
        assertEquals(setOf("conf.timing", "hogan.reserved"), setOf(gap.a.key, gap.b.key))
        assertTrue("Hogan: reserved points towards stepping back first." in gap.text(), gap.text())
        // The last answer was already about it, so something else comes first; after that, the gap does.
        val other = ProfileLogic.nextQuickQuestion(s, library, today)!!
        assertFalse(Connections.helps(other, gap))
        val moved = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-kind-voice"), 50, 50, 50, today - 1)
        val next = ProfileLogic.nextQuickQuestion(moved, library, today)!!
        assertTrue(Connections.helps(next, gap), next.id)
        assertEquals("Your profiles disagree about when things get hard with someone. This one helps settle it.", Connections.reasonFor(next, gap))
        assertNull(Connections.reasonFor(byId.getValue("qq-lens-kind-voice"), gap))
    }

    @Test fun oneThinAnswerIsNotADisagreement() {
        val s = hogan(answer(JournalState(), "conf.timing", 90, times = 1), "hds.reserved", HoganBand.HIGH_RISK)
        assertNull(view(s, "retreat")!!.gap)
    }

    @Test fun aLowRankedStrengthDoesNotContradictAnything() {
        val keys = StrengthsFinder.themes.map { it.key }.filter { it != "command" } + "command"
        var s = JournalState(profile = Profile(themeRanks = keys, themesDay = 150))
        s = hogan(s, "hpi.ambition", HoganBand.HIGH)
        assertNull(view(s, "lead")!!.gap)
    }

    @Test fun settlingPicksASideAndNudgesTheOther() {
        val before = hogan(answer(JournalState(), "conf.timing", 90), "hds.reserved", HoganBand.HIGH_RISK)
        val gap = Connections.nextGap(before, byId, today)!!
        val answers = listOf(gap.a, gap.b).first { it.key == "conf.timing" }
        val s = Connections.settle(before, gap, answers, today)
        assertNull(Connections.nextGap(s, byId, today))
        val v = view(s, "retreat")!!
        assertEquals(Connections.Together.SETTLED, v.together)
        assertTrue(v.lean < 42, "leans with the one that fits: ${v.lean}")
        val clue = Lenses.clues(s, byId).single { it.source == ClueSource.YOU }
        assertEquals("hogan.reserved", clue.dim)
        assertTrue(Lenses.estimates(s, byId, today).getValue("hogan.reserved").usual < Lenses.estimates(before, byId, today).getValue("hogan.reserved").usual)
        // Settling again replaces the first answer, and it saves and loads.
        val again = Connections.settle(s, gap, null, today + 1)
        assertEquals(1, again.profile.settledTopics.size)
        assertEquals(again, Journal.decode(Journal.encode(again)))
        assertEquals(before, Connections.unsettle(again, "retreat"))
    }

    @Test fun aSettledGapComesBackOnlyIfItStillStands() {
        val s0 = hogan(answer(JournalState(), "conf.timing", 90), "hds.reserved", HoganBand.HIGH_RISK)
        val gap = Connections.nextGap(s0, byId, today)!!
        val depends = Connections.settle(s0, gap, null, today)
        val later = today + Connections.SETTLE_DAYS + 1
        assertTrue(Connections.views(depends, byId, later).first { it.topic.id == "retreat" }.gap == null, "it depends stays settled")
        // The clue from settling fades less than nothing new pulls back, so new answers can reopen it.
        val picked = Connections.settle(s0, gap, listOf(gap.a, gap.b).first { it.key == "conf.timing" }, today)
        val reopened = (0..5).fold(picked) { acc, i -> ProfileLogic.answerSpectrum(acc, byId.getValue("qq-hog-reserved"), 95, 95, 95, later - 6 + i) }
        val item = byId.getValue("qq-hog-reserved")
        if (item.format == Format.SPECTRUM) assertNotNull(Connections.views(reopened, byId, later).first { it.topic.id == "retreat" }.gap)
    }

    @Test fun answersTravelLightlyAndOnlyOnce() {
        val s = answer(JournalState(), "conf.timing", 90, times = 1)
        val all = Lenses.clues(s, byId)
        val own = all.first { it.dim == "conf.timing" }
        val passed = all.single { it.dim == "hogan.reserved" }
        assertTrue(passed.travelled)
        assertEquals(Lens.CONFLICT, passed.borrowedFrom)
        assertEquals(10, passed.value)
        assertEquals(own.weight / 3, passed.weight, 1e-9)
        assertEquals(all.size, all.map { it.origin to it.dim }.distinct().size)
        // They nudge the dot but leave it an early guess with no clues of its own.
        val e = Lenses.estimates(s, byId, today).getValue("hogan.reserved")
        assertEquals(Sureness.EARLY, e.sure)
        assertEquals(0 to 1, e.clues to e.borrowed)
        // They don't make a question look less needed, and aren't listed as the answer's own clues.
        assertEquals(0, Lenses.needScores(s, byId)["hogan.reserved"])
        val q = s.profile.answers.single()
        assertTrue(Lenses.cluesFromAnswer(s, byId, q.questionId, q.day).none { it.travelled })
        assertEquals(listOf("hogan.reserved"), Lenses.passedOnFromAnswer(s, byId, q.questionId, q.day).map { it.dim })
        // Taking the first clue away takes the passed-on one with it, and so does the switch.
        assertTrue(Lenses.clues(Lenses.rejectClue(s, own.id), byId).none { it.dim == "hogan.reserved" })
        assertTrue(Lenses.clues(s.copy(settings = s.settings.copy(answersTravel = false)), byId).none { it.travelled })
        assertTrue(Lenses.clues(Lenses.rejectClue(s, passed.id), byId).none { it.travelled && it.dim == "hogan.reserved" })
    }

    @Test fun borrowedCluesNeverMakeAReadingFirm() {
        val dim = Lenses.byId.getValue("hogan.reserved")
        fun clue(i: Int, from: Lens?) = Clue("c$i", dim.id, 80, 100L + i, ClueSource.QUESTION, "", if (from == null) 1.0 else 0.33, borrowedFrom = from)
        val borrowed = (1..60).map { clue(it, Lens.CONFLICT) }
        assertEquals(Sureness.EARLY, Lenses.estimate(dim, borrowed, emptyList(), today)!!.sure)
        assertEquals(Sureness.SHAPING, Lenses.estimate(dim, borrowed + clue(70, null), emptyList(), today)!!.sure)
        val own = (71..74).map { clue(it, null) }
        assertEquals(Sureness.SHAPING, Lenses.estimate(dim, own, emptyList(), today)!!.sure)
        assertEquals(Sureness.FIRM, Lenses.estimate(dim, own + borrowed.take(6), emptyList(), today)!!.sure)
    }

    @Test fun travellingNeverHidesADisagreement() {
        val s = hogan(answer(JournalState(), "conf.timing", 90), "hds.reserved", HoganBand.HIGH_RISK)
        val off = s.copy(settings = s.settings.copy(answersTravel = false))
        assertEquals(Connections.views(off, byId, today), Connections.views(s, byId, today))
    }

    @Test fun answersThatDependOnWhoStayPut() {
        val s = hogan(answer(JournalState(), "conf.timing", 90), "hds.reserved", HoganBand.HIGH_RISK)
        val settled = Connections.settle(s, Connections.nextGap(s, byId, today)!!, null, today)
        assertTrue(Lenses.clues(settled, byId).none { it.travelled && it.dim == "hogan.reserved" })
    }

    @Test fun checkInsCountAsTheirOwnReading() {
        var s = hogan(JournalState(), "hpi.sociability", HoganBand.HIGH)
        listOf("Time alone" to 60, "Time alone" to 50, "Social time" to -40, "Social time" to -30).forEachIndexed { i, (tag, p) ->
            s = Feelings.add(s, FeelingCheck("f$i", 180L, 600, i.toLong(), 0, p, tags = listOf(tag)))
        }
        val gap = view(s, "recharge")!!.gap!!
        assertEquals("Hogan: sociability points towards getting energy from people. Your check-ins point towards recharging on your own.", gap.text())
        // Siding with the check-ins still works, though they aren't a spectrum of their own.
        val settled = Connections.settle(s, gap, gap.b, today)
        assertEquals("You said recharging on your own is more like you.", Lenses.clues(settled, byId).single { it.source == ClueSource.YOU }.text)
        assertTrue(view(settled, "recharge")!!.line.startsWith("You said recharging on your own is more like you."))
    }

    @Test fun portraitsNameTheirSourcesAndAdmitDisagreement() {
        var s = answer(JournalState(), "b5.sens", 85)
        s = hogan(s, "hpi.adjustment", HoganBand.LOW)
        s = hogan(s, "hds.reserved", HoganBand.HIGH_RISK)
        s = answer(s, "kind.kind", 15)
        val p = Connections.portraits(answer(s, "conf.timing", 10), byId, today).single { it.id == "pressure" }
        assertEquals("Stress tends to land strongly with you. When things get hard with someone, you tend to step back first. You can be hard on yourself afterwards.", p.text)
        assertEquals(listOf("Big Five", "Hogan", "Conflict style", "Self-compassion"), p.sources)
        val apart = answer(s, "conf.timing", 95)
        assertTrue("Your profiles are split between" in Connections.portraits(apart, byId, today).single { it.id == "pressure" }.text)
    }

    @Test fun hiddenProfilesStayOut() {
        val s = hogan(answer(JournalState(), "b5.sens", 85), "hpi.adjustment", HoganBand.LOW)
        assertNull(view(Lenses.setLensOff(s, Lens.BIG_FIVE, true), "stress"))
    }
}

class LivelyWebTest {
    private val library = Library.parse(java.io.File("../app/src/main/assets/library/library.json").readText())
    private val byId = library.associateBy { it.id }
    private val today = 200L
    private val people = listOf(Person("p", "Partner", PersonRole.PARTNER), Person("a", "Friend A", PersonRole.FRIEND))
    private val base = people.fold(JournalState()) { s, p -> ProfileLogic.addPerson(s, p) }

    private var n = 0
    private fun check(s: JournalState, day: Long, pleasant: Int, vararg tags: String, word: String? = null): JournalState {
        n++
        return Feelings.add(s, FeelingCheck("f$n", day, 600, day * 1000 + n, 0, pleasant, word = word, tags = tags.toList()))
    }

    private fun build(s: JournalState) = ConnectionWeb.build(s, byId, today)

    @Test fun checkInsReachTheWeb() {
        var s = check(base, 195, 60, "Partner", "Slept badly")
        s = check(s, 196, -60, "Work stress")
        val web = build(s)
        val partner = web.edges.single { it.to == "person:partner" }
        assertEquals(Tone.WARM to 1, partner.tone to partner.count)
        // Sleeping badly is about you, not your partner.
        assertNull(web.edges.firstOrNull { it.from == "person:partner" && it.to.startsWith("topic:") })
        assertEquals(Tone.TENSE, web.edges.single { it.from == ConnectionWeb.ME && it.to == "role:work" }.tone)
        assertNotNull(web.edges.firstOrNull { it.from == "role:work" && it.to == "topic:work-stress" })
        assertEquals("From 2 check-ins in the last 30 days.", web.basis)
    }

    @Test fun oneCheckInWithTwoPeopleCountsOnceInTheTotal() {
        val web = build(check(base, 195, 60, "Partner", "Friend A"))
        assertEquals("From 1 check-in in the last 30 days.", web.basis)
        assertEquals(1, web.node(ConnectionWeb.ME)!!.weight)
        assertEquals(setOf("person:partner", "person:friend a"), web.edges.map { it.to }.toSet())
    }

    @Test fun changeIsMarkedAndSaidInWords() {
        var s = base
        listOf(150L, 155, 160).forEach { s = check(s, it, -50, "Partner") }
        listOf(180L, 185, 190).forEach { s = check(s, it, 50, "Partner") }
        listOf(181L, 186).forEach { s = check(s, it, -50, "Work", word = "Angry") }
        val web = build(s)
        assertEquals(ConnectionWeb.Change.WARMER, web.node("person:partner")!!.change)
        assertEquals(ConnectionWeb.Change.WARMER, web.edges.single { it.to == "person:partner" }.change)
        assertEquals("Things with Partner feel warmer than before. Most tension sits at work, often around conflict.", web.headline)
        // Once you set the tone yourself, the app stops commenting on it.
        val own = build(ProfileLogic.editLink(s, ConnectionWeb.ME, "person:partner", Tone.MIXED, hidden = false))
        assertNull(own.node("person:partner")!!.change)
        assertFalse("Partner" in own.headline)
    }

    @Test fun quietPeopleFadeInsteadOfVanishing() {
        var s = check(base, 100, 60, "Friend A")
        s = check(s, 101, 60, "Family")
        s = check(s, 199, 10)
        val web = build(s)
        assertTrue(web.node("person:friend a")!!.quiet)
        assertTrue(web.edges.single { it.to == "role:family" }.quiet)
        assertFalse(web.node("person:partner")!!.quiet, "nothing yet is not the same as quiet")
        assertTrue("It's been quiet with" in web.headline)
        // After half a year a group with no one saved goes, and a saved person simply has no link.
        val later = ConnectionWeb.build(s, byId, 300)
        assertNull(later.node("role:family"))
        assertNotNull(later.node("person:friend a"))
    }

    @Test fun answersAboutAGroupGiveItAPlaceWithoutCountingAsMoments() {
        val q = byId.getValue("qq-lens-comm-ask-work")
        val s = ProfileLogic.answerSpectrum(base, q, 90, 90, 90, 198)
        val web = build(s)
        val work = web.edges.single { it.to == "role:work" }
        assertEquals(0, work.count)
        assertNull(work.tone)
        assertEquals("From 1 quick question in the last 30 days.", web.basis)
        // Two friends saved: an answer about friends in general doesn't add a third bubble.
        val two = ProfileLogic.addPerson(base, Person("b", "Friend B", PersonRole.FRIEND))
        val friends = ProfileLogic.answerSpectrum(two, byId.getValue("qq-lens-comm-ask-friend"), 90, 90, 90, 198)
        assertNull(build(friends).node("role:friend"))
    }

    @Test fun youWithThemComparesAGroupWithEverywhereElse() {
        var s = ProfileLogic.answerSpectrum(base, byId.getValue("qq-lens-comm-ask"), 20, 20, 20, 190)
        s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-comm-ask-work"), 90, 90, 90, 191)
        s = ProfileLogic.answerSpectrum(s, byId.getValue("qq-lens-comm-bother-work"), 90, 90, 90, 192)
        s = check(s, 195, -50, "Work stress", "Work", word = "Angry")
        s = check(s, 196, -50, "Work", word = "Frustrated")
        s = Journal.logPractice(s, PracticeLog("slow-breathing", 196, 1, helped = 5))
        s = s.copy(worry = s.worry.copy(ratings = listOf(WorryRating("work-job", 190, 8, 3, 7))))
        val view = WithThem.of(s, byId, build(s).node("role:work")!!, today)!!
        assertEquals("You at work", view.title)
        val talk = view.lines.single { it.title == "How you talk" }
        assertEquals("More direct than you are elsewhere.", talk.text)
        assertFalse(talk.early)
        assertEquals("Conflict, 2 times in two months", view.topic)
        assertEquals(byId.getValue("slow-breathing").title, view.helped)
        assertEquals(listOf("Losing your job or income"), view.worries)
        assertEquals(Tone.TENSE, view.months.last { it.second != null }.second)
        val next = assertNotNull(view.next)
        assertEquals(PersonRole.WORK, ConnectionWeb.roleOf(next))
        assertFalse(next.id in s.profile.answers.map { it.questionId })
    }

    @Test fun youWithThemWorksForAPersonWithNothingYet() {
        val view = WithThem.of(base, byId, build(base).node("person:friend a")!!, today)!!
        assertTrue(view.isEmpty)
        assertEquals("You with Friend A", view.title)
        assertEquals(PersonRole.FRIEND, ConnectionWeb.roleOf(view.next!!))
        assertNull(WithThem.of(base, byId, build(base).node(ConnectionWeb.ME)!!, today))
    }
}
