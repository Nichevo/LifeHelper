package app.lifehelper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import app.lifehelper.core.JournalLink
import app.lifehelper.core.JournalNotes

/**
 * What the shared screens need from the device they run on: the phone or the PC. Anything here
 * is done differently on each, or can only be done on one (a PC can't place a call).
 */
interface Platform {
    /** "phone" or "PC", for wording such as "on this phone". */
    val deviceName: String

    /** Two-letter country code, to show the right crisis lines. */
    fun countryCode(): String

    /** Whether this device can start a call or a text itself. If not, numbers are shown to use on a phone. */
    val canCall: Boolean
    fun call(number: String)
    fun text(number: String)

    /** Offers [text] to other apps, such as a chat app. */
    fun share(text: String, title: String)

    /** Puts [text] on the clipboard and says so. */
    fun copy(text: String, confirmation: String)
    fun toast(text: String)

    /** Cards on the Me tab that work differently on each device. */
    @Composable fun RemindersCard()
    @Composable fun WidgetsCard()
    @Composable fun AiCard()
    @Composable fun DataCard()

    /** Links from the person's own journal notes. Only the PC reads them; the phone shows nothing here. */
    @Composable fun NotesCard() {}

    /** Me > Time from LifeData. The PC reads the files; the phone only shows what has come over by sync. */
    @Composable fun TimeCard() = TimeSpentCard(reader = null)

    /** Me > Body stress from HealthDashboard. The PC adds the shared folder and the mood switch; the phone only shows what sync brought. */
    @Composable fun HealthCard() = HealthDaysCard(exchange = null)

    /** Whether this device has home-screen widgets to set up. */
    val hasWidgets: Boolean get() = true

    /** Whether [NotesCard] shows anything here, so Me lists it only where it does. */
    val hasNotes: Boolean get() = false

    /**
     * Starts a new note about a question in the person's own notes app, for someone who keeps
     * their journal there. Null when there's no notes app to write in, so writing happens here.
     */
    @Composable fun noteWriter(): ((question: String) -> Unit)? = null

    /** The newest journal note on this device, to show again. Its text is never saved by the app. */
    @Composable fun lastNote(): NotePeek? = null

    /** The journal notes written on a day, where this device can read them. */
    @Composable fun notesOn(day: Long): List<NotePeek> = emptyList()

    /** What the notes behind these links say about whoever each link is about, where this device can read them. */
    @Composable fun notesAbout(links: List<JournalLink>): List<NotePeek> = emptyList()

    /**
     * The person's own journal on this device, to read beside what the app knows. It keeps up
     * with notes as they're saved. Null where it can't be read, or before a folder is chosen.
     */
    @Composable fun journal(): JournalShelf? = null

    /** Installing new builds from inside the app. The PC has it; the phone updates from its APK. */
    @Composable fun UpdatesCard() {}
    val hasUpdates: Boolean get() = false

    /** One line for the Updates row in Settings, such as "Build 87 is out". */
    @Composable fun updatesSummary(): String = ""

    /**
     * A small button beside the tabs, shown only while a new build is waiting to be installed.
     * [compact] is for the narrow rail. The phone shows nothing.
     */
    @Composable fun UpdateBadge(compact: Boolean) {}
}

/** The start of a journal note. [open] shows the whole note in the app it was written in. */
class NotePeek(val day: Long, val text: String, val title: String = "", val open: () -> Unit)

/** The journal notes this device can read, in no order. Nothing here changes a note: [open] shows it in the app it was written in. */
class JournalShelf(val notes: List<JournalNotes.Note>, val reading: Boolean, val problem: String? = null, val open: (JournalNotes.Note) -> Unit)

val LocalPlatform = staticCompositionLocalOf<Platform> { error("No Platform provided") }

/** The system back gesture or button, where the device has one. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** "this phone" or "this PC". */
@Composable
fun thisDevice(): String = "this " + LocalPlatform.current.deviceName
