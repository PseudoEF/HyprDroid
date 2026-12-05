package dev.hyprdroid.launcher

import android.app.Application
import dev.hyprdroid.launcher.ui.HyprStrings

/**
 * Initializes process-wide localized strings before any component runs, including code reached
 * without an activity (services, receivers, instrumentation and the isolated Lua worker).
 */
class HyprDroidApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        HyprStrings.init(this)
    }
}
