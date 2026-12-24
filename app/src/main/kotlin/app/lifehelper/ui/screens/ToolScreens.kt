package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.CardDeck
import app.lifehelper.core.ConversationCards
import app.lifehelper.core.Feelings
import app.lifehelper.core.Safety
import app.lifehelper.core.ThinkingTraps
import app.lifehelper.core.ThoughtRecord
import app.lifehelper.core.Tools
import app.lifehelper.core.Unpack
import app.lifehelper.core.Wording
import app.lifehelper.data.Repo
import app.lifehelper.ui.CardTitle
import app.lifehelper.ui.Hint
import app.lifehelper.ui.InfoRow
import app.lifehelper.ui.LhCard
import app.lifehelper.ui.PrimaryButton
import app.lifehelper.ui.SafetyDialog
import app.lifehelper.ui.ScreenTitle
import app.lifehelper.ui.SecondaryButton
import app.lifehelper.ui.SelectChip
import app.lifehelper.ui.isWide
import app.lifehelper.ui.rememberMovable
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.random.Random

private val shortDate = DateTimeFormatter.ofPattern("EEE d MMM")

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, placeholder: String, minHeight: Int = 72) {
    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().heightIn(min = minHeight.dp), placeholder = { Text(placeholder) })
}

@Composable
private fun StrengthSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Text("$label ${value.roundToInt()} of 10", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    Slider(
        value = value, onValueChange = onChange, valueRange = 1f..10f, steps = 8,
        colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal),
    )
}

// ---------------- Thought record ----------------

