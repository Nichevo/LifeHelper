package app.lifehelper

import android.app.Application
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Repo
import app.lifehelper.notify.Reminders
import app.lifehelper.widget.Widgets

class LifeHelperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Assistant.start()
        Repo.onChange = { runCatching { Widgets.refresh(this) } }
        runCatching { Widgets.refresh(this, force = true) }
        runCatching { Reminders.scheduleAll(this, catchUp = true) }
    }
}
