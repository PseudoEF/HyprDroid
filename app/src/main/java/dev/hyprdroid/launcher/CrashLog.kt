package dev.hyprdroid.launcher

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZonedDateTime

/**
 * The last crash of the main process, kept on this device only (never sent anywhere) so a tester can
 * read it with `crashlog` in a terminal tile and share it. Isolated Lua workers are separate processes.
 */
internal object CrashLog {
    private const val LIMIT = 24 * 1024

    fun install(context: Context) {
        val file = file(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(file, thread.name, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = file(context).takeIf { it.isFile }?.readText()

    fun clear(context: Context) {
        file(context).delete()
    }

    private fun write(file: File, thread: String, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val text = "HyprDroid ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${ZonedDateTime.now()} · thread $thread\n$trace"
        file.parentFile?.mkdirs()
        file.writeText(text.take(LIMIT))
    }

    private fun file(context: Context) = context.applicationContext.filesDir.resolve("crash/last.txt")
}
