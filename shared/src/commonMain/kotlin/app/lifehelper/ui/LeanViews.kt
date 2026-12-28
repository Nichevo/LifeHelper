package app.lifehelper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import kotlin.math.abs
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.core.Clue
import app.lifehelper.core.Connections
import app.lifehelper.core.Dim
import app.lifehelper.core.Estimate
import app.lifehelper.core.Hogan
import app.lifehelper.core.JournalState
import app.lifehelper.core.Lens
import app.lifehelper.core.Lenses
import app.lifehelper.core.PersonRole
import app.lifehelper.core.StrengthsFinder
import app.lifehelper.core.Sureness
import app.lifehelper.core.Wording
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Me > Profiles: a short tile per lens, each opening on its own page. */
@Composable
fun ProfilesOverview(state: JournalState) {
    val today = Repo.today()
    val clues = remember(state) { Lenses.clues(state, Repo.byId) }
    val est = remember(state) { Lenses.estimates(state, Repo.byId, today) }
    val own = remember(clues) { clues.filterNot { it.travelled } }
    val answered = own.map { it.day }.toSet().size
    val off = state.profile.lensesOff
    val shown = Lens.entries.filter { it !in off }
    ScreenTitle("Profiles")
    Hint(
        if (clues.isEmpty()) "These fill in slowly from your daily quick questions, answers and check-ins. Answer today's quick question to start."
        else "Built from ${own.size} clues over $answered days. Tap one to see it in full, see why, or correct it.",
    )
    LhCard(Modifier.tappable { Navigation.openMe(MePage.TOGETHER) }, dark = true) {
        Hint("You, taken together", Palette.NightMuted)
        CardTitle("Where your profiles agree, where they differ, and what they say together.", Palette.NightText)
        Hint("Open ›", Palette.Mint)
    }
    if (clues.isNotEmpty()) MovingLately(state, today)
    val columns = if (windowWidth() >= 900.dp) 3 else 2
    shown.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { lens -> LensTile(lens, est, clues, Modifier.weight(1f).fillMaxHeight()) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    StillFillingIn(state, est)
    if (off.isNotEmpty()) {
        TextButton(onClick = { Repo.update { s -> off.fold(s) { acc, l -> Lenses.setLensOff(acc, l, false) } } }) {
            Text("Show ${off.size} hidden profile${if (off.size == 1) "" else "s"}", color = Palette.TealDeep)
        }
    }
    Hint("These are ways of looking at yourself, not scores or diagnoses. Everything here stays on ${thisDevice()}.")
}

/** One profile's tile: its name, where you sit in a few words, and how sure that is. */
@Composable
private fun LensTile(lens: Lens, est: Map<String, Estimate>, clues: List<Clue>, modifier: Modifier) {
    val dims = Lenses.dimsOf(lens).filter { it.base == null }
    val known = dims.mapNotNull { est[it.id] }
    val count = clues.count { c -> !c.travelled && dims.any { it.id == c.dim } }
    val best = known.maxByOrNull { it.sure.ordinal }?.sure
    Row(modifier.background(Palette.Card, RoundedCornerShape(14.dp)).tappable { Navigation.openMe(MePage.PROFILES, lens) }) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(lensAccent(lens), RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(lens.title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink, lineHeight = 18.sp)
            Text(lensSummary(lens, known, est) ?: "Nothing yet", fontSize = 13.sp, color = if (known.isEmpty()) Palette.Muted else Palette.Ink, lineHeight = 17.sp)
            if (count > 0 || best != null) Hint(listOfNotNull(best?.label, if (count > 0) "$count clue${if (count == 1) "" else "s"}" else null).joinToString(" · "))
        }
    }
}

/** Where you sit on a lens, in a few words, for its tile. */
private fun lensSummary(lens: Lens, known: List<Estimate>, est: Map<String, Estimate>): String? {
    if (known.isEmpty()) return null
    if (lens == Lens.TYPE) return "Closest: " + Lenses.typeLetters(est)
    val named = known.filter { it.dim.name != null }
    if (named.size == known.size) {
        return "Most: " + named.sortedByDescending { it.usual }.take(2).joinToString(", ") { it.dim.name!! }
    }
    val strongest = known.maxBy { abs(it.usual - 50) }
    if (abs(strongest.usual - 50) < 8) return "Somewhere in the middle"
    return "Leans " + Wording.midSentence(if (strongest.usual < 50) strongest.dim.left else strongest.dim.right)
}

