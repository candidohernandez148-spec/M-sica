package com.musicaplayer

import android.app.Application
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

/**
 * Captures fatal JVM failures in the Flutter/Media3 process.
 *
 * Flutter-side diagnostics cannot observe a process death that happens before
 * a platform-channel error is returned. This breadcrumb is persisted before
 * delegating to Android's previous crash handler.
 */
class MusicaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))
                val prefs = getSharedPreferences("musica_diagnostics", MODE_PRIVATE)
                val events = JSONArray(prefs.getString("native_events", "[]"))
                events.put(JSONObject().apply {
                    put("time", System.currentTimeMillis())
                    put("component", "fatal_process_exception")
                    put("thread", thread.name)
                    put("error", error.toString())
                    put("stack", writer.toString().take(16_000))
                })
                while (events.length() > 100) events.remove(0)
                prefs.edit().putString("native_events", events.toString()).commit()
            }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
