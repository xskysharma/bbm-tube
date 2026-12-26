package com.streamtube.app

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Keeps the last crash on the phone, to share by hand from Settings › About. Nothing is sent. */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun install(context: Context) {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }
                file(context).writeText(
                    "BBM-Tube ${BuildConfig.VERSION_NAME}\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                        "${java.util.Date()}\nThread: ${thread.name}\n\n${trace.toString().take(60_000)}"
                )
            }
            before?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = file(context).takeIf { it.exists() }?.readText()
    /** The last time Android closed the app because it no longer answered, with what it was doing then. */
    fun freeze(context: Context): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        return runCatching {
            val last = context.getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, 8)
                .firstOrNull { it.reason == android.app.ApplicationExitInfo.REASON_ANR } ?: return null
            val trace = last.traceInputStream?.bufferedReader()?.use { r -> r.readText().take(60_000) }.orEmpty()
            "BBM-Tube ${BuildConfig.VERSION_NAME} stopped answering\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n${java.util.Date(last.timestamp)}\n${last.description.orEmpty()}\n\n$trace"
        }.getOrNull()
    }

    fun clear(context: Context) { file(context).delete() }
}