/** Me > Profiles > one profile, with the one before and after a tap away. */
@Composable
fun LensPage(lens: Lens, state: JournalState) {
    val today = Repo.today()
    val clues = remember(state) { Lenses.clues(state, Repo.byId) }
    val est = remember(state) { Lenses.estimates(state, Repo.byId, today) }
    val shown = Lens.entries.filter { it !in state.profile.lensesOff }
    var explain by rememberSaveable { mutableStateOf<Lens?>(null) }
    var entering by rememberSaveable { mutableStateOf<String?>(null) }
    val at = shown.indexOf(lens)
    if (at < 0) {
        // Just hidden from its own page: back to the overview.
        LaunchedEffect(lens) { Navigation.openMe(MePage.PROFILES) }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { Navigation.openMe(MePage.PROFILES, shown[(at - 1 + shown.size) % shown.size]) }) {
            Text("‹ Previous", color = Palette.TealDeep, fontWeight = FontWeight.Bold)
        }
        Hint("${at + 1} of ${shown.size}", modifier = Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally))
        TextButton(onClick = { Navigation.openMe(MePage.PROFILES, shown[(at + 1) % shown.size]) }) {
            Text("Next ›", color = Palette.TealDeep, fontWeight = FontWeight.Bold)
        }
    }
    LensCard(lens, est, clues, state, today, onExplain = { explain = lens }, onEnter = { entering = it })
    explain?.let { ExplainerDialog(it, est) { explain = null } }
    when (entering) {
        "strengths" -> StrengthsEntryDialog(state) { entering = null }
        "hogan" -> HoganEntryDialog(state) { entering = null }
    }
}

@Composable
private fun StillFillingIn(state: JournalState, est: Map<String, Estimate>) {
    val need = remember(state) { Lenses.needScores(state, Repo.byId) }
    val thin = need.entries.sortedBy { it.value }.firstOrNull { (est[it.key]?.sure ?: Sureness.EARLY) == Sureness.EARLY } ?: return
    val dim = Lenses.byId.getValue(thin.key)
    LhCard {
        CardTitle("Still filling in")
        Hint("${dim.lens.title}: ${Wording.midSentence(dim.label)} has ${thin.value} clue${if (thin.value == 1) "" else "s"} so far. Quick questions will aim at it next.")
    }
}

private fun sureText(e: Estimate): String =
    "${e.sure.label} · " + if (e.clues == 0 && e.borrowed > 0) "only from related profiles so far" else if (e.sure == Sureness.EARLY) "${e.clues} clue${if (e.clues == 1) "" else "s"}" else "${e.agreeing} of ${e.recent.size} recent clues agree"

