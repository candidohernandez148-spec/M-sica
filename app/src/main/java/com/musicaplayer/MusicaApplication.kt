package com.musicaplayer

import android.app.Application
import android.os.Process
import dagger.hilt.android.HiltAndroidApp
import kotlin.system.exitProcess

@HiltAndroidApp
class MusicaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppUpdateScheduler.ensureScheduled(this)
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
