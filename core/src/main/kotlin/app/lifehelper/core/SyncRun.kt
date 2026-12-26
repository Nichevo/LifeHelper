package app.lifehelper.core

import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * How this device syncs, kept in its own encrypted file and never synced itself.
 * Having one at all means sync is on; turning sync off deletes it.
 */
@Serializable
data class SyncSetup(
    /** The key of the person's own Dropbox app, which only reaches that app's folder. */
    val appKey: String,
    /** Locks the files in Dropbox. The same on every device. */
    val passphrase: String,
    val device: String = "phone",
    val other: String = "pc",
    val refreshToken: String? = null,
    val accessToken: String? = null,
    val accessExpiresAt: Long = 0,
    /** The PKCE secret while waiting for the code from Dropbox's page. */
    val pendingVerifier: String? = null,
    /** The other device's data as of the last sync: the base for the next merge. */
    val base: JournalState? = null,
    /** When this device's data last changed, by the person or by a merge. */
    val changedAt: Long = 0,
    /** A fingerprint of the data last written to Dropbox, so the same data isn't written twice. */
    val uploadedHash: String? = null,
    val lastSyncAt: Long? = null,
    val lastMessage: String? = null,
) {
    val connected: Boolean get() = refreshToken != null
}

object SyncRun {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun encodeSetup(s: SyncSetup): String = json.encodeToString(SyncSetup.serializer(), s)
    fun decodeSetup(text: String): SyncSetup = json.decodeFromString(SyncSetup.serializer(), text)

    /** The device's data, as the app holds it. */
    interface Data {
        fun current(): JournalState

        /** Applies a merge in one step, so a change made meanwhile isn't lost. */
        fun applyMerge(change: (JournalState) -> JournalState)
    }

    data class Outcome(val ok: Boolean, val message: String, val tookIn: Boolean = false, val conflicts: Int = 0)

    /** Starts connecting: keeps a fresh secret and returns the Dropbox page to open. */
    fun startConnect(setup: SyncSetup): Pair<SyncSetup, String> {
        val verifier = DropboxApi.newVerifier()
        val next = setup.copy(pendingVerifier = verifier)
        return next to DropboxApi(setup.appKey).authorizeUrl(DropboxApi.challenge(verifier))
    }

    /** Finishes connecting with the code from Dropbox's page. */
    fun finishConnect(setup: SyncSetup, code: String, api: DropboxApi, now: Long): SyncSetup {
        val verifier = setup.pendingVerifier ?: throw IllegalStateException("Open the Dropbox page first")
        val s = api.signIn(code, verifier, now)
        // A new account or folder: the old base says nothing about it.
        return setup.copy(
            refreshToken = s.refreshToken, accessToken = s.access.token, accessExpiresAt = s.access.expiresAt,
            pendingVerifier = null, base = null, uploadedHash = null, lastMessage = null,
        )
    }

    private fun label(device: String) = if (device == "pc") "PC" else device

    /** A fingerprint of what this device would write: its data and what it last took in. */
    fun hash(state: JournalState, seen: JournalState?): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(Journal.encode(state).toByteArray())
        seen?.let { md.update(0); md.update(Journal.encode(it).toByteArray()) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * One sync: take in the other device's file if it changed, then write this device's file
     * if this device has something it hasn't written yet.
     */
    fun run(setup: SyncSetup, api: DropboxApi, data: Data, now: Long): Pair<SyncSetup, Outcome> {
        var s = setup
        val refresh = s.refreshToken ?: return s to Outcome(false, "Connect Dropbox first.")

        fun <T> withAccess(call: (String) -> T): T {
            val cached = s.accessToken?.takeIf { s.accessExpiresAt > now + 60_000 }
            if (cached != null) {
                try {
                    return call(cached)
                } catch (e: DropboxApi.SignedOut) {
                    // The access token ended early; a fresh one may still work.
                }
            }
            val a = api.refresh(refresh, now)
            s = s.copy(accessToken = a.token, accessExpiresAt = a.expiresAt)
            return call(a.token)
        }

        fun done(o: Outcome) = s.copy(lastSyncAt = if (o.ok) now else s.lastSyncAt, lastMessage = o.message) to o

        val pass = s.passphrase.toCharArray()
        return try {
            val theirBytes = withAccess { api.download(it, "/" + Sync.fileName(s.other)) }
            var tookIn = false
            var conflicts = 0
            if (theirBytes != null) {
                val t = Sync.decode(theirBytes, pass)
                // Merging the same file again changes nothing, so there's no need to check first.
                // (Its data alone can look unchanged while what it says it took in has moved on.)
                val mine = s
                data.applyMerge { cur ->
                    val m = Sync.merge(Sync.Snapshot(mine.device, mine.changedAt, cur), mine.base, t)
                    conflicts = m.conflicts
                    tookIn = m.state != cur
                    m.state
                }
                s = s.copy(base = t.state, changedAt = if (tookIn) maxOf(s.changedAt, t.changedAt) else s.changedAt)
            }
            val current = data.current()
            val h = hash(current, s.base)
            if (h != s.uploadedHash) {
                val bytes = Sync.encode(Sync.Snapshot(s.device, s.changedAt, current, seen = s.base), pass)
                withAccess { api.upload(it, "/" + Sync.fileName(s.device), bytes) }
                s = s.copy(uploadedHash = h)
            }
            val what = when {
                theirBytes == null -> "Synced. Your ${label(s.other)} hasn't synced yet, so this ${label(s.device)}'s data is ready for it."
                tookIn && conflicts > 0 -> "Synced. Took in changes from your ${label(s.other)}; $conflicts edited on both went to the newer one."
                tookIn -> "Synced. Took in changes from your ${label(s.other)}."
                else -> "Synced. Nothing new from your ${label(s.other)}."
            }
            done(Outcome(true, what, tookIn, conflicts))
        } catch (e: Backup.WrongPassphrase) {
            done(Outcome(false, "Your ${label(s.other)}'s sync file uses a different passphrase. Use the same one on both."))
        } catch (e: Sync.NotASyncFile) {
            done(Outcome(false, e.message ?: "The file in Dropbox isn't a LifeHelper sync file."))
        } catch (e: DropboxApi.SignedOut) {
            s = s.copy(refreshToken = null, accessToken = null, accessExpiresAt = 0)
            done(Outcome(false, "Dropbox access has ended. Connect again."))
        } catch (e: DropboxApi.Failed) {
            done(Outcome(false, "Dropbox couldn't sync just now (${e.code}). It will try again."))
        } catch (e: IOException) {
            done(Outcome(false, "Couldn't reach Dropbox. It will try again when you're online."))
        } finally {
            pass.fill(' ')
        }
    }
}
