package app.lifehelper.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int

/**
 * Keeps two devices (the phone and the PC) in step through a shared folder.
 *
 * Each device writes only its own file, so the folder never holds two edits of one file.
 * To take in the other device's changes, a device merges that device's new file with its own
 * data, using the other device's file from the last sync as the common base:
 *
 * - Something only one side changed since the base keeps that side's change.
 * - Something one side deleted stays deleted, unless the other side edited it meanwhile.
 * - New things from either side are kept.
 * - When both sides changed the same detail, the side that changed it more recently wins.
 *
 * Lists are matched record by record ([keys]), so two answers written on different devices
 * on the same day are both kept. A few settings stay per device ([local]), since a PC and a
 * phone want different reminders; other settings sync like everything else.
 */
object Sync {
    const val FORMAT = 1

    /** One device's data as written to the shared folder. */
    data class Snapshot(
        /** A short stable name for the device, such as "phone" or "pc". */
        val device: String,
        /** When the device's data last changed, in epoch milliseconds. */
        val changedAt: Long,
        val state: JournalState,
    )

    /** The merged data, and how many details both sides had changed differently. */
    data class Merged(val state: JournalState, val conflicts: Int)

    class NotASyncFile(message: String) : Exception(message)

    /** File name in the shared folder for a device's snapshot. */
    fun fileName(device: String): String {
        require(device.matches(Regex("[a-z0-9-]{1,32}"))) { "Device names are short, lowercase and plain" }
        return "lifehelper-$device.lhsync"
    }

    // Defaults are written out so a missing field and a default value read the same on both sides.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(s: Snapshot, pass: CharArray): ByteArray {
        val doc = buildJsonObject {
            put("format", JsonPrimitive(FORMAT))
            put("device", JsonPrimitive(s.device))
            put("changedAt", JsonPrimitive(s.changedAt))
            put("state", json.encodeToJsonElement(JournalState.serializer(), s.state))
        }
        return Backup.encrypt(doc.toString(), pass)
    }

    /** Throws [Backup.WrongPassphrase] for the wrong passphrase, [NotASyncFile] for anything else unreadable. */
    fun decode(data: ByteArray, pass: CharArray): Snapshot {
        val text = Backup.decrypt(data, pass)
        try {
            val doc = json.parseToJsonElement(text).jsonObject
            val format = doc.getValue("format").jsonPrimitive.int
            if (format > FORMAT) throw NotASyncFile("Made by a newer LifeHelper. Update this device first.")
            return Snapshot(
                device = doc.getValue("device").jsonPrimitive.content,
                changedAt = doc.getValue("changedAt").jsonPrimitive.long,
                state = json.decodeFromJsonElement(JournalState.serializer(), doc.getValue("state")),
            )
        } catch (e: NotASyncFile) {
            throw e
        } catch (e: Exception) {
            throw NotASyncFile("Not a LifeHelper sync file")
        }
    }

    /**
     * What makes two records in a list the same record, by list path. Lists not named here
     * match whole records, so an edit there reads as one record removed and another added.
     */
    private val keys: Map<String, List<String>> = mapOf(
        "entries" to listOf("id"),
        "practiceLogs" to listOf("practiceId", "createdAt"),
        "weeklyNotes" to listOf("weekEnd"),
        "moodLogs" to listOf("createdAt", "source"),
        "feelings" to listOf("id"),
        "panics" to listOf("id"),
        "thoughtRecords" to listOf("id"),
        "unpacks" to listOf("id"),
        "partnerQuestions" to listOf("questionId"),
        "profile.people" to listOf("id"),
        "profile.answers" to listOf("questionId"),
        "profile.facts" to listOf("id"),
        "profile.webItems" to listOf("id"),
        "profile.linkEdits" to listOf("from", "to"),
        "profile.lensEdits" to listOf("dim", "day", "confirmed"),
        "worry.ratings" to listOf("riskId", "day"),
        "worry.whys" to listOf("riskId", "day"),
        "worry.custom" to listOf("id"),
        "profile.settledTopics" to listOf("id"),
    )

    /** Lists whose order is the point, such as a ranking: merged whole, never record by record. */
    private val ordered = setOf("profile.themeRanks")

    /** Kept from this device whatever the other one says. */
    private val local = setOf("version", "settings.useOnDeviceModel", "settings.widgetPrivate", "settings.reminders")

    /**
     * Merges [theirs] into [mine]. [base] is the other device's snapshot from the last sync,
     * or null the first time, when everything from both sides is kept.
     */
    fun merge(mine: Snapshot, base: JournalState?, theirs: Snapshot): Merged {
        val m = json.encodeToJsonElement(JournalState.serializer(), mine.state).jsonObject
        val t = json.encodeToJsonElement(JournalState.serializer(), theirs.state).jsonObject
        val b = base?.let { json.encodeToJsonElement(JournalState.serializer(), it).jsonObject }
        val merger = Merger(theirsWins = theirs.changedAt > mine.changedAt)
        val out = merger.obj("", b, m, t)
        return Merged(json.decodeFromJsonElement(JournalState.serializer(), out), merger.conflicts)
    }

    private class Merger(val theirsWins: Boolean) {
        var conflicts = 0

        /** Null means absent (deleted, or never there). */
        fun element(path: String, base: JsonElement?, mine: JsonElement?, theirs: JsonElement?): JsonElement? {
            if (mine == theirs || theirs == base) return mine
            if (mine == base) return theirs
            return when {
                mine is JsonObject && theirs is JsonObject -> obj(path, base as? JsonObject, mine, theirs)
                mine is JsonArray && theirs is JsonArray && path !in ordered -> array(path, base as? JsonArray, mine, theirs)
                // Edited on one side and deleted on the other: keep the edit, so nothing written is lost.
                mine == null -> theirs
                theirs == null -> mine
                else -> {
                    conflicts++
                    if (theirsWins) theirs else mine
                }
            }
        }

        fun obj(path: String, base: JsonObject?, mine: JsonObject, theirs: JsonObject): JsonObject {
            val names = LinkedHashSet<String>().apply { addAll(mine.keys); addAll(theirs.keys) }
            val fields = LinkedHashMap<String, JsonElement>()
            for (k in names) {
                val at = if (path.isEmpty()) k else "$path.$k"
                val v = if (at in local) mine[k] else element(at, base?.get(k), mine[k], theirs[k])
                v?.let { fields[k] = it }
            }
            return JsonObject(fields)
        }

        private fun keyOf(path: String, e: JsonElement): String {
            val fields = keys[path]
            if (fields == null || e !is JsonObject) return e.toString()
            return fields.joinToString("\u0000") { e[it]?.toString() ?: "" }
        }

        private fun byKey(path: String, list: JsonArray?): LinkedHashMap<String, JsonElement> {
            val out = LinkedHashMap<String, JsonElement>()
            list?.forEach { out[keyOf(path, it)] = it }
            return out
        }

        private fun array(path: String, base: JsonArray?, mine: JsonArray, theirs: JsonArray): JsonArray {
            val b = byKey(path, base)
            val m = byKey(path, mine)
            val t = byKey(path, theirs)
            val inner = "$path[]"
            val out = ArrayList<JsonElement>()
            // This device's order first, then what is new from the other device.
            for ((k, mv) in m) element(inner, b[k], mv, t[k])?.let(out::add)
            for ((k, tv) in t) if (k !in m) element(inner, b[k], null, tv)?.let(out::add)
            return JsonArray(out)
        }
    }
}
