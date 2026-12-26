package app.lifehelper

import android.app.Application
import android.util.Log
import app.lifehelper.ai.OnDeviceModel
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Logs
import app.lifehelper.data.Repo
import app.lifehelper.data.SecureStore
import app.lifehelper.data.SyncManager
import app.lifehelper.notify.Reminders
import app.lifehelper.widget.Widgets

class LifeHelperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Logs.sink = { level, message, error ->
            if (level == 'E') Log.e("LifeHelper", message, error) else Log.w("LifeHelper", message, error)
        }
        initData(this)
        Assistant.model = OnDeviceModel
        Repo.onEdit = { SyncManager.noteEdit() }
        Assistant.start()
        Repo.onChange = { runCatching { Widgets.refresh(this) } }
        runCatching { Widgets.refresh(this, force = true) }
        runCatching { Reminders.scheduleAll(this, catchUp = true) }
    }
}

/**
 * Opens the saved data. Safe to call more than once: receivers call it too, since the system
 * can start one before the app has finished starting.
 */
fun initData(context: android.content.Context) {
    if (Repo.ready) return
    val c = context.applicationContext
    Repo.init(
        SecureStore(c, "journal.bin"),
        c.assets.open("library/library.json").bufferedReader().use { it.readText() },
        c.assets.open("library/cards.json").bufferedReader().use { it.readText() },
    )
    SyncManager.init(SecureStore(c, "sync.bin"))
}
