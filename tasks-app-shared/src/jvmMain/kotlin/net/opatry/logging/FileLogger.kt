package net.opatry.logging

import net.opatry.tasks.NowProvider
import java.io.File

/**
 * Appends every log line to [file] and forwards it to [delegate] (e.g. console).
 * Intended for debug builds only: agents and humans can read the file after a run.
 */
class FileLogger(
    private val delegate: Logger,
    private val file: File,
    private val nowProvider: NowProvider,
) : Logger {
    init {
        file.absoluteFile.parentFile?.mkdirs()
    }

    private fun write(level: String, message: String) {
        synchronized(this) {
            file.appendText("[${nowProvider.now()}][$level] $message\n")
        }
    }

    override fun logInfo(message: String) {
        delegate.logInfo(message)
        write("info", message)
    }

    override fun logError(message: String) {
        delegate.logError(message)
        write("error", message)
    }

    override fun logError(message: String, e: Exception) {
        delegate.logError(message, e)
        write("error", message)
        synchronized(this) {
            file.appendText(e.stackTraceToString())
        }
    }

    override fun logError(e: Exception) {
        logError(e.message ?: "", e)
    }
}
