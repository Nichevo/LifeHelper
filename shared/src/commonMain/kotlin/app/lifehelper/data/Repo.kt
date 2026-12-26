package app.lifehelper.data

import app.lifehelper.core.CardDeck
import app.lifehelper.core.ConversationCards
import app.lifehelper.core.Journal
import app.lifehelper.core.JournalState
import app.lifehelper.core.Library
import app.lifehelper.core.LibraryItem
import app.lifehelper.core.ProfileLogic
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The single source of truth for the app's data. Changes apply in memory at once
 * and are written to the encrypted file on a background thread, in order.
 */
object Repo {
    private val writer = Executors.newSingleThreadExecutor()
    private val _state = MutableStateFlow(JournalState())
    val state: StateFlow<JournalState> = _state.asStateFlow()

    lateinit var library: List<LibraryItem>
        private set
    lateinit var byId: Map<String, LibraryItem>
        private set
    lateinit var decks: List<CardDeck>
        private set

    /** Set while the last attempt to save failed; cleared by the next one that works. */
    @Volatile var saveError: String? = null
        private set

    /** Set if the saved file could not be read; the app then refuses to overwrite it. */
    var loadError: String? = null
        private set

    private lateinit var store: TextStore

    val ready: Boolean get() = ::store.isInitialized

    /** [libraryJson] and [cardsJson] are the bundled prompt library and conversation cards. */
    fun init(store: TextStore, libraryJson: String, cardsJson: String) {
        if (::store.isInitialized) return
        this.store = store
        library = Library.parse(libraryJson)
        byId = library.associateBy { it.id }
        decks = ConversationCards.parse(cardsJson)
        try {
            store.read()?.let { _state.value = open(it) }
        } catch (e: Exception) {
            Logs.e("Could not read saved data", e)
            loadError = "Saved data could not be opened. Nothing will be overwritten."
        }
    }

    /** Reads saved data, with quick answers in the current wording. */
    private fun open(json: String): JournalState = ProfileLogic.refreshFacts(Journal.decode(json), byId)

    /** Called after each change, on the caller's thread. Used to refresh widgets. */
    @Volatile var onChange: (() -> Unit)? = null

    fun today(): Long = LocalDate.now().toEpochDay()

    /** Local hour, 0 to 23, so prompts fit the time of day. */
    fun hour(): Int = java.time.LocalTime.now().hour

    /** Called after each change made on this phone (not ones taken in from another device). */
    @Volatile var onEdit: (() -> Unit)? = null

    @Synchronized
    fun update(change: (JournalState) -> JournalState) {
        commit(change(_state.value))
        if (loadError == null) onEdit?.invoke()
    }

    /** Takes in changes from another device: saved like any change, but not counted as an edit here. */
    @Synchronized
    fun applySync(change: (JournalState) -> JournalState) {
        if (loadError != null) return
        commit(change(_state.value))
    }

    private fun commit(next: JournalState) {
        _state.value = next
        if (loadError != null) return
        onChange?.invoke()
        writer.execute {
            try {
                store.write(Journal.encode(next))
                saveError = null
            } catch (e: Exception) {
                Logs.e("Could not save", e)
                saveError = e.message ?: e.javaClass.simpleName
            }
        }
    }

    /** Deletes every entry, log and profile detail, on the phone. */
    @Synchronized
    fun eraseEverything() {
        _state.value = JournalState()
        loadError = null
        onChange?.invoke()
        writer.execute { store.delete() }
    }

    /** For a closing app: waits up to [timeoutMs] for every change so far to be on disk. */
    fun close(timeoutMs: Long) {
        writer.shutdown()
        writer.awaitTermination(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    /**
     * Waits up to [timeoutMs] for every change so far to be written. True if they all were and
     * the last write worked, so nothing would be lost if the app closed now.
     */
    fun flush(timeoutMs: Long): Boolean = try {
        writer.submit {}.get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        saveError == null
    } catch (e: Exception) {
        false
    }

    /** Runs [done] once every change so far is on disk. For receivers, whose process may be stopped right after. */
    fun whenSaved(done: () -> Unit) = writer.execute(done)

    /** Replaces everything with a restored backup. Throws if the text is not a valid backup. */
    @Synchronized
    fun restore(json: String) {
        val restored = open(json)
        loadError = null
        update { restored }
    }

    fun exportJson(): String = Journal.encode(_state.value)
}