private val stepTitles = listOf(
    "What happened", "The feeling", "The thought", "Spot the thinking trap", "Evidence for and against", "A fairer, kinder thought",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThoughtRecordScreen(onBack: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var situation by rememberSaveable { mutableStateOf("") }
    var feeling by rememberSaveable { mutableStateOf<String?>(null) }
    var before by rememberSaveable { mutableFloatStateOf(6f) }
    var thought by rememberSaveable { mutableStateOf("") }
    var traps by rememberSaveable { mutableStateOf(listOf<String>()) }
    var showAllTraps by rememberSaveable { mutableStateOf(false) }
    var evFor by rememberSaveable { mutableStateOf("") }
    var evAgainst by rememberSaveable { mutableStateOf("") }
    var fairer by rememberSaveable { mutableStateOf("") }
    var after by rememberSaveable { mutableFloatStateOf(6f) }
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }

    SecondaryButton("Back to practices", onBack)
    ScreenTitle("Thought record", if (saved == null) "Thought record · ${step + 1} of 6" else "Saved")
    if (saved != null) {
        LhCard(dark = true) {
            CardTitle("Saved. Nice work.", Palette.NightText)
            Hint(saved!!, Palette.NightMuted)
        }
        PrimaryButton("Done", onBack)
        PastThoughtRecords()
        if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
        return
    }
    stepTitles.forEachIndexed { i, title ->
        if (i != step) {
            val done = i < step
            LhCard(Modifier.clickable(enabled = done) { step = i }) {
                Text("${i + 1} · $title", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (done) Palette.Ink else Palette.Muted)
                if (done) {
                    val summary = when (i) {
                        0 -> situation
                        1 -> listOfNotNull(feeling, "${before.roundToInt()} of 10").joinToString(" · ")
                        2 -> thought.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: ""
                        3 -> traps.joinToString(", ") { ThinkingTraps.label(it) }
                        4 -> listOf(evFor, evAgainst).filter { it.isNotBlank() }.joinToString(" / ")
                        else -> fairer
                    }
                    if (summary.isNotBlank()) Hint(summary)
                }
            }
            return@forEachIndexed
        }
        LhCard {
            Text("${i + 1} · $title", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
            when (i) {
                0 -> Field("Where, when, who?", situation, { situation = it }, "Just the facts, like a camera would see it.")
                1 -> {
                    Hint("Pick the closest, then how strong it is.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Feelings.words.filter { it.pleasant < 0 }.forEach { f ->
                            SelectChip(f.word, feeling == f.word, { feeling = if (feeling == f.word) null else f.word })
                        }
                    }
                    StrengthSlider("How strong?", before) { before = it }
                }
                2 -> Field("What went through your mind?", thought, { thought = it }, "Write it the way it sounded in your head.")
                3 -> {
                    if (thought.isNotBlank()) InfoRow("The thought", "\"$thought\"")
                    Hint("Pick any that fit. There is no wrong answer.")
                    val suggested = ThinkingTraps.suggest(thought)
                    val shown = if (showAllTraps) ThinkingTraps.all else ThinkingTraps.all.sortedByDescending { it.id in suggested }.take(4)
                    shown.forEach { t ->
                        val on = t.id in traps
                        Column(
                            Modifier.fillMaxWidth()
                                .background(if (on) Palette.TealSoft else Palette.Ground, RoundedCornerShape(12.dp))
                                .clickable { traps = if (on) traps - t.id else traps + t.id }
                                .padding(12.dp),
                        ) {
                            Text(t.label, fontWeight = FontWeight.Bold, color = if (on) Palette.TealDeep else Palette.Ink)
                            Hint(t.description + if (t.id in suggested) " Suggested from your wording." else "")
                        }
                    }
                    if (!showAllTraps) TextButton(onClick = { showAllTraps = true }) { Text("See all ${ThinkingTraps.all.size} thinking traps", color = Palette.TealDeep) }
                }
                4 -> {
                    Field("What supports the thought?", evFor, { evFor = it }, "Facts only.")
                    Field("What doesn't fit it?", evAgainst, { evAgainst = it }, "Anything that points the other way.")
                }
                else -> {
                    Field("A fairer, kinder way to see it", fairer, { fairer = it }, "What would you say to a friend thinking this?")
                    StrengthSlider("How strong is the feeling now?", after) { after = it }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (i > 0) SecondaryButton("Back", { step = i - 1 }, Modifier.weight(1f))
                if (i < stepTitles.lastIndex) {
                    PrimaryButton("Next", { step = i + 1 }, Modifier.weight(1f))
                } else {
                    PrimaryButton("Save", {
                        val r = ThoughtRecord(
                            id = UUID.randomUUID().toString(),
                            day = Repo.today(),
                            createdAt = System.currentTimeMillis(),
                            situation = situation.trim(),
                            feeling = feeling,
                            before = before.roundToInt(),
                            thought = thought.trim(),
                            traps = traps,
                            evidenceFor = evFor.trim(),
                            evidenceAgainst = evAgainst.trim(),
                            fairer = fairer.trim(),
                            after = after.roundToInt(),
                        )
                        Repo.update { Tools.saveThoughtRecord(it, r) }
                        safety = Safety.check(listOf(r.situation, r.thought, r.evidenceFor, r.evidenceAgainst, r.fairer).joinToString(" "))
                        saved = "${feeling ?: "The feeling"} went from ${r.before} to ${r.after} of 10."
                    }, Modifier.weight(1f), enabled = thought.isNotBlank())
                }
            }
        }
    }
    PastThoughtRecords()
}

@Composable
private fun PastThoughtRecords() {
    val state by Repo.state.collectAsState()
    val past = state.thoughtRecords.sortedByDescending { it.createdAt }.take(5)
    if (past.isEmpty()) return
    CardTitle("Earlier records")
    past.forEach { r ->
        LhCard {
            Hint(listOfNotNull(LocalDate.ofEpochDay(r.day).format(shortDate), r.feeling, r.before?.let { b -> r.after?.let { "$b → $it" } }).joinToString(" · "))
            if (r.thought.isNotBlank()) Text("\"${r.thought}\"", fontSize = 14.sp, color = Palette.Ink)
            if (r.fairer.isNotBlank()) Text(r.fairer, fontSize = 14.sp, color = Palette.TealDeep)
        }
    }
}

// ---------------- Unpack a feeling ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnpackScreen(checkId: String?, onBack: () -> Unit) {
    val state by Repo.state.collectAsState()
    val check = checkId?.let { id -> state.feelings.firstOrNull { it.id == id } }
    val key = checkId ?: "new"
    var feeling by rememberSaveable(key) { mutableStateOf(check?.word) }
    var happened by rememberSaveable(key) { mutableStateOf("") }
    var told by rememberSaveable(key) { mutableStateOf("") }
    var body by rememberSaveable(key) { mutableStateOf(check?.body ?: emptyList()) }
    var urge by rememberSaveable(key) { mutableStateOf(Feelings.find(check?.word)?.urge ?: "") }
    var fits by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var opposite by rememberSaveable(key) { mutableStateOf("") }
    var saved by rememberSaveable(key) { mutableStateOf(false) }
    var safety by remember { mutableStateOf(Safety.Level.NONE) }
    val f = Feelings.find(feeling)

    SecondaryButton("Back to practices", onBack)
    ScreenTitle("Unpack a feeling", listOfNotNull(feeling, check?.intensity?.let { "$it of 10" }).joinToString(" · ").ifEmpty { "A DBT skill: check the facts" })
    if (saved) {
        LhCard(dark = true) {
            CardTitle("Saved.", Palette.NightText)
            Hint("Try it when you're ready. You can say how it went below, any time.", Palette.NightMuted)
        }
        PrimaryButton("Done", onBack)
        PastUnpacks()
        if (safety != Safety.Level.NONE) SafetyDialog(safety) { safety = Safety.Level.NONE }
        return
    }
    LhCard {
        if (check == null) {
            Text("The feeling", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Feelings.words.filter { it.pleasant < 0 }.forEach { w ->
                    SelectChip(w.word, feeling == w.word, {
                        // Swap the suggested urge along with the feeling, but keep one the person typed.
                        val suggested = urge.isBlank() || urge == f?.urge
                        feeling = if (feeling == w.word) null else w.word
                        if (suggested) urge = Feelings.find(feeling)?.urge ?: ""
                    })
                }
            }
        }
        Field("What happened", happened, { happened = it }, "Just the facts.")
        Field("What I told myself", told, { told = it }, "The story in your head, in quotes.")
        Text("In my body", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Feelings.bodySensations.forEach { b -> SelectChip(b, b in body, { body = if (b in body) body - b else body + b }) }
        }
        Field("The urge", urge, { urge = it }, "What the feeling makes you want to do.", minHeight = 56)
    }
    LhCard {
        CardTitle("Does the feeling fit the facts?")
        Hint("Feelings make sense. The story we tell about them sometimes goes further than the facts.")
        if (told.isNotBlank()) InfoRow("Check the story", "\"$told\": is that what happened, or one way to read it?")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("fits" to "Fits", "partly" to "Partly", "doesn't" to "Doesn't").forEach { (k, label) ->
                SelectChip(label, fits == k, {
                    fits = if (fits == k) null else k
                    // "What I'll do" and "the opposite action" need different suggestions; keep one the person typed.
                    if (opposite.isBlank() || opposite == f?.helps || opposite == f?.opposite) {
                        opposite = when (fits) { null -> ""; "fits" -> f?.helps ?: ""; else -> f?.opposite ?: "" }
                    }
                }, Modifier.weight(1f), pill = false)
            }
        }
        if (fits != null) {
            if (fits == "fits") {
                Hint("It fits. Act on the need behind it: ${f?.need?.let(Wording::midSentence) ?: "what matters here"}.", Palette.TealDeep)
                Field("What I'll do", opposite, { opposite = it }, "One clear, kind step.", minHeight = 56)
            } else {
                Hint(
                    "Try the opposite action. The urge is to ${urge.ifBlank { "act on it" }.replaceFirstChar { it.lowercase() }}. " +
                        "Doing the opposite, gently, often turns the feeling down.",
                    Palette.TealDeep,
                )
                Field("The opposite action", opposite, { opposite = it }, "For example: stay in the room and say one true sentence.", minHeight = 56)
            }
        }
        PrimaryButton("Save", {
            val u = Unpack(
                id = UUID.randomUUID().toString(),
                day = Repo.today(),
                createdAt = System.currentTimeMillis(),
                feeling = feeling,
                intensity = check?.intensity,
                happened = happened.trim(),
                toldMyself = told.trim(),
                body = body,
                urge = urge.trim(),
                fits = fits,
                opposite = opposite.trim(),
                checkId = checkId,
            )
            Repo.update { Tools.saveUnpack(it, u) }
            safety = Safety.check(listOf(u.happened, u.toldMyself, u.urge, u.opposite).joinToString(" "))
            saved = true
        }, enabled = happened.isNotBlank() || told.isNotBlank())
    }
    PastUnpacks()
}