@Composable
private fun LensCard(
    lens: Lens,
    est: Map<String, Estimate>,
    clues: List<Clue>,
    state: JournalState,
    today: Long,
    onExplain: () -> Unit,
    onEnter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dims = Lenses.dimsOf(lens).filter { it.base == null }
    val known = dims.mapNotNull { est[it.id] }
    val muted = Palette.Muted
    val accent = lensAccent(lens)
    val count = clues.count { c -> !c.travelled && dims.any { it.id == c.dim } }
    val hogan = Hogan.inventoryOf(lens)
    SectionCard(lens, "$count clue${if (count == 1) "" else "s"}", onExplain, modifier) {
        if (lens == Lens.STRENGTHS) {
            if (state.profile.themeRanks.isEmpty()) {
                Text("Add your StrengthsFinder ranking to start from your real result.", fontSize = 13.sp, color = muted)
                PrimaryButton("Add your ranking", { onEnter("strengths") })
            }
            TopStrengths(est, state)
        }
        if (hogan != null) {
            if (state.profile.hogan.isEmpty()) {
                Text("Add your Hogan results to start from your real report.", fontSize = 13.sp, color = muted)
                PrimaryButton("Add your Hogan results", { onEnter("hogan") })
            } else {
                HoganReportRow(hogan, state)
            }
        }
        if (known.isEmpty()) {
            Text("Nothing yet. Quick questions will start filling this in.", fontSize = 13.sp, color = muted)
        } else {
            when (lens) {
                Lens.TYPE -> {
                    val letters = Lenses.typeLetters(est)
                    Text(letters.toList().joinToString(" "), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = accent, letterSpacing = 6.sp)
                    Text(
                        if ('?' in letters) "Closest letters so far. A ? means that one is still unclear." else "Closest letters so far.",
                        fontSize = 12.sp, color = muted,
                    )
                }
                Lens.ATTACHMENT -> AttachmentGrid(est)
                Lens.DISC -> DiscGrid(est)
                else -> Unit
            }
            when {
                lens == Lens.LOVE -> {
                    SubHeading("How you like to receive care", accent)
                    dims.filter { !it.giving }.sortedByDescending { est[it.id]?.usual ?: -1 }.forEach { DimRow(it, est[it.id], clues, state, today, false) }
                    SubHeading("How you tend to give it", accent)
                    dims.filter { it.giving }.sortedByDescending { est[it.id]?.usual ?: -1 }.forEach { DimRow(it, est[it.id], clues, state, today, false) }
                }
                lens == Lens.STRENGTHS -> StrengthGroups(dims, est, clues, state, today)
                else -> {
                    val ordered = if (lens == Lens.VALUES || lens == Lens.HOGAN_MVPI) dims.sortedByDescending { est[it.id]?.usual ?: -1 } else dims
                    ordered.forEach {
                        DimRow(it, est[it.id], clues, state, today, false)
                        if (lens in Lenses.splitLenses && lens != Lens.DISC) GroupDots(it.id, est, false)
                    }
                    if (lens in Lenses.splitLenses && Lenses.groups.none { r -> dims.any { d -> Lenses.shownGroups(d.id, est).any { it.dim.role == r } } }) {
                        Text("Answers about a partner, family, friends or work will add their own dots here when they differ.", fontSize = 12.sp, color = muted)
                    }
                }
            }
        }
        lens.note?.let { Text(it, fontSize = 12.sp, color = muted, lineHeight = 17.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (lens == Lens.STRENGTHS && state.profile.themeRanks.isNotEmpty()) {
                TextButton(onClick = { onEnter("strengths") }) { Text("Edit your ranking", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
            if (hogan != null && state.profile.hogan.isNotEmpty()) {
                TextButton(onClick = { onEnter("hogan") }) { Text("Edit your results", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
            TextButton(onClick = { Repo.update { Lenses.setLensOff(it, lens, true) } }) {
                Text("Hide this section", color = muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SubHeading(text: String, color: Color) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = color)
}

/** All 34 themes, in their four groups, strongest first within each. Folded until opened. */
@Composable
private fun StrengthGroups(dims: List<Dim>, est: Map<String, Estimate>, clues: List<Clue>, state: JournalState, today: Long) {
    var all by rememberSaveable { mutableStateOf(false) }
    if (!all) {
        SecondaryButton("Show all 34 themes", { all = true })
        return
    }
    StrengthsFinder.domains.forEach { domain ->
        SubHeading(domain, domainColor(domain))
        dims.filter { StrengthsFinder.themeOf(it.id)?.domain == domain }
            .sortedByDescending { est[it.id]?.usual ?: -1 }
            .forEach { DimRow(it, est[it.id], clues, state, today, false) }
    }
    TextButton(onClick = { all = false }) { Text("Show fewer", color = Palette.TealDeep) }
}

private fun groupColor(role: PersonRole?): Color = when (role) {
    PersonRole.PARTNER -> Palette.Teal
    PersonRole.FAMILY -> Palette.LowInk
    PersonRole.FRIEND -> Palette.Mixed
    PersonRole.WORK -> Palette.Ink
    else -> Palette.Muted
}

/** One small dot per group of people that has enough answers of its own. */
@Composable
private fun GroupDots(base: String, est: Map<String, Estimate>, dark: Boolean) {
    val shown = Lenses.shownGroups(base, est)
    if (shown.isEmpty()) return
    val ink = if (dark) Palette.NightText else Palette.Ink
    val track = if (dark) Color(0xFF2D4E5A) else Palette.Line
    shown.forEach { e ->
        val role = e.dim.role ?: return@forEach
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lenses.withWhom(role), fontSize = 12.sp, color = ink, modifier = Modifier.width(96.dp))
            Canvas(Modifier.weight(1f).height(14.dp).semantics { contentDescription = "${e.dim.label}: usually ${e.usual} of 100" }) {
                val cy = size.height / 2
                drawRoundRect(track, Offset(0f, cy - 3f), Size(size.width, 6f), CornerRadius(3f, 3f))
                val o = Offset(e.usual / 100f * size.width, cy)
                drawCircle(Color.White, 9f, o)
                drawCircle(groupColor(role), 6.5f, o)
            }
        }
    }
}

/** The two DISC spectrums as dots on a grid: one overall, and one for each group with enough answers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscGrid(est: Map<String, Estimate>) {
    val style = Lenses.discStyle(est)
    Text(style?.let { "${it.letter} · ${it.title}" } ?: "Style still unclear", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
    Hint(style?.line ?: "A style shows once both spectrums have a few clues.")
    val overall = est["disc.pace"]?.usual?.let { p -> est["disc.focus"]?.usual?.let { f -> f to p } } ?: return
    val groups = Lenses.groups.mapNotNull { r ->
        val k = Lenses.groupKey(r)
        val p = est["disc.pace.$k"]?.takeIf { it.clues >= Lenses.GROUP_MIN_CLUES || it.setByYou }?.usual ?: return@mapNotNull null
        val f = est["disc.focus.$k"]?.takeIf { it.clues >= Lenses.GROUP_MIN_CLUES || it.setByYou }?.usual ?: return@mapNotNull null
        r to (f to p)
    }
    val description = (listOf("Overall" to overall) + groups.map { (r, p) -> Lenses.withWhom(r) to p })
        .joinToString("; ") { (n, p) -> "$n: focus ${p.first} towards people, pace ${p.second} towards bold" }
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.6f).semantics { contentDescription = "DISC grid. $description" }) {
        drawRoundRect(Palette.TealSoft, cornerRadius = CornerRadius(24f, 24f))
        drawLine(Palette.Line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3f)
        drawLine(Palette.Line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3f)
        fun at(p: Pair<Int, Int>) = Offset(p.first / 100f * size.width, (1 - p.second / 100f) * size.height)
        groups.forEach { (r, p) ->
            drawCircle(Color.White, 15f, at(p))
            drawCircle(groupColor(r), 11f, at(p))
        }
        drawCircle(Color.White, 20f, at(overall))
        drawCircle(Palette.Teal, 15f, at(overall), style = Stroke(6f))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Hint("D top left · I top right")
        Hint("C bottom left · S bottom right")
    }
    if (groups.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.width(10.dp).height(10.dp)) { drawCircle(Palette.Teal, style = Stroke(3f)) }
                Text("Overall", fontSize = 12.sp, color = Palette.Ink)
            }
            groups.forEach { (r, p) ->
                val g = Lenses.discStyle(est, r)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(Modifier.width(10.dp).height(10.dp)) { drawCircle(groupColor(r)) }
                    Text(Lenses.withWhom(r) + (g?.let { " · ${it.letter}" } ?: ""), fontSize = 12.sp, color = Palette.Ink)
                }
            }
        }
    }
}

/** Two attachment spectrums per relationship, drawn as one dot each on a grid. */
@Composable
private fun AttachmentGrid(est: Map<String, Estimate>) {
    val roles = listOf(PersonRole.PARTNER to Palette.Teal, PersonRole.FAMILY to Palette.LowInk, PersonRole.FRIEND to Palette.Mixed)
    val points = roles.mapNotNull { (role, color) ->
        val key = when (role) { PersonRole.PARTNER -> "partner"; PersonRole.FAMILY -> "family"; else -> "friend" }
        val worry = est["att.worry.$key"]?.usual ?: return@mapNotNull null
        val space = est["att.distance.$key"]?.usual ?: return@mapNotNull null
        Triple(role, color, space to worry)
    }
    if (points.isEmpty()) return
    val description = points.joinToString("; ") { (r, _, p) -> "${roleName(r)}: space ${p.first}, worry ${p.second}" }
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.6f).semantics { contentDescription = "Attachment grid. $description" }) {
        drawRoundRect(Palette.TealSoft, cornerRadius = CornerRadius(24f, 24f))
        drawLine(Palette.Line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3f)
        drawLine(Palette.Line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3f)
        points.forEach { (_, color, p) ->
            val o = Offset(p.first / 100f * size.width, (1 - p.second / 100f) * size.height)
            drawCircle(Color.White, 20f, o)
            drawCircle(color, 15f, o)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Hint("Bottom left: secure")
        Hint("Up: more worry · Right: more space")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        points.forEach { (r, color, _) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.width(10.dp).height(10.dp)) { drawCircle(color) }
                Text(roleName(r), fontSize = 12.sp, color = Palette.Ink)
            }
        }
    }
}

private fun roleName(r: PersonRole): String = when (r) {
    PersonRole.PARTNER -> "Partner"
    PersonRole.FAMILY -> "Family"
    PersonRole.FRIEND -> "Friends"
    PersonRole.WORK -> "Work"
    PersonRole.SELF -> "You"
}

/** One spectrum: a band, the dot, and where it sat three months ago. Tap for the clues behind it. */
@Composable
private fun DimRow(dim: Dim, e: Estimate?, clues: List<Clue>, state: JournalState, today: Long, dark: Boolean) {
    var open by rememberSaveable(dim.id) { mutableStateOf(false) }
    val ink = if (dark) Palette.NightText else Palette.Ink
    val muted = if (dark) Palette.NightMuted else Palette.Muted
    val then = remember(clues, state.profile.lensEdits, dim.id) { Lenses.move(dim, clues, state.profile.lensEdits, today)?.then }
    Column(Modifier.fillMaxWidth().clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val name = dim.name
        if (name != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink)
                Text(e?.let { levelWord(it.usual) } ?: "not enough yet", fontSize = 12.sp, color = muted)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dim.left, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Text(dim.right, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink)
            }
        }
        BandBar(e, then.takeIf { e != null && it != null && kotlin.math.abs(it - e.usual) >= 8 }, dark, dim.label)
        Text(listOfNotNull(e?.let(::sureText) ?: "No clues yet", reportNote(state, dim.id)).joinToString(" · "), fontSize = 11.5.sp, color = muted)
    }
    if (open) DimDetail(dim, e, clues.filter { it.dim == dim.id }.sortedByDescending { it.day }, state, today, dark)
}

private fun levelWord(v: Int): String = when {
    v < 25 -> "low"
    v < 42 -> "fairly low"
    v <= 58 -> "middling"
    v < 75 -> "fairly high"
    else -> "high"
}

@Composable
private fun BandBar(e: Estimate?, then: Int?, dark: Boolean, label: String) {
    val track = if (dark) Color(0xFF2D4E5A) else Palette.Line
    val band = if (dark) Palette.Mint.copy(alpha = 0.35f) else Palette.Mint.copy(alpha = 0.6f)
    val dot = if (dark) Palette.Mint else Palette.Teal
    val desc = e?.let { "$label: usually ${it.usual} of 100, from ${it.low} to ${it.high}" + (then?.let { t -> ", was $t" } ?: "") } ?: "$label: no clues yet"
    Canvas(Modifier.fillMaxWidth().height(22.dp).semantics { contentDescription = desc }) {
        val cy = size.height / 2
        val x = { p: Int -> p / 100f * size.width }
        drawRoundRect(track, Offset(0f, cy - 7f), Size(size.width, 14f), CornerRadius(7f, 7f))
        if (e == null) return@Canvas
        if (e.high > e.low) drawRoundRect(band, Offset(x(e.low), cy - 7f), Size(x(e.high) - x(e.low), 14f), CornerRadius(7f, 7f))
        then?.let { drawCircle(if (dark) Palette.NightMuted else Palette.Muted, 9f, Offset(x(it), cy), style = Stroke(3f)) }
        drawCircle(if (dark) Palette.Night else Color.White, 15f, Offset(x(e.usual), cy))
        drawCircle(dot, 11f, Offset(x(e.usual), cy))
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM")

@Composable
private fun DimDetail(dim: Dim, e: Estimate?, clues: List<Clue>, state: JournalState, today: Long, dark: Boolean) {
    val ink = if (dark) Palette.NightText else Palette.Ink
    val muted = if (dark) Palette.NightMuted else Palette.Muted
    var moving by rememberSaveable(dim.id + ":move") { mutableStateOf(false) }
    var usual by rememberSaveable(dim.id + ":u") { mutableIntStateOf(e?.usual ?: 50) }
    var showAll by rememberSaveable(dim.id + ":all") { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        e?.let { Text("Usually ${it.phrase()}.", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ink) }
        Lenses.shift(dim, clues, state.profile.lensEdits, today)?.let { Text(it, fontSize = 13.sp, color = if (dark) Palette.Mint else Palette.TealDeep) }
        val hist = Lenses.history(dim, clues, state.profile.lensEdits, today)
        if (hist.count { it.second != null } >= 3) {
            MonthDots(hist, dark, "Month by month") { monthName(it) }
        } else {
            // A new profile: show it week by week, so early movement is visible.
            val weeks = Lenses.weekly(dim, clues, state.profile.lensEdits, today)
            if (weeks.count { it.second != null } >= 2) MonthDots(weeks, dark, "Week by week") { LocalDate.ofEpochDay(it).format(shortDate) }
        }
        if (clues.isEmpty()) Text("No clues yet.", fontSize = 13.sp, color = muted)
        (if (showAll) clues else clues.take(6)).forEach { c ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val toward = if (c.value < 42) dim.left else if (c.value > 58) dim.right else "In between"
                Column(Modifier.weight(1f)) {
                    Text(c.text, fontSize = 13.sp, color = ink, lineHeight = 18.sp)
                    val source = c.borrowedFrom?.takeIf { c.travelled }?.let { "From ${Connections.family(it)}, counts lightly" } ?: c.source.label
                    Text("$source · ${LocalDate.ofEpochDay(c.day).format(shortDate)} · points to ${Wording.midSentence(toward)}", fontSize = 11.5.sp, color = muted)
                }
                TextButton(onClick = { Repo.update { Lenses.rejectClue(it, c.id) } }) {
                    Text("Not this", fontSize = 12.sp, color = if (dark) Palette.Mint else Palette.TealDeep)
                }
            }
        }
        if (clues.size > 6 && !showAll) TextButton(onClick = { showAll = true }) { Text("Show all ${clues.size} clues", color = if (dark) Palette.Mint else Palette.TealDeep) }
        if (moving) {
            SpectrumSlider(dim.left, dim.right, usual, usual, usual, { u, _, _ -> usual = u }, previous = e?.usual)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Save", { Repo.update { Lenses.setUsual(it, dim.id, usual, today) }; moving = false }, Modifier.weight(1f))
                SecondaryButton("Cancel", { moving = false }, Modifier.weight(1f), onDark = dark)
            }
        } else if (e != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Sounds like me", { Repo.update { Lenses.confirm(it, dim.id, today) } }, Modifier.weight(1f))
                SecondaryButton("Move the dot", { usual = e.usual; moving = true }, Modifier.weight(1f), onDark = dark)
            }
            if (state.profile.lensEdits.any { it.dim == dim.id }) {
                TextButton(onClick = { Repo.update { Lenses.resetDim(it, dim.id) } }) {
                    Text("Go back to what the clues say", color = if (dark) Palette.Mint else Palette.TealDeep, fontSize = 13.sp)
                }
            }
        }
        val rejected = state.profile.rejectedClues.filter { it.endsWith(":${dim.id}") || it.contains(":${dim.id}:") }
        if (rejected.isNotEmpty()) {
            TextButton(onClick = { Repo.update { s -> rejected.fold(s) { acc, id -> Lenses.restoreClue(acc, id) } } }) {
                Text("Bring back ${rejected.size} clue${if (rejected.size == 1) "" else "s"} you removed", color = muted, fontSize = 12.sp)
            }
        }
    }
}

/** Where a spectrum sat at the end of each month. */
@Composable
private fun MonthDots(hist: List<Pair<Long, Int?>>, dark: Boolean, title: String, label: (Long) -> String) {
    val muted = if (dark) Palette.NightMuted else Palette.Muted
    val line = if (dark) Palette.Mint.copy(alpha = 0.5f) else Palette.Teal.copy(alpha = 0.35f)
    Canvas(Modifier.fillMaxWidth().height(60.dp).semantics { contentDescription = "$title: " + hist.joinToString { (d, v) -> "${label(d)} ${v ?: "none"}" } }) {
        val n = hist.size
        drawLine(if (dark) Color(0xFF2D4E5A) else Palette.Line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2f)
        val point = { i: Int, v: Int -> Offset((i + 0.5f) / n * size.width, (1 - v / 100f) * (size.height - 16f) + 8f) }
        hist.zipWithNext().forEachIndexed { i, (a, b) ->
            if (a.second != null && b.second != null) drawLine(line, point(i, a.second!!), point(i + 1, b.second!!), 3f)
        }
        hist.forEachIndexed { i, (_, v) ->
            if (v == null) return@forEachIndexed
            drawCircle(if (i == n - 1) (if (dark) Palette.Mint else Palette.Teal) else muted.copy(alpha = 0.6f), if (i == n - 1) 10f else 7f, point(i, v))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        hist.forEach { (d, _) -> Text(label(d), fontSize = if (hist.size > 6) 9.5.sp else 11.sp, color = muted, maxLines = 1, modifier = Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally)) }
    }
    Text("Higher on this chart means further right on the spectrum.", fontSize = 11.sp, color = muted)
}

private fun monthName(day: Long) = LocalDate.ofEpochDay(day).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

/** The other profiles today's quick answers nudged, by name. */
@Composable
fun nudgedToday(state: JournalState, today: Long): List<String> = remember(state.profile.answers, state.settings.answersTravel, today) {
    val direct = state.profile.answers.filter { it.day == today }.flatMap { Lenses.cluesFromAnswer(state, Repo.byId, it.questionId, today) }.map { it.dim }.toSet()
    state.profile.answers.filter { it.day == today }.flatMap { Lenses.passedOnFromAnswer(state, Repo.byId, it.questionId, today) }
        .filter { it.dim !in direct }.map { Connections.label(Lenses.byId.getValue(it.dim)) }.distinct()
}

/** Profile clues that today's quick answers added. */
@Composable
fun todaysClues(state: JournalState, today: Long) = remember(state.profile.answers, today) {
    state.profile.answers.filter { it.day == today }.flatMap { Lenses.cluesFromAnswer(state, Repo.byId, it.questionId, today) }
}

/** One line per clue: "DISC: Pace, towards steady". */
fun clueLine(c: app.lifehelper.core.Clue): String {
    val dim = Lenses.byId.getValue(c.dim)
    val toward = if (c.value < 42) dim.left else if (c.value > 58) dim.right else "in between"
    return "${dim.lens.title}${dim.name?.let { ": $it" } ?: ""}, towards ${Wording.midSentence(toward)}"
}

@Composable
fun AddedCluesCard(state: JournalState, today: Long, onOpen: () -> Unit) {
    val seenKey = "clues-seen:$today"
    if (seenKey in state.shown) return
    val clues = todaysClues(state, today)
    if (clues.isEmpty()) return
    LhCard {
        CardTitle("Today's answers added ${clues.size} clue${if (clues.size == 1) "" else "s"}")
        clues.take(5).forEach { c -> Hint("• " + clueLine(c)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("See how you lean", onOpen, Modifier.weight(1f))
            SecondaryButton("Got it", { Repo.update { app.lifehelper.core.Journal.markShown(it, seenKey, today) } }, Modifier.weight(1f))
        }
    }
}

/** Profiles overview: the spectrums that have moved most, from three months ago or their first reading. */
@Composable
private fun MovingLately(state: JournalState, today: Long) {
    val moves = remember(state, today) { Lenses.moves(state, Repo.byId, today) }
    LhCard {
        CardTitle("Moving lately")
        if (moves.isEmpty()) {
            Hint("Nothing has moved much yet. Once a spectrum has a few clues, this shows when its dot drifts, even in the first weeks.")
            return@LhCard
        }
        Hint("Grey is where it was, teal is now. Tap one to open its profile.")
        moves.take(4).forEach { m ->
            Column(Modifier.fillMaxWidth().tappable { Navigation.openMe(MePage.PROFILES, m.dim.lens) }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(m.dim.name?.let { "${m.dim.lens.title}: $it" } ?: m.dim.lens.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(m.dim.left, fontSize = 11.5.sp, color = Palette.Muted)
                    Text(m.dim.right, fontSize = 11.5.sp, color = Palette.Muted)
                }
                Canvas(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = "${m.dim.label}: from ${m.then} to ${m.now} of 100" }) {
                    val cy = size.height / 2
                    val x = { p: Int -> p / 100f * size.width }
                    drawRoundRect(Palette.Line, Offset(0f, cy - 6f), Size(size.width, 12f), CornerRadius(6f, 6f))
                    drawLine(Palette.Teal, Offset(x(m.then), cy), Offset(x(m.now), cy), 5f)
                    drawCircle(Palette.Muted, 10f, Offset(x(m.then), cy))
                    drawCircle(Color.White, 14f, Offset(x(m.now), cy))
                    drawCircle(Palette.Teal, 11f, Offset(x(m.now), cy))
                }
                Hint(m.line())
            }
        }
        if (moves.size > 4) Hint("${moves.size - 4} more have moved. See How you've changed.")
    }
}
