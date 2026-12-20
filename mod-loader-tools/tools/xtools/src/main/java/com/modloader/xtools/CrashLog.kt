package com.modloader.xtools

import android.content.Context
import android.util.Log
import java.io.File

/** Keeps the last uncaught exception on disk so the next start can show it. */
object CrashLog {

    private const val FILE_NAME = "last-crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val text = buildString {
                    append("Thread: ").append(thread.name).append('\n')
                    append(Log.getStackTraceString(error))
                }
                File(app.filesDir, FILE_NAME).writeText(text)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Returns the last crash once; the file is removed so it is not shown twice. */
    fun take(context: Context): String? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull()
        file.delete()
        return text
    }

    /** Returns the crash log tail without consuming the file, for diagnostics. */
    fun peek(context: Context, maxLines: Int = 40): String? =
        tail(File(context.filesDir, FILE_NAME), maxLines)

    fun tail(file: File, maxLines: Int = 40): String? =
        com.modloader.xtools.core.Diagnostics.tail(file, maxLines)
}