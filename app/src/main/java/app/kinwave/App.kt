package app.kinwave

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.start(this)
        PlayerHub.start(this)
        Tg.start(this)
    }
}
