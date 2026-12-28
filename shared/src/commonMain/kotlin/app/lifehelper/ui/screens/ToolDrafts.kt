package app.lifehelper.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.lifehelper.core.Feeling
import app.lifehelper.core.FeelingCheck
import app.lifehelper.core.Feelings
import app.lifehelper.core.Safety
import app.lifehelper.core.ThoughtRecord
import app.lifehelper.core.Tools
import app.lifehelper.core.Unpack
import app.lifehelper.data.Repo
import java.util.UUID
import kotlin.math.roundToInt

// What's been filled in so far in a tool with several steps, whichever way its screen is laid out.

/** One feeling being unpacked, from a check-in when [check] is set. */
internal class UnpackDraft(private val check: FeelingCheck?) {
    var feeling by mutableStateOf(check?.word)
        private set
    var happened by mutableStateOf("")
    var told by mutableStateOf("")
    var body by mutableStateOf(check?.body ?: emptyList())
        private set
    var urge by mutableStateOf(Feelings.find(check?.word)?.urge ?: "")
    var fits by mutableStateOf<String?>(null)
        private set
    var opposite by mutableStateOf("")

    val found: Feeling? get() = Feelings.find(feeling)
    val ready: Boolean get() = happened.isNotBlank() || told.isNotBlank()

    fun pickFeeling(word: String) {
        // Swap the suggested urge along with the feeling, but keep one the person typed.
        val suggested = urge.isBlank() || urge == found?.urge
        feeling = if (feeling == word) null else word
        if (suggested) urge = found?.urge ?: ""
    }

    fun toggleBody(place: String) { body = if (place in body) body - place else body + place }

    fun pickFits(k: String) {
        fits = if (fits == k) null else k
        // "What I'll do" and "the opposite action" need different suggestions; keep one the person typed.
        if (opposite.isBlank() || opposite == found?.helps || opposite == found?.opposite) {
            opposite = when (fits) { null -> ""; "fits" -> found?.helps ?: ""; else -> found?.opposite ?: "" }
        }
    }

    /** Saves it, and says whether anything written needs a word about support. */
    fun save(): Safety.Level {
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
            checkId = check?.id,
        )
        Repo.update { Tools.saveUnpack(it, u) }
        return Safety.check(listOf(u.happened, u.toldMyself, u.urge, u.opposite).joinToString(" "))
    }

    companion object {
        fun saver(check: FeelingCheck?) = listSaver<UnpackDraft, Any?>(
            save = { listOf(it.feeling, it.happened, it.told, ArrayList(it.body), it.urge, it.fits, it.opposite) },
            restore = { s ->
                @Suppress("UNCHECKED_CAST")
                UnpackDraft(check).apply {
                    feeling = s[0] as String?; happened = s[1] as String; told = s[2] as String; body = s[3] as List<String>
                    urge = s[4] as String; fits = s[5] as String?; opposite = s[6] as String
                }
            },
        )
    }
}

@Composable
internal fun rememberUnpack(check: FeelingCheck?): UnpackDraft =
    rememberSaveable(check?.id ?: "new", saver = UnpackDraft.saver(check)) { UnpackDraft(check) }

/** One thought being looked at. */
internal class ThoughtDraft {
    var situation by mutableStateOf("")
    var feeling by mutableStateOf<String?>(null)
        private set
    var before by mutableFloatStateOf(6f)
    var thought by mutableStateOf("")
    var traps by mutableStateOf(listOf<String>())
        private set
    var evFor by mutableStateOf("")
    var evAgainst by mutableStateOf("")
    var fairer by mutableStateOf("")
    var after by mutableFloatStateOf(6f)

    val ready: Boolean get() = thought.isNotBlank()

    fun pickFeeling(word: String) { feeling = if (feeling == word) null else word }
    fun toggleTrap(id: String) { traps = if (id in traps) traps - id else traps + id }

    /** How the feeling changed, once it's saved. */
    fun result(): String = "${feeling ?: "The feeling"} went from ${before.roundToInt()} to ${after.roundToInt()} of 10."

    /** Saves it, and says whether anything written needs a word about support. */
    fun save(): Safety.Level {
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
        return Safety.check(listOf(r.situation, r.thought, r.evidenceFor, r.evidenceAgainst, r.fairer).joinToString(" "))
    }

    companion object {
        val saver = listSaver<ThoughtDraft, Any?>(
            save = { listOf(it.situation, it.feeling, it.before, it.thought, ArrayList(it.traps), it.evFor, it.evAgainst, it.fairer, it.after) },
            restore = { s ->
                @Suppress("UNCHECKED_CAST")
                ThoughtDraft().apply {
                    situation = s[0] as String; feeling = s[1] as String?; before = s[2] as Float; thought = s[3] as String; traps = s[4] as List<String>
                    evFor = s[5] as String; evAgainst = s[6] as String; fairer = s[7] as String; after = s[8] as Float
                }
            },
        )
    }
}

@Composable
internal fun rememberThought(): ThoughtDraft = rememberSaveable(saver = ThoughtDraft.saver) { ThoughtDraft() }
