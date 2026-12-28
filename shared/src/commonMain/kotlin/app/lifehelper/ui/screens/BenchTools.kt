package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Feelings
import app.lifehelper.core.Journal
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.Patterns
import app.lifehelper.core.PracticeLog
import app.lifehelper.core.Safety
import app.lifehelper.core.ThinkingTraps
import app.lifehelper.core.Toolkit
import app.lifehelper.core.Tools
import app.lifehelper.data.Repo
import app.lifehelper.ui.BreathingCircle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.LocalToolPanel
import app.lifehelper.ui.Need
import app.lifehelper.ui.SafetyDialog
import app.lifehelper.ui.ToolItem
import app.lifehelper.ui.tappable
import app.lifehelper.ui.theme.Palette
import kotlin.math.roundToInt

// The tools as they look on the PC's Tools screen: one step at a time, with room to write.

// ---- Shared pieces ----

/** True when the tool has only a narrow strip of the window, as in the smallest window that shows this screen. */
private val tight: Boolean @Composable get() = (LocalToolPanel.current ?: 0.dp) < 560.dp

/** Where you are in a tool with several steps. A click goes to that step. */
@Composable
private fun StepBar(steps: List<String>, lit: Int, need: Need, onStep: (Int) -> Unit) {
    // No room for a name under each, so only the one you're on is named.
    val short = tight
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        StepBars(steps, lit, need, named = !short, onStep)
        if (short) Text("Step $lit of ${steps.size}: ${steps[lit - 1].lowercase()}", color = need.ink, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StepBars(steps: List<String>, lit: Int, need: Need, named: Boolean, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        steps.forEachIndexed { i, label ->
            val on = i < lit
            Column(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).semantics { selected = on; contentDescription = label }.tappable { onStep(i) }.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.fillMaxWidth().height(5.dp).background(if (on) need.ink else need.color.copy(alpha = 0.22f), CircleShape))
                if (named) Text(label, color = if (on) need.ink else Palette.Muted, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Ask(text: String, hint: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text, color = Palette.Ink, fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.ExtraBold)
        hint?.let { Text(it, color = Palette.Muted, fontSize = 14.5.sp, lineHeight = 21.sp) }
    }
}

@Composable
private fun Answer(value: String, placeholder: String, need: Need, tall: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().heightIn(min = if (!tall) 90.dp else if (tight) 130.dp else 190.dp), shape = RoundedCornerShape(16.dp),
        placeholder = { Text(placeholder, fontSize = 16.sp) }, textStyle = TextStyle(fontSize = 16.5.sp, lineHeight = 26.sp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = need.color, unfocusedBorderColor = need.color.copy(alpha = 0.45f), cursorColor = need.ink),
    )
}

@Composable
private fun Chip(label: String, on: Boolean, need: Need, onClick: () -> Unit) {
    Text(
        label, color = if (on) Color.White else Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(if (on) need.ink else need.tint).semantics { selected = on }.tappable(onClick).padding(horizontal = 16.dp, vertical = 11.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun Go(label: String, need: Need, enabled: Boolean = true, onClick: () -> Unit) {
    val look = Modifier.clip(CircleShape).background(if (enabled) need.ink else Palette.Line)
    Text(
        label, color = if (enabled) Color.White else Palette.Muted, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
        modifier = (if (enabled) look.tappable(onClick) else look).padding(horizontal = 26.dp, vertical = 15.dp),
    )
}

@Composable
private fun Quiet(label: String, alone: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = Palette.Muted, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(CircleShape).tappable(onClick).padding(start = if (alone) 0.dp else 16.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
    )
}

/** Next, back and skip under one step. [filled] is false while nothing has been put in, when moving on is a skip. */
@Composable
private fun Moves(step: Int, next: String, filled: Boolean, need: Need, onStep: (Int) -> Unit) = Actions {
    Go("Next: $next", need) { onStep(step + 1) }
    if (step > 0) Quiet("Back") { onStep(step - 1) }
    if (!filled) Quiet("Skip this step") { onStep(step + 1) }
}

@Composable
private fun RowScope.Block(label: String, on: Boolean, need: Need, sub: String? = null, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(if (on) need.ink else need.tint).semantics { selected = on }.tappable(onClick)
            .padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(label, color = if (on) Color.White else Palette.Ink, fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        sub?.let { Text(it, color = if (on) Color.White else Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun Blocks(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** Something already written, to look back at while answering about it. */
@Composable
private fun Quoted(label: String, text: String, need: Need) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(need.tint).padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = need.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(text, color = Palette.Ink, fontSize = 15.5.sp, lineHeight = 23.sp)
    }
}

@Composable
private fun SavedNote(title: String, text: String, need: Need, again: String, onAgain: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(need.ink).padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color.White, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text(text, color = need.tint, fontSize = 15.sp, lineHeight = 22.sp)
    }
    Actions { Quiet(again, alone = true, onAgain) }
}

// ---- A skill ----

private val helpedWords = listOf("Not at all", "A little", "Some", "Quite a bit", "A lot")

@Composable
internal fun SkillBench(p: LibraryItem, need: Need, onDone: () -> Unit) {
    var log by remember { mutableStateOf<PracticeLog?>(null) }
    val wide = (LocalToolPanel.current ?: 0.dp) >= 640.dp
    val save = { helped: Int? ->
        val was = log
        val now = PracticeLog(p.id, Repo.today(), System.currentTimeMillis(), helped)
        Repo.update { s -> Journal.logPractice(if (was != null) Journal.unlogPractice(s, was) else s, now) }
        log = now
        onDone()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            p.steps.forEachIndexed { i, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(34.dp).background(need.tint, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = need.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Text(step, color = Palette.Ink, fontSize = 17.sp, lineHeight = 26.sp, modifier = Modifier.weight(1f).padding(top = 4.dp).widthIn(max = 640.dp))
                }
            }
        }
        // The same pace as the steps: in for 4, out for 6.
        if (p.id == "slow-breathing" && wide) Box(Modifier.size(230.dp).clip(RoundedCornerShape(22.dp)).background(Palette.Night)) { BreathingCircle() }
    }
    if (p.id == "slow-breathing" && !wide) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.Night)) { BreathingCircle() }
    Ask(if (log == null) "Done it? How much did it help?" else "Logged. How much did it help?")
    Blocks {
        helpedWords.forEachIndexed { i, w -> Block("${i + 1}", log?.helped == i + 1, need, w) { save(i + 1) } }
    }
    val made = log
    Actions {
        if (made == null) Quiet("Log it without a rating", alone = true) { save(null) }
        else Quiet("I didn't do it, take it back", alone = true) {
            Repo.update { Journal.unlogPractice(it, made) }
            log = null
        }
    }
    Hint(if (made != null) "What you say here shapes what the app offers you." else "Based on ${Patterns.approachLabel(p.approach)}. ${p.source.orEmpty()}")
}

// ---- An idea ----

@Composable
internal fun IdeaBench(card: LibraryItem) {
    Text(card.text, color = Palette.Ink, fontSize = 19.sp, lineHeight = 31.sp, modifier = Modifier.widthIn(max = 680.dp))
    card.source?.let { Hint("Source: $it") }
}

// ---- Unpack a feeling ----

private val unpackSteps = listOf("Feeling", "What happened", "The story", "Body", "Urge", "The facts")
private val commonFeelings = listOf("Drained", "Frustrated", "Lonely", "Tense", "Hurt")

@Composable
internal fun UnpackBench(checkId: String?, need: Need, onDone: () -> Unit, onAgain: () -> Unit) {
    val state by Repo.state.collectAsState()
    val check = checkId?.let { id -> state.feelings.firstOrNull { it.id == id } }
    val draft = rememberUnpack(check)
    // The feeling and what happened share the first step.
    var step by rememberSaveable { mutableIntStateOf(0) }
    var saved by rememberSaveable { mutableStateOf(false) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }
    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
    if (saved) {
        SavedNote("Saved.", listOf(draft.opposite.ifBlank { null }?.let { "To try: $it" }, "Come back and say how it went, any time.").filterNotNull().joinToString("\n"), need, "Unpack another feeling", onAgain)
        return
    }
    StepBar(unpackSteps, step + 2, need) { step = (it - 1).coerceAtLeast(0) }
    when (step) {
        0 -> {
            FeelingPick(draft.feeling, need, draft::pickFeeling)
            Ask("What happened? Just what a camera would have seen.")
            Answer(draft.happened, "Where, when, and who said or did what.", need) { draft.happened = it }
            Moves(0, "the story", draft.happened.isNotBlank(), need) { step = it }
        }
        1 -> {
            Ask("What did you tell yourself about it?", "The story in your head, the way it sounded.")
            Answer(draft.told, "\"They must think...\"", need) { draft.told = it }
            Moves(1, "your body", draft.told.isNotBlank(), need) { step = it }
        }
        2 -> {
            Ask("Where do you feel it in your body?")
            Chips { Feelings.bodySensations.forEach { b -> Chip(b, b in draft.body, need) { draft.toggleBody(b) } } }
            Moves(2, "the urge", draft.body.isNotEmpty(), need) { step = it }
        }
        3 -> {
            Ask("What does it make you want to do?", if (draft.found != null && draft.urge == draft.found?.urge) "This often comes with feeling ${draft.feeling?.lowercase()}. Change it to fit." else null)
            Answer(draft.urge, "Leave, snap back, go quiet...", need, tall = false) { draft.urge = it }
            Moves(3, "the facts", draft.urge.isNotBlank(), need) { step = it }
        }
        else -> {
            Ask("Does the feeling fit the facts?", "Feelings make sense. The story we tell about them sometimes goes further than the facts.")
            if (draft.happened.isNotBlank()) Quoted("What happened", draft.happened, need)
            if (draft.told.isNotBlank()) Quoted("What you told yourself. Is it what happened, or one way to read it?", draft.told, need)
            Blocks { listOf("fits" to "It fits", "partly" to "Partly", "doesn't" to "It doesn't").forEach { (k, label) -> Block(label, draft.fits == k, need) { draft.pickFits(k) } } }
            if (draft.fits != null) {
                Ask(if (draft.fits == "fits") "What I'll do" else "The opposite action", if (draft.fits == "fits") needBehind(draft) else tryTheOpposite(draft))
                Answer(draft.opposite, if (draft.fits == "fits") "One clear, kind step." else "Stay in the room and say one true sentence.", need, tall = false) { draft.opposite = it }
            }
            Actions {
                Go("Save", need, enabled = draft.ready) { safety = draft.save(); saved = true; onDone() }
                Quiet("Back") { step = 3 }
            }
            if (!draft.ready) Hint("Write what happened, or the story, and it can be saved.")
        }
    }
}

/** A few likely feelings, starting from today's check-in, with all the hard ones a click away. */
@Composable
private fun FeelingPick(picked: String?, need: Need, onPick: (String) -> Unit) {
    val state by Repo.state.collectAsState()
    var all by rememberSaveable { mutableStateOf(false) }
    val hard = remember { Feelings.words.filter { it.pleasant < 0 } }
    val near = remember(state.feelings) {
        val now = Feelings.latestToday(state, Repo.today())?.takeIf { it.pleasant < 0 }
        val names = now?.let { listOfNotNull(it.word) + Feelings.near(it.energy, it.pleasant, 14).map { f -> f.word } }.orEmpty() + commonFeelings
        names.distinct().mapNotNull(Feelings::find).filter { it.pleasant < 0 }.take(5)
    }
    val shown = if (all) hard else (near + listOfNotNull(Feelings.find(picked))).distinct()
    Chips {
        shown.forEach { f -> Chip(f.word, picked == f.word, need) { onPick(f.word) } }
        if (!all) Chip("All feelings", false, need) { all = true }
    }
}

// ---- Thought record ----

private val thoughtSteps = listOf("What happened", "Feeling", "The thought", "Trap", "Evidence", "Fairer")

@Composable
internal fun ThoughtBench(need: Need, onDone: () -> Unit, onAgain: () -> Unit) {
    val draft = rememberThought()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var allTraps by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }
    if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
    if (saved) {
        SavedNote("Saved. ${draft.result()}", draft.fairer.ifBlank { "You can add a fairer thought next time." }, need, "Look at another thought", onAgain)
        return
    }
    StepBar(thoughtSteps, step + 1, need) { step = it }
    when (step) {
        0 -> {
            Ask("What happened? Just the facts.")
            Answer(draft.situation, "Where, when, and who was there.", need) { draft.situation = it }
            Moves(0, "the feeling", draft.situation.isNotBlank(), need) { step = it }
        }
        1 -> {
            Ask("What did you feel, and how strongly?")
            FeelingPick(draft.feeling, need, draft::pickFeeling)
            Strength(draft.before, need) { draft.before = it }
            Moves(1, "the thought", draft.feeling != null, need) { step = it }
        }
        2 -> {
            Ask("What went through your mind?", "Write it the way it sounded in your head.")
            Answer(draft.thought, "\"I always get this wrong.\"", need) { draft.thought = it }
            Moves(2, "spot the trap", draft.thought.isNotBlank(), need) { step = it }
        }
        3 -> {
            Ask("Is there a thinking trap in it?", "Pick any that fit. There's no wrong answer.")
            if (draft.thought.isNotBlank()) Quoted("The thought", draft.thought, need)
            val likely = ThinkingTraps.suggest(draft.thought)
            val traps = ThinkingTraps.all.sortedByDescending { it.id in likely }
            (if (allTraps) traps else traps.take(4)).chunked(if (tight) 1 else 2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { t ->
                        val on = t.id in draft.traps
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(if (on) need.ink else need.tint).semantics { selected = on }
                                .tappable { draft.toggleTrap(t.id) }.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(t.label, color = if (on) Color.White else Palette.Ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                            Text(t.description, color = if (on) need.tint else Palette.Muted, fontSize = 13.5.sp, lineHeight = 19.sp)
                            if (t.id in likely) Text("Suggested from your wording", color = if (on) need.tint else need.ink, fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (!allTraps) Actions { Quiet("See all ${ThinkingTraps.all.size} thinking traps", alone = true) { allTraps = true } }
            Moves(3, "the evidence", draft.traps.isNotEmpty(), need) { step = it }
        }
        4 -> {
            if (draft.thought.isNotBlank()) Quoted("The thought", draft.thought, need)
            Ask("What supports it?")
            Answer(draft.evFor, "Facts only.", need, tall = false) { draft.evFor = it }
            Ask("What doesn't fit it?")
            Answer(draft.evAgainst, "Anything that points the other way.", need, tall = false) { draft.evAgainst = it }
            Moves(4, "a fairer thought", draft.evFor.isNotBlank() || draft.evAgainst.isNotBlank(), need) { step = it }
        }
        else -> {
            if (draft.thought.isNotBlank()) Quoted("The thought", draft.thought, need)
            Ask("What's a fairer, kinder way to see it?", "What would you say to a friend thinking this?")
            Answer(draft.fairer, "It doesn't have to be cheerful, just closer to true.", need, tall = false) { draft.fairer = it }
            Ask("How strong is the feeling now?")
            Strength(draft.after, need) { draft.after = it }
            Actions {
                Go("Save", need, enabled = draft.ready) { safety = draft.save(); saved = true; onDone() }
                Quiet("Back") { step = 4 }
            }
            if (!draft.ready) Hint("Write the thought itself, and it can be saved.")
        }
    }
}

@Composable
private fun Strength(value: Float, need: Need, onChange: (Float) -> Unit) {
    Row(Modifier.widthIn(max = 560.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Slider(
            value, onChange, Modifier.weight(1f), valueRange = 1f..10f, steps = 8,
            colors = SliderDefaults.colors(thumbColor = need.ink, activeTrackColor = need.ink, inactiveTrackColor = need.tint, activeTickColor = need.tint, inactiveTickColor = need.color),
        )
        Text("${value.roundToInt()} of 10", color = Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

// ---- Before ----

/** What came of the last few times: how much a skill helped, and for unpacked feelings a place to say how it went. */
@Composable
internal fun PastTimes(item: ToolItem, record: Toolkit.Record?) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    when (item.id) {
        Toolkit.UNPACK -> {
            val past = state.unpacks.sortedByDescending { it.createdAt }.take(5)
            if (past.isEmpty()) return
            Past("Your last ones. How did it go?") {
                past.forEach { u ->
                    PastCard(listOfNotNull(dayWord(u.day, today), u.feeling?.lowercase()).joinToString(", "), u.opposite.ifBlank { u.toldMyself.ifBlank { u.happened } }) {
                        Chips {
                            listOf("better" to "Better", "same" to "Same", "harder" to "Harder").forEach { (k, label) ->
                                Chip(label, u.howItWent == k, item.need) { Repo.update { Tools.setHowItWent(it, u.id, if (u.howItWent == k) null else k) } }
                            }
                        }
                    }
                }
            }
        }
        Toolkit.THOUGHT -> {
            val past = state.thoughtRecords.sortedByDescending { it.createdAt }.take(5)
            if (past.isEmpty()) return
            Past("Earlier records") {
                past.forEach { r ->
                    val change = r.before?.let { b -> r.after?.let { a -> "$b to $a" } }
                    PastCard(listOfNotNull(dayWord(r.day, today), r.feeling?.lowercase(), change).joinToString(", "), r.thought) {
                        if (r.fairer.isNotBlank()) Text(r.fairer, color = item.need.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        else -> {
            val rated = record?.times.orEmpty().filter { it.helped != null }
            if (rated.size < 2) return
            Past("How it's gone") {
                rated.take(6).forEach { t ->
                    Row(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(dayWord(t.day, today), color = Palette.Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        HelpedBars(t.helped!!.toDouble(), item.need)
                    }
                }
            }
        }
    }
}

@Composable
private fun Past(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Palette.Ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun PastCard(head: String, text: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Ground).padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Hint(head)
        if (text.isNotBlank()) Text(text, color = Palette.Ink, fontSize = 14.5.sp, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        content()
    }
}
