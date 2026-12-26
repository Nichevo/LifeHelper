package app.lifehelper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.lifehelper.core.Estimate
import app.lifehelper.core.Hogan
import app.lifehelper.core.JournalState
import app.lifehelper.core.Lens
import app.lifehelper.core.LensGuide
import app.lifehelper.core.LensGuides
import app.lifehelper.core.Lenses
import app.lifehelper.core.StrengthsFinder
import app.lifehelper.core.TypeInfo
import app.lifehelper.data.Repo
import app.lifehelper.ui.theme.Palette

/** Each profile section's own colour, so the sections read as distinct at a glance. */
fun lensAccent(lens: Lens): Color = when (lens) {
    Lens.TYPE -> Color(0xFF1F3A44)
    Lens.BIG_FIVE -> Color(0xFF1F6F6B)
    Lens.ATTACHMENT -> Color(0xFFB4485A)
    Lens.DISC -> Color(0xFF3D5A98)
    Lens.CONFLICT -> Color(0xFFC25B3F)
    Lens.LOVE -> Color(0xFFC0466F)
    Lens.FEELINGS -> Color(0xFF6A4C93)
    Lens.SELF_KINDNESS -> Color(0xFF3E8E7E)
    Lens.VALUES -> Color(0xFF8A6D1F)
    Lens.STRENGTHS -> Color(0xFF2E7D32)
    Lens.HOGAN_HPI -> Color(0xFF0F5E8C)
    Lens.HOGAN_HDS -> Color(0xFF9C4221)
    Lens.HOGAN_MVPI -> Color(0xFF5B3F8C)
    Lens.SENSORY -> Color(0xFF4F6D7A)
    Lens.COMMUNICATION -> Color(0xFF00796B)
    Lens.LEARNING -> Color(0xFF7A5A12)
}

/** The four StrengthsFinder groups, each with its own colour. */
fun domainColor(domain: String?): Color = when (domain) {
    "Executing" -> Color(0xFF6A4C93)
    "Influencing" -> Color(0xFFB7791F)
    "Relationship Building" -> Color(0xFF2B6CB0)
    "Strategic Thinking" -> Color(0xFFC53030)
    else -> Palette.Teal
}

