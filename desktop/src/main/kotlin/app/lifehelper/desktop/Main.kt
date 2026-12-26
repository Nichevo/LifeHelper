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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import app.lifehelper.data.SyncManager
import app.lifehelper.ui.AppShell
import app.lifehelper.ui.LocalPlatform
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
    val ollama = Ollama()
    Assistant.model = ollama
    Assistant.start()
    Notes.load()
    return ollama
}

/**
 * Holds a lock on the data folder while the app is open, so a second copy can't write over the
 * first one's changes. Null if another copy already holds it.
 */
fun lockDataDir(): FileLock? = runCatching {
    FileChannel.open(File(DataDir.dir, ".lock").toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE).tryLock()
}.getOrNull()

fun main() {
    val lock = lockDataDir()
    if (lock == null) {
        JOptionPane.showMessageDialog(null, "LifeHelper is already open on this PC.", "LifeHelper", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    val ollama = startData()
    val platform = DesktopPlatform(ollama)
    application {
        val windowState = rememberWindowState(size = DpSize(1240.dp, 880.dp))
        Window(
            title = "LifeHelper",
            state = windowState,
            icon = rememberVectorPainter(AppIcon),
            onCloseRequest = {
                // Finish saving and one last sync before the app goes, then quit.
                platform.frame?.isVisible = false
                SyncManager.finish(timeoutMs = 20_000)
                Repo.close(timeoutMs = 10_000)
                lock.release()
                exitApplication()
                exitProcess(0)
            },
        ) {
            platform.frame = window
            // Picks up the phone's changes when the window comes back to the front, at most once a minute.
            DisposableEffect(window) {
                var last = 0L
                val focus = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent?) {
                        val now = System.currentTimeMillis()
                        if (now - last < FOCUS_SYNC_GAP_MS) return
                        last = now
                        SyncManager.syncNow()
                    }
                }
                window.addWindowFocusListener(focus)
                onDispose { window.removeWindowFocusListener(focus) }
            }
            // A PC window can stay open all day: sync now and then, and notice when Ollama starts.
            LaunchedEffect(Unit) {
                var minutes = 0
                while (true) {
                    delay(60_000)
                    minutes++
                    if (ollama.state.value != Ollama.State.READY) ollama.refresh()
                    if (minutes % SYNC_EVERY_MIN == 0) SyncManager.syncNow()
                }
            }
            CompositionLocalProvider(LocalPlatform provides platform) {
                LifeHelperTheme {
                    Box(Modifier.fillMaxSize()) {
                        AppShell()
                        Note(platform)
                    }
                }
            }
        }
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
