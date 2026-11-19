package app.philosophyreader

import android.app.Application
import app.philosophyreader.data.work.Workers

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Workers.scheduleDaily(this)
    }
}