/** A section card with a bold coloured header: title, one line, and a link to its explainer. */
@Composable
fun SectionCard(
    lens: Lens,
    count: String?,
    onExplain: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val accent = lensAccent(lens)
    Column(modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(20.dp))) {
        Column(
            Modifier.fillMaxWidth().background(accent, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(lens.title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f), lineHeight = 26.sp)
                count?.let {
                    Text(
                        it, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent,
                        modifier = Modifier.background(Color.White, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(lens.blurb, fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.88f), lineHeight = 19.sp)
            OutlinedButton(
                onClick = onExplain,
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.8f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text("About the types  →", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Coloured chips at the top of the page, one per section, that jump to it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JumpChips(lenses: List<Lens>, onPick: (Lens) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lenses.forEach { lens ->
            Text(
                lens.title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.background(lensAccent(lens), RoundedCornerShape(50)).clickable { onPick(lens) }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

// ---- Explainer --------------------------------------------------------------------------

/** Full-screen explainer: every type in a section, its characteristics, and how they differ. */
@Composable
fun ExplainerDialog(lens: Lens, est: Map<String, Estimate>, onClose: () -> Unit) {
    val guide = remember(lens) { LensGuides.of(lens) }
    val closest = remember(lens, est) { LensGuides.closest(lens, est) }
    GuideDialog(guide, lensAccent(lens), closest, onClose)
}

@Composable
private fun GuideDialog(guide: LensGuide, accent: Color, closest: Set<String>, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Ground)) {
            Column(Modifier.fillMaxWidth().background(accent).padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("About the types", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Close", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                Text(guide.title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 30.sp)
                Text(guide.intro, fontSize = 14.sp, color = Color.White.copy(alpha = 0.9f), lineHeight = 20.sp)
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (closest.isNotEmpty()) {
                    val names = guide.types.filter { it.key in closest }.map { it.name }
                    Column(
                        Modifier.fillMaxWidth().background(accent.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("Closest to you right now", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
                        Text(names.joinToString(" · "), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
                    }
                }
                Text(guide.typesHeading, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
                var lastGroup: String? = null
                guide.types.forEach { t ->
                    if (t.group != null && t.group != lastGroup) {
                        Text(t.group!!, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = domainColor(t.group).takeIf { lensIsStrengths(guide) } ?: accent, modifier = Modifier.padding(top = 6.dp))
                    }
                    lastGroup = t.group
                    TypeCard(t, if (lensIsStrengths(guide)) domainColor(t.group) else accent, t.key in closest)
                }
                Text("How they differ", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink, modifier = Modifier.padding(top = 6.dp))
                Column(
                    Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    guide.differences.forEach { d -> Bullet(d, accent) }
                }
                Column(
                    Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("How solid is this?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                    Text(guide.evidence, fontSize = 13.sp, color = Palette.Muted, lineHeight = 18.sp)
                }
            }
        }
    }
}

private fun lensIsStrengths(g: LensGuide) = g.lens == Lens.STRENGTHS

@Composable
private fun TypeCard(t: TypeInfo, accent: Color, mine: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(16.dp)),
    ) {
        Box(Modifier.width(6.dp).heightIn(min = 60.dp).background(accent, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)))
        Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.name, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink, modifier = Modifier.weight(1f, fill = false))
                if (mine) {
                    Text(
                        "You", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.background(accent, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            if (t.tagline != t.name) Text(t.tagline, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = accent, lineHeight = 18.sp)
            t.traits.forEach { Bullet(it, accent) }
        }
    }
}

@Composable
private fun Bullet(text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.padding(top = 7.dp).size(6.dp).background(color, CircleShape))
        Text(text, fontSize = 13.sp, color = Palette.Ink, lineHeight = 18.sp)
    }
}

// ---- Strengths --------------------------------------------------------------------------

/** The top five themes, big and numbered, with where the report put each. */
@Composable
fun TopStrengths(est: Map<String, Estimate>, state: JournalState) {
    val top = Lenses.topStrengths(est, 5)
    if (top.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Your top five right now", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Muted)
        top.forEachIndexed { i, e ->
            val theme = StrengthsFinder.themeOf(e.dim.id)
            val color = domainColor(theme?.domain)
            val was = StrengthsFinder.reportRank(state, e.dim.id)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "${i + 1}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center,
                    modifier = Modifier.size(36.dp).background(color, CircleShape).padding(top = 5.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(e.dim.label, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Ink)
                    Text(
                        listOfNotNull(theme?.domain, was?.let { "report #$it" }).joinToString(" · "),
                        fontSize = 12.sp, color = color, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/** Adds or edits the StrengthsFinder ranking: paste it, or tap themes in order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrengthsEntryDialog(state: JournalState, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val ranks = state.profile.themeRanks
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Ground)) {
            EntryHeader("Your StrengthsFinder ranking", "This is your starting point. New answers move the themes from here, and the ranking you enter stays as a record.", lensAccent(Lens.STRENGTHS), onClose)
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LhCard {
                    CardTitle("Paste it")
                    Hint("One theme per line, in order, or lines like \"1 Harmony\".")
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp))
                    PrimaryButton("Use this ranking", {
                        val pasted = text
                        val n = StrengthsFinder.parse(pasted).size
                        if (n > 0) { Repo.update { StrengthsFinder.importText(it, pasted, Repo.today()).first }; text = "" }
                        note = if (n > 0) "Added $n themes." else "No theme names found."
                    }, enabled = text.isNotBlank())
                    note?.let { Hint(it, Palette.TealDeep) }
                }
                LhCard {
                    CardTitle("Or tap them in order")
                    Hint(if (ranks.isEmpty()) "Tap your number 1 first, then 2, and so on." else "Tap a numbered theme to take it out; the rest move up.")
                    StrengthsFinder.domains.forEach { domain ->
                        Text(domain, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = domainColor(domain))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StrengthsFinder.themes.filter { it.domain == domain }.forEach { t ->
                                val rank = ranks.indexOf(t.key).takeIf { it >= 0 }?.plus(1)
                                val c = domainColor(domain)
                                Text(
                                    (rank?.let { "$it · " } ?: "") + t.name,
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    color = if (rank != null) Color.White else c,
                                    modifier = Modifier
                                        .background(if (rank != null) c else c.copy(alpha = 0.1f), RoundedCornerShape(50))
                                        .clickable { Repo.update { StrengthsFinder.toggle(it, t.key, Repo.today()) } }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                    if (ranks.isNotEmpty()) {
                        TextButton(onClick = { Repo.update { StrengthsFinder.clear(it) } }) { Text("Clear the ranking", color = Palette.Tense) }
                    }
                }
            }
        }
    }
}

// ---- Hogan ------------------------------------------------------------------------------

/** The bands the report gave, shown as a record above the moving readings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HoganReportRow(inv: Hogan.Inventory, state: JournalState) {
    val entered = Hogan.scalesOf(inv).mapNotNull { sc -> state.profile.hogan[sc.key]?.let { sc to it } }
    if (entered.isEmpty()) return
    val accent = lensAccent(inv.lens)
    Column(
        Modifier.fillMaxWidth().background(accent.copy(alpha = 0.08f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Your ${inv.short} report" + (state.profile.hoganTaken?.let { ", $it" } ?: ""), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            entered.forEach { (sc, band) ->
                Text(
                    "${sc.name}: ${band.label}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink,
                    modifier = Modifier.background(Palette.Card, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

/** Adds or edits the Hogan results: paste the report text, or pick each band. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HoganEntryDialog(state: JournalState, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var taken by rememberSaveable { mutableStateOf(state.profile.hoganTaken ?: "") }
    var note by remember { mutableStateOf<String?>(null) }
    // Closing keeps a date typed without pressing Save.
    val close = {
        if (taken.trim() != (state.profile.hoganTaken ?: "")) Repo.update { Hogan.setTaken(it, taken) }
        onClose()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Ground)) {
            EntryHeader("Your Hogan results", "These are your starting point. New answers move each scale from here, and what you enter stays as a record. It all stays on ${thisDevice()}.", lensAccent(Lens.HOGAN_HPI), close)
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LhCard {
                    CardTitle("Paste from the reports")
                    Hint("Copy all the text from a report and paste it here. Headings like \"PRUDENCE - HIGH\" or \"CAUTIOUS - MODERATE RISK\" are picked up.")
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp))
                    PrimaryButton("Read these results", {
                        val pasted = text
                        val n = Hogan.parse(pasted).size
                        if (n > 0) { Repo.update { Hogan.importText(it, pasted, Repo.today()).first }; text = "" }
                        note = if (n > 0) "Found $n scales." else "No scale headings found."
                    }, enabled = text.isNotBlank())
                    note?.let { Hint(it, Palette.TealDeep) }
                }
                LhCard {
                    CardTitle("When you took them")
                    OutlinedTextField(taken, { taken = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("For example, 2010") })
                    SecondaryButton("Save", { Repo.update { Hogan.setTaken(it, taken) } })
                }
                Hogan.Inventory.entries.forEach { inv ->
                    val accent = lensAccent(inv.lens)
                    LhCard {
                        Text("${inv.short} · ${inv.title}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = accent)
                        Hogan.scalesOf(inv).forEach { sc ->
                            val current = state.profile.hogan[sc.key]
                            Text(sc.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                inv.bands.forEach { band ->
                                    val on = band == current
                                    Text(
                                        band.label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                                        color = if (on) Color.White else accent,
                                        modifier = Modifier
                                            .background(if (on) accent else accent.copy(alpha = 0.1f), RoundedCornerShape(50))
                                            .clickable { Repo.update { Hogan.setBand(it, sc.key, if (on) null else band, Repo.today()) } }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (state.profile.hogan.isNotEmpty()) {
                    TextButton(onClick = { Repo.update { Hogan.clear(it) }; taken = "" }) { Text("Clear all Hogan results", color = Palette.Tense) }
                }
            }
        }
    }
}

@Composable
private fun EntryHeader(title: String, sub: String, accent: Color, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(accent).padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = Color.White, fontWeight = FontWeight.Bold) }
        }
        Text(sub, fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.9f), lineHeight = 19.sp)
    }
}

/** Words for a report reading under a spectrum: "Report: #3 of 34" or "Report: High". */
fun reportNote(state: JournalState, dimId: String): String? {
    StrengthsFinder.reportRank(state, dimId)?.let { return "Report: #$it of ${state.profile.themeRanks.size}" }
    Hogan.reportBand(state, dimId)?.let { return "Report: ${it.label}" }
    return null
}
