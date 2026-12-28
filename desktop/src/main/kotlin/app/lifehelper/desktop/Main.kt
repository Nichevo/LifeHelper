package app.lifehelper.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import app.lifehelper.data.SyncManager
import app.lifehelper.ui.AppKeys
import app.lifehelper.ui.AppShell
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.flow.collectLatest
import app.lifehelper.ui.LocalPlatform
import app.lifehelper.ui.MePage
import app.lifehelper.ui.Navigation
import androidx.compose.ui.input.pointer.pointerInput
import app.lifehelper.ui.theme.LifeHelperTheme
import app.lifehelper.ui.theme.Palette
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.io.PrintWriter
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import javax.swing.JOptionPane
import kotlin.system.exitProcess
import kotlinx.coroutines.delay

/** Opens the data on this PC. Same steps as the phone's start-up, with the PC's storage and model. */
fun startData(protector: Protector = defaultProtector()): Ollama {
    val dir = DataDir.dir
    val log = File(dir, "lifehelper.log")
    Logs.sink = { level, message, error ->
        runCatching {
            PrintWriter(java.io.FileOutputStream(log, true).writer()).use { w ->
                w.println("${LocalDateTime.now()} $level $message")
                error?.printStackTrace(w)
            }
        }
    }
    fun resource(path: String) = Thread.currentThread().contextClassLoader.getResource(path)!!.readText()
    Repo.init(DesktopStore(dir, "journal.bin", protector), resource("library/library.json"), resource("library/cards.json"))
    SyncManager.init(DesktopStore(dir, "sync.bin", protector), device = "pc", other = "phone")
    Repo.onEdit = { SyncManager.noteEdit() }
    // Forge (or another program) can pause the AI here while it needs the graphics card.
    val gpu = GpuPause()
    val ollama = Ollama(gpu = gpu)
    gpu.onResume = { Notes.refresh() }
    gpu.start()
    Assistant.model = ollama
    Assistant.start()
    Notes.load()
    TimeFeed.load()
    TimeFeed.readIfStale()
    HealthExchange.load()
    HealthExchange.tick()
    // Windows signing out or shutting down: let the last change finish writing.
    Runtime.getRuntime().addShutdownHook(Thread { Repo.close(timeoutMs = 3_000) })
    return ollama
}

/**
 * Holds a lock on the data folder while the app is open, so a second copy can't write over the
 * first one's changes. Null if another copy already holds it.
 */
fun lockDataDir(): FileLock? = runCatching {
    FileChannel.open(File(DataDir.dir, ".lock").toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE).tryLock()
}.getOrNull()

