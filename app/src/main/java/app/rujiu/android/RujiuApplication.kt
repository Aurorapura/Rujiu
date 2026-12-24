package app.rujiu.android

import android.app.Application
import app.rujiu.android.core.crash.CrashHandler

class RujiuApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Install before any activity or graph object exists. This only records a small local
        // file and then delegates to the platform's handler; it can never block a normal launch
        // (or the crash path) if installation itself fails.
        try {
            CrashHandler.install(this)
        } catch (_: Throwable) {
            // Best effort only: a missing crash recorder must never stop the app from starting.
        }
    }
}
