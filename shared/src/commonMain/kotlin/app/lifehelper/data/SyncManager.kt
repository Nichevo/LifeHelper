package app.lifehelper.data

import app.lifehelper.core.DropboxApi
import app.lifehelper.core.JournalState
import app.lifehelper.core.SyncRun
import app.lifehelper.core.SyncSetup
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sync with LifeHelper on the PC through the person's own Dropbox app folder. Off until the
 * person turns it on; until then nothing leaves the phone. What does leave is locked with the
 * sync passphrase first. The setup (tokens, passphrase, last base) lives in its own encrypted
 * file and is never synced.
 */
object SyncManager {
    private lateinit var store: TextStore
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private var pending: ScheduledFuture<*>? = null

    private val _setup = MutableStateFlow<SyncSetup?>(null)
    val setup: StateFlow<SyncSetup?> = _setup.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** A note from connecting, shown until the next sync. */
    private val _note = MutableStateFlow<String?>(null)
    val note: StateFlow<String?> = _note.asStateFlow()

    private const val EDIT_DELAY_S = 20L

    private var device = "phone"
    private var other = "pc"

    /** [device] names this device's file in Dropbox, [other] the one it reads. */
    fun init(store: TextStore, device: String = "phone", other: String = "pc") {
        if (::store.isInitialized) return
        this.store = store
        this.device = device
        this.other = other
        _setup.value = try {
            store.read()?.let(SyncRun::decodeSetup)
        } catch (e: Exception) {
            Logs.e("Could not read sync setup", e)
            null
        }
    }

    private fun save(s: SyncSetup?) {
        _setup.value = s
        worker.execute {
            try {
                if (s == null) store.delete() else store.write(SyncRun.encodeSetup(s))
            } catch (e: Exception) {
                Logs.e("Could not save sync setup", e)
            }
        }
    }

    /** Turns sync on and returns the Dropbox page that asks the person to allow access. */
    @Synchronized
    fun start(appKey: String, passphrase: String): String {
        val base = _setup.value?.takeIf { it.appKey == appKey.trim() && it.passphrase == passphrase }
            ?: SyncSetup(appKey = appKey.trim(), passphrase = passphrase, device = device, other = other)
        val (next, url) = SyncRun.startConnect(base)
        save(next)
        _note.value = null
        return url
    }

    /** Finishes connecting with the code Dropbox showed, then syncs straight away. */
    fun connect(code: String) {
        val s = _setup.value ?: return
        _busy.value = true
        worker.execute {
            try {
                val next = SyncRun.finishConnect(s, code, DropboxApi(s.appKey), System.currentTimeMillis())
                save(next)
                _note.value = null
                runNow()
            } catch (e: Exception) {
                Logs.w("Dropbox sign-in failed", e)
                _note.value = "That code didn't work. Open Dropbox again for a fresh one, and paste it in full."
            } finally {
                _busy.value = false
            }
        }
    }

    /** Syncs soon, off the main thread. Does nothing while sync is off. */
    fun syncNow() {
        if (_setup.value?.connected != true) return
        worker.execute { runNow() }
    }

    /** A change on this device: note when, and sync a little later so quick edits go together. */
    @Synchronized
    fun noteEdit() {
        val s = _setup.value ?: return
        save(s.copy(changedAt = System.currentTimeMillis()))
        if (!s.connected) return
        pending?.cancel(false)
        pending = worker.schedule({ runNow() }, EDIT_DELAY_S, TimeUnit.SECONDS)
    }

    /** Turns sync off on this device. Data here and in Dropbox stays as it is. */
    @Synchronized
    fun turnOff() {
        pending?.cancel(false)
        _note.value = null
        save(null)
    }

    /**
     * For a closing app: one last sync if sync is on, then waits up to [timeoutMs] for it and
     * for the setup to be saved.
     */
    fun finish(timeoutMs: Long) {
        pending?.cancel(false)
        if (_setup.value?.connected == true) worker.execute { runNow() }
        worker.shutdown()
        worker.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
    }

    private fun runNow() {
        val s = _setup.value ?: return
        if (!s.connected || Repo.loadError != null) return
        _busy.value = true
        try {
            val data = object : SyncRun.Data {
                override fun current(): JournalState = Repo.state.value
                override fun applyMerge(change: (JournalState) -> JournalState) = Repo.applySync(change)
            }
            val (next, outcome) = SyncRun.run(s, DropboxApi(s.appKey), data, System.currentTimeMillis())
            synchronized(this) {
                // Keep an edit time noted while the sync was running.
                val latest = _setup.value
                if (latest == null) return // turned off meanwhile
                save(next.copy(changedAt = maxOf(next.changedAt, latest.changedAt)))
            }
            _note.value = null
            if (!outcome.ok) Logs.w("Sync: ${outcome.message}")
        } catch (e: Exception) {
            Logs.e("Sync failed", e)
            _note.value = "Sync hit a problem it didn't expect. It will try again later."
        } finally {
            _busy.value = false
        }
    }
}