fun main(args: Array<String>) {
    val lock = lockDataDir()
    if (lock == null) {
        JOptionPane.showMessageDialog(null, "LifeHelper is already open on this PC.", "LifeHelper", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    val ollama = startData()
    PcReminders.load()
    PcLock.start()
    val platform = DesktopPlatform(ollama)
    // Right after an update: "This is now build N."
    Updates.start()?.let(platform::toast)
    // Started by Windows at sign-in: stay in the tray until the person opens the window.
    val background = WindowsStartup.BACKGROUND in args
    application {
        val place = remember { WindowPlace.load() }
        val windowState = rememberWindowState(placement = place.placement, position = place.position, size = place.size)
        var visible by remember { mutableStateOf(!background || !isTraySupported) }
        val tray = rememberTrayState()
        val locked by PcLock.locked.collectAsState()
        val remindersOn by PcReminders.on.collectAsState()
        val updates by Updates.view.collectAsState()

        fun show() {
            visible = true
            platform.frame?.let { it.isVisible = true; it.toFront(); it.requestFocus() }
        }

        var closing by remember { mutableStateOf(false) }

        /**
         * Finishes saving and one last sync, then ends the process. The window stays up meanwhile
         * with a note, so nothing looks closed while LifeHelper is still running and its files
         * are still in use.
         */
        fun quit() {
            if (closing) return
            closing = true
            show() // also from the tray, so a LifeHelper that is still running never looks closed
            Thread({
                SyncManager.finish(timeoutMs = 15_000)
                Repo.close(timeoutMs = 10_000)
                lock.release()
                exitProcess(0)
            }, "quit").start()
        }
        platform.quit = ::quit

        if (isTraySupported) {
            platform.notifier = { title, text -> tray.sendNotification(Notification(title, text, Notification.Type.None)) }
            Tray(
                icon = rememberVectorPainter(AppIcon),
                state = tray,
                tooltip = "LifeHelper",
                // A double-click on the icon, or a click on a reminder, opens the window.
                onAction = ::show,
                menu = {
                    Item("Open LifeHelper", onClick = ::show)
                    updates.available?.let { r ->
                        Item("New build ${r.number}", onClick = { show(); Navigation.request.value = Navigation.Me(MePage.UPDATES) })
                    }
                    Item("Sync now", onClick = { SyncManager.syncNow() })
                    Separator()
                    Item("Quit LifeHelper", onClick = ::quit)
                },
            )
        }

        // These keep going while the window is hidden in the tray.
        LaunchedEffect(Unit) {
            var minutes = 0
            while (true) {
                delay(60_000)
                minutes++
                // Notice when Ollama starts, and sync now and then: a PC app can stay open all day.
                if (ollama.state.value != Ollama.State.READY) ollama.refresh()
                // New days from LifeData arrive overnight through Dropbox.
                TimeFeed.readIfStale()
                // Stress days from HealthDashboard, and the mood file when sharing is on.
                HealthExchange.tick()
                if (minutes % SYNC_EVERY_MIN == 0) SyncManager.syncNow()
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                PcReminders.tick(Repo.state.value, LocalDateTime.now(), Repo.today(), platform::remind)
                delay(30_000)
            }
        }
        // Looks for a new build soon after opening and then every few hours, never holding up the
        // start, and says so once per build. Installing always waits for a click.
        LaunchedEffect(Unit) {
            delay(if (Updates.installByItself) 3_000 else 30_000)
            while (true) {
                if (Updates.due()) {
                    val r = Updates.check(manual = false)
                    if (r != null && Prefs.get(TOLD_BUILD_KEY) != r.number.toString()) {
                        Prefs.set(TOLD_BUILD_KEY, r.number.toString())
                        platform.notifier?.invoke("LifeHelper build ${r.number} is out", "Click New build ${r.number} in LifeHelper to see what's new and update.")
                            ?: platform.toast("Build ${r.number} is out. Click New build ${r.number} to see what's new.")
                    }
                    // Only for the build's own end-to-end check, against a stand-in on this PC.
                    if (r != null && Updates.installByItself && Prefs.get(TRIED_KEY) != r.number.toString()) {
                        Prefs.set(TRIED_KEY, r.number.toString())
                        Updates.install(r, ::quit)
                    }
                }
                delay(5 * 60_000L)
            }
        }

        Window(
            title = "LifeHelper",
            state = windowState,
            visible = visible,
            icon = rememberVectorPainter(AppIcon),
            onPreviewKeyEvent = { e ->
                when {
                    // The lock screen takes the keys while it shows.
                    locked -> false
                    e.type == KeyEventType.KeyDown && e.isCtrlPressed && e.key == Key.L && PcLock.isSet -> { PcLock.lockNow(); true }
                    else -> AppKeys.handle(e)
                }
            },
            onCloseRequest = {
                if (remindersOn && isTraySupported) {
                    // Keeps running so reminders can come. Said once, the first time.
                    visible = false
                    PcLock.wentAway()
                    if (Prefs.get(TRAY_TOLD_KEY) == null) {
                        Prefs.set(TRAY_TOLD_KEY, "1")
                        platform.notifier?.invoke("LifeHelper is still running", "Reminders come from here. To close it fully, right-click the tray icon and choose Quit.")
                    }
                } else {
                    quit()
                }
            },
        ) {
            platform.frame = window
            LaunchedEffect(window) { window.minimumSize = java.awt.Dimension(420, 560) }
            LaunchedEffect(windowState) {
                snapshotFlow { Triple(windowState.size, windowState.position, windowState.placement) }.collectLatest { (size, position, placement) ->
                    delay(800)
                    WindowPlace.save(size, position, placement)
                }
            }
            DisposableEffect(window) {
                var last = 0L
                val focus = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent?) {
                        PcLock.cameBack()
                        // Picks up the phone's changes when the window comes back to the front, at most once a minute.
                        val now = System.currentTimeMillis()
                        if (now - last < FOCUS_SYNC_GAP_MS) return
                        last = now
                        SyncManager.syncNow()
                    }

                    override fun windowLostFocus(e: WindowEvent?) = PcLock.wentAway()
                }
                window.addWindowFocusListener(focus)
                onDispose { window.removeWindowFocusListener(focus) }
            }
            CompositionLocalProvider(LocalPlatform provides platform) {
                LifeHelperTheme {
                    Box(Modifier.fillMaxSize()) {
                        AppShell()
                        Note(platform)
                        if (locked) PcLockScreen()
                        if (closing) Closing()
                    }
                }
            }
        }
    }
}

private const val TRAY_TOLD_KEY = "tray.told"
private const val TOLD_BUILD_KEY = "updates.toldBuild"
private const val TRIED_KEY = "updates.testInstalled"

/** Shown over everything while LifeHelper saves and syncs before it closes. */
@Composable
private fun Closing() {
    Box(
        Modifier.fillMaxSize().background(Palette.Ground)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        contentAlignment = Alignment.Center,
    ) {
        Text("Saving and syncing before LifeHelper closes…", color = Palette.Ink, fontSize = 16.sp)
    }
}
private const val FOCUS_SYNC_GAP_MS = 60_000L
private const val SYNC_EVERY_MIN = 10

/** A toast at the bottom of the window. */
@Composable
private fun Note(platform: DesktopPlatform) {
    val note by platform.note.collectAsState()
    val text = note ?: return
    LaunchedEffect(text) {
        delay(3_000)
        platform.clearNote()
    }
    Box(Modifier.fillMaxSize().padding(bottom = 28.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            text, color = Palette.NightText, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Night)
                .clickable { platform.clearNote() }.padding(horizontal = 18.dp, vertical = 12.dp),
        )
    }
}