@Composable
fun PastUnpacks() {
    val state by Repo.state.collectAsState()
    val past = state.unpacks.sortedByDescending { it.createdAt }.take(5)
    if (past.isEmpty()) return
    CardTitle("Your unpacks: how did it go?")
    past.forEach { u ->
        LhCard {
            Hint(listOfNotNull(LocalDate.ofEpochDay(u.day).format(shortDate), u.feeling, u.fits?.let { "fits: $it" }).joinToString(" · "))
            if (u.opposite.isNotBlank()) Text(u.opposite, fontSize = 14.sp, color = Palette.Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("better" to "Better", "same" to "Same", "harder" to "Harder").forEach { (k, label) ->
                    SelectChip(label, u.howItWent == k, {
                        Repo.update { Tools.setHowItWent(it, u.id, if (u.howItWent == k) null else k) }
                    }, Modifier.weight(1f), pill = false)
                }
            }
        }
    }
}

// ---------------- Conversation cards ----------------

@Composable
fun ConversationCardsScreen(onBack: () -> Unit) {
    val state by Repo.state.collectAsState()
    var deckId by rememberSaveable { mutableStateOf<String?>(null) }
    val saved = remember(state.savedCards) {
        val cards = state.savedCards.mapNotNull { key ->
            val (d, i) = key.split(":").let { it[0] to it.getOrNull(1)?.toIntOrNull() }
            Repo.decks.firstOrNull { it.id == d }?.cards?.getOrNull(i ?: -1)
        }
        if (cards.isEmpty()) null else CardDeck("saved", "My saved cards", "Cards you starred.", cards)
    }
    val decks = Repo.decks + listOfNotNull(saved)
    val deck = decks.firstOrNull { it.id == deckId }
    val list: @Composable () -> Unit = {
        decks.forEach { d ->
            LhCard(Modifier.clickable { deckId = d.id }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardTitle(d.title, if (d.id == deckId) Palette.TealDeep else Palette.Ink, Modifier.weight(1f))
                    Hint("${d.cards.size} cards")
                }
                Hint(d.blurb)
            }
        }
        Hint("Tip: unfold the phone, prop it up between you, and take turns answering.")
    }
    // Movable, so folding the phone stays on the same card.
    val cardView = rememberMovable { if (deck != null) CardView(deck, state.savedCards) }
    SecondaryButton("Back to practices", onBack)
    ScreenTitle("Conversation cards", "For talking together. Nothing is saved unless you star a card.")
    if (isWide()) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(0.4f), verticalArrangement = Arrangement.spacedBy(12.dp)) { list() }
            Column(Modifier.weight(0.6f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (deck != null) cardView() else Hint("Pick a deck to start.")
            }
        }
    } else if (deck != null) {
        SecondaryButton("All decks", { deckId = null })
        cardView()
    } else {
        list()
    }
}

