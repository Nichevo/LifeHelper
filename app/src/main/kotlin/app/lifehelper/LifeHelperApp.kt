package app.lifehelper

import android.app.Application
import app.lifehelper.ai.Assistant
import app.lifehelper.data.Repo

class LifeHelperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Assistant.start()
    }
}
