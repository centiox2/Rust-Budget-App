package com.centiox.verdant

import android.app.Application
import java.io.File

/** Installs the offline error log before anything else runs. */
class VerdantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Diagnostics.install(this)
    }
}

object Diagnostics {
    @Volatile private var installed = false

    fun install(app: Application) {
        if (installed) return
        installed = true
        val file = File(app.filesDir, "verdant-errors.log")
        runCatching { if (file.exists()) ErrorLog.load(file.readLines().takeLast(200)) }
        ErrorLog.sink = { line ->
            runCatching {
                file.appendText(line.replace('\n', ' ') + "\n")
                // Keep the file small: rewrite with the newest lines once it grows.
                if (file.length() > 64_000) file.writeText(ErrorLog.entries().joinToString("\n", postfix = "\n"))
            }
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = error.stackTrace.take(6).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                ErrorLog.add("${kotlin.time.Clock.System.now()} · crash on ${thread.name} · ${error::class.simpleName}: ${error.message.orEmpty().take(200)} · $trace")
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
