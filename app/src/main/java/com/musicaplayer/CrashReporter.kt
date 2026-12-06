package com.musicaplayer

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashReporter {
    private const val REPORT_FILE = "last-crash-report.txt"
    private const val MAX_STACK_TRACE_CHARS = 24_000
    private const val MEDIA_UI_EVENTS_FILE = "media-ui-diagnostic.log"
    private const val MAX_MEDIA_UI_EVENTS = 100

    @Synchronized
    fun recordFatal(context: Context, thread: Thread, error: Throwable) {
        runCatching {
            write(
                context,
                buildReport(
                    context = context,
                    category = "CIERRE INESPERADO",
                    threadName = thread.name,
                    error = error,
                    trackTitle = null
                )
            )
        }
    }

    @Synchronized
    fun recordPlaybackError(context: Context, error: Throwable, trackTitle: String?): String {
        val report = buildReport(
            context = context,
            category = "ERROR DE REPRODUCCIÓN",
            threadName = Thread.currentThread().name,
            error = error,
            trackTitle = trackTitle
        )
        runCatching { write(context, report) }
        return report
    }

    fun recordMediaUiEvent(context: Context, event: String, details: String = "") {
        runCatching {
            val file = File(context.filesDir, MEDIA_UI_EVENTS_FILE)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
            val safeEvent = event.replace(Regex("[\\r\\n]"), " ").take(100)
            val safeDetails = details.replace(Regex("[\\r\\n]"), " ").take(500)
            synchronized(this) {
                val lines = if (file.isFile) file.readLines().takeLast(MAX_MEDIA_UI_EVENTS - 1) else emptyList()
                file.writeText((lines + "$timestamp | $safeEvent | $safeDetails").joinToString("\n", postfix = "\n"))
            }
        }
    }

    fun read(context: Context): String? = runCatching {
        val crash = File(context.filesDir, REPORT_FILE).takeIf { it.isFile }?.readText()
        val events = File(context.filesDir, MEDIA_UI_EVENTS_FILE).takeIf { it.isFile }?.readText()
        when {
            crash != null && events != null -> "$crash\n\nDIAGNÓSTICO DE NOTIFICACIÓN Y PANTALLA DE BLOQUEO\n$events"
            crash != null -> crash
            events != null -> "Música - Diagnóstico de notificación y pantalla de bloqueo\n$events"
            else -> null
        }
    }.getOrNull()

    @Synchronized
    fun clear(context: Context) {
        runCatching { File(context.filesDir, REPORT_FILE).delete() }
        runCatching { File(context.filesDir, MEDIA_UI_EVENTS_FILE).delete() }
    }

    private fun buildReport(
        context: Context,
        category: String,
        threadName: String,
        error: Throwable,
        trackTitle: String?
    ): String {
        val stack = StringWriter().also { writer ->
            error.printStackTrace(PrintWriter(writer))
        }.toString().take(MAX_STACK_TRACE_CHARS)
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "desconocida"
        }.getOrDefault("desconocida")
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        return buildString {
            appendLine("M-sica - Reporte de diagnóstico")
            appendLine("Fecha: $timestamp")
            appendLine("Tipo: $category")
            appendLine("Versión de la app: $version")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Hilo: $threadName")
            appendLine("Pista activa: ${trackTitle?.take(160) ?: "No disponible"}")
            appendLine("Error: ${error.javaClass.name}")
            appendLine("Mensaje: ${error.message ?: "Sin mensaje"}")
            appendLine()
            appendLine("Stack trace:")
            append(stack)
        }
    }

    private fun write(context: Context, report: String) {
        val target = File(context.filesDir, REPORT_FILE)
        val temporary = File(context.filesDir, "$REPORT_FILE.tmp")
        temporary.writeText(report)
        if (!temporary.renameTo(target)) {
            target.writeText(report)
            temporary.delete()
        }
    }
}