@Composable
private fun CardView(deck: CardDeck, savedKeys: List<String>) {
    var seed by rememberSaveable(deck.id) { mutableIntStateOf(0) }
    var pos by rememberSaveable(deck.id) { mutableIntStateOf(0) }
    var turns by rememberSaveable(deck.id) { mutableStateOf(false) }
    val order = remember(deck.id, deck.cards.size, seed) {
        val idx = deck.cards.indices.toList()
        if (seed == 0) idx else idx.shuffled(Random(seed))
    }
    val index = order[pos.coerceIn(0, order.lastIndex)]
    val card = deck.cards[index]
    val key = if (deck.id == "saved") savedKeys.getOrNull(index) else ConversationCards.key(deck, index)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Hint("${deck.title} · card ${pos.coerceIn(0, order.lastIndex) + 1} of ${deck.cards.size}", modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectChip("Shuffle", seed != 0, { seed = if (seed == 0) Random.nextInt(1, Int.MAX_VALUE) else 0; pos = 0 })
            SelectChip("Take turns", turns, { turns = !turns })
        }
    }
    LhCard(Modifier.heightIn(min = 280.dp), dark = true) {
        if (turns) Text(if (pos % 2 == 0) "YOUR TURN" else "THEIR TURN", color = Palette.Mint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(card.text, color = Palette.NightText, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 33.sp)
        card.followUp?.let { Hint("Follow-up: $it", Palette.NightMuted) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Back", { if (pos > 0) pos-- }, Modifier.weight(1f))
        key?.let { k ->
            SecondaryButton(if (k in savedKeys) "Saved ★" else "Save to my list", { Repo.update { Tools.toggleSavedCard(it, k) } }, Modifier.weight(1.3f))
        }
        PrimaryButton("Next card", { pos = (pos + 1) % deck.cards.size }, Modifier.weight(1f))
    }
}

// ---------------- Questions for your partner ----------------

/** The saved partner's name, if there is one. */
fun partnerName(state: app.lifehelper.core.JournalState): String? =
    state.profile.people.firstOrNull { it.role == app.lifehelper.core.PersonRole.PARTNER }?.name

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartnerQuestionsScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val name = partnerName(state)
    val who = name ?: "your partner"
    val queued = state.partnerQuestions.filter { it.sentDay == null }.mapNotNull { q -> Repo.byId[q.questionId]?.let { q to it } }
    val sent = state.partnerQuestions.filter { it.sentDay != null }.sortedByDescending { it.sentDay }
        .mapNotNull { q -> Repo.byId[q.questionId]?.let { q to it } }

    fun shareText(): String = app.lifehelper.core.PartnerQuestions.message(queued.map { it.second }, name)
    fun markSent() = Repo.update { app.lifehelper.core.PartnerQuestions.markSent(it, queued.map { q -> q.first.questionId }, today) }

    SecondaryButton("Back to practices", onBack)
    ScreenTitle("Questions for ${name ?: "your partner"}", "Send a few this-or-that questions, then add the answers here to compare.")
    LhCard {
        CardTitle("Ready to send")
        if (queued.isEmpty()) Hint("Nothing picked yet. Pick a few, or tap \"Ask ${who} too\" on a Today question.")
        queued.forEach { (q, item) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.text, fontSize = 14.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                TextButton(onClick = { Repo.update { app.lifehelper.core.PartnerQuestions.remove(it, q.questionId) } }) { Text("Remove", color = Palette.Muted) }
            }
        }
        SecondaryButton("Pick 4 for me", {
            Repo.update {
                app.lifehelper.core.PartnerQuestions.add(it, app.lifehelper.core.PartnerQuestions.suggest(it, Repo.library, 4, System.currentTimeMillis()), today)
            }
        }, Modifier.fillMaxWidth())
        if (queued.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Share", {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, shareText())
                    context.startActivity(android.content.Intent.createChooser(send, "Send questions"))
                    markSent()
                }, Modifier.weight(1f))
                SecondaryButton("Copy", {
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Questions", shareText()))
                    android.widget.Toast.makeText(context, "Copied. Paste it into your chat.", android.widget.Toast.LENGTH_SHORT).show()
                    markSent()
                }, Modifier.weight(1f))
            }
            Hint("Only the questions are shared, never your answers.")
        }
    }
    if (sent.isNotEmpty()) {
        CardTitle("Their answers")
        Hint("When ${who} replies, tap what they picked.")
        sent.forEach { (q, item) -> PartnerAnswerCard(state, q, item, who) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartnerAnswerCard(state: app.lifehelper.core.JournalState, q: app.lifehelper.core.PartnerQuestion, item: app.lifehelper.core.LibraryItem, who: String) {
    val today = Repo.today()
    val mine = state.profile.answers.firstOrNull { it.questionId == item.id }
    LhCard {
        Text(item.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
        val spectrum = item.format == app.lifehelper.core.Format.SPECTRUM
        if (spectrum) {
            Hint("1 = ${item.choices[0]}, 5 = ${item.choices[1]}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { n ->
                    val v = app.lifehelper.core.PartnerQuestions.fromFive(n)
                    SelectChip("$n", q.usual == v, {
                        Repo.update { app.lifehelper.core.PartnerQuestions.answer(it, q.questionId, emptyList(), v, today) }
                    }, Modifier.weight(1f), pill = false)
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (item.choices + if (item.format == app.lifehelper.core.Format.THIS_OR_THAT) listOf("Depends", "Both") else emptyList()).forEach { c ->
                    SelectChip(c, c in q.choices, {
                        Repo.update { app.lifehelper.core.PartnerQuestions.answer(it, q.questionId, listOf(c), null, today) }
                    }, pill = false)
                }
            }
        }
        val myText = when {
            mine == null -> "You haven't answered this one yet. It may come up on Today."
            spectrum && mine.usual != null -> "You: ${app.lifehelper.core.ProfileLogic.spectrumPhrase(item.choices[0], item.choices[1], mine.usual!!)}"
            else -> "You: ${mine.choices.joinToString(", ")}"
        }
        Hint(myText)
        app.lifehelper.core.PartnerQuestions.compare(state, q, item)?.let { Hint(it, Palette.TealDeep) }
        if (q.answeredDay == null) {
            Hint("Waiting for $who")
            TextButton(onClick = { Repo.update { app.lifehelper.core.PartnerQuestions.unsend(it, q.questionId) } }) {
                Text("Didn't send it? Put it back", color = Palette.Muted)
            }
        }
    }
}
