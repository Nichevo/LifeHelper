package app.lifehelper.desktop

import app.lifehelper.core.JournalState
import app.lifehelper.core.ReminderKind
import app.lifehelper.core.ReminderPlan
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Check-in reminders from the tray, while LifeHelper is running on this PC. Off until turned on,
 * so someone with reminders on the phone doesn't get each one twice. Times and quiet hours are
 * this PC's own, as on the phone they are the phone's.
 */
object PcReminders {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    fun load() { _on.value = Prefs.get(ON_KEY) == "true" }

    fun setOn(value: Boolean) {
        Prefs.set(ON_KEY, value.toString())
        _on.value = value
        // Count from now, so turning them on doesn't send the ones from earlier today.
        if (value) ReminderKind.entries.forEach { markFired(it, LocalDateTime.now()) }
    }

    fun lastFired(kind: ReminderKind): LocalDateTime? = Prefs.get("reminder.last.${kind.name}")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun markFired(kind: ReminderKind, at: LocalDateTime) = Prefs.set("reminder.last.${kind.name}", at.toString())

    /**
     * Reminders that are due at [now] and haven't been shown yet. One missed while the PC slept
     * still comes, for up to an hour; later than that it waits for its next time.
     */
    fun due(state: JournalState, now: LocalDateTime, lastFired: (ReminderKind) -> LocalDateTime?): List<ReminderKind> {
        val s = state.settings.reminders
        return s.reminders.filter { r ->
            val at = ReminderPlan.nextOrMissed(r, s, now, lastFired(r.kind)) ?: return@filter false
            !at.isAfter(now) && !ReminderPlan.alreadyFired(r, s, now, lastFired(r.kind))
        }.map { it.kind }
    }

    /** Shows what is due. [show] gets the reminder's own wording, never anything the person wrote. */
    fun tick(state: JournalState, now: LocalDateTime, today: Long, show: (ReminderKind) -> Unit) {
        if (!_on.value) return
        due(state, now, ::lastFired).forEach { kind ->
            markFired(kind, now)
            if (ReminderPlan.shouldShow(kind, state, today)) show(kind)
        }
    }

    private const val ON_KEY = "reminders.on"
}

/** Starting LifeHelper, in the tray, when the person signs in to Windows. */
object WindowsStartup {
    private const val RUN_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val NAME = "LifeHelper"

    /** The installed app's own launcher. Missing when run from a build, so there's nothing to register. */
    private val exe: String? get() = System.getProperty("jpackage.app-path")

    val supported: Boolean get() = DataDir.isWindows && exe != null

    fun isOn(): Boolean = supported && runCatching { Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, NAME) }.getOrDefault(false)

    fun set(on: Boolean) {
        if (!supported) return
        runCatching {
            if (on) Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, NAME, "\"$exe\" $BACKGROUND")
            else if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, NAME)) Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, NAME)
        }
    }

    /** Passed when Windows starts the app: it opens in the tray, without a window. */
    const val BACKGROUND = "--background"
}
