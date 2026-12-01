package com.musicaplayer

import android.app.Application
import android.os.Process
import kotlin.system.exitProcess

class MornyeApplication : Application() {
    override fun onCreate() {
        super.onCreate()\n        AppUpdateScheduler.ensureScheduled(this)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            CrashReporter.recordFatal(this, thread, error)
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
