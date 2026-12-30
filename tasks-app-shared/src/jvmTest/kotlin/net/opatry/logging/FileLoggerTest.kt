package net.opatry.logging

import net.opatry.tasks.NowProvider
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.time.Instant

class FileLoggerTest {
    private class RecordingLogger : Logger {
        val messages = mutableListOf<String>()
        override fun logInfo(message: String) {
            messages += "info:$message"
        }

        override fun logError(message: String) {
            messages += "error:$message"
        }

        override fun logError(message: String, e: Exception) {
            messages += "error:$message"
        }

        override fun logError(e: Exception) {
            messages += "error:${e.message}"
        }
    }

    private val now = NowProvider { Instant.parse("2026-01-02T03:04:05Z") }

    private fun newLogFile() = Files.createTempFile("taskfolio-test", ".log").toFile().apply { deleteOnExit() }

    @Test
    fun `Given a file logger, When logging info and error, Then both lines are written to the file and forwarded to the delegate`() {
        val file = newLogFile()
        val delegate = RecordingLogger()
        val logger = FileLogger(delegate, file, now)

        logger.logInfo("syncing")
        logger.logError("sync failed", IllegalStateException("boom"))

        val lines = file.readLines()
        assertEquals("[2026-01-02T03:04:05Z][info] syncing", lines[0])
        assertEquals("[2026-01-02T03:04:05Z][error] sync failed", lines[1])
        assertContains(file.readText(), "IllegalStateException: boom")
        assertEquals(listOf("info:syncing", "error:sync failed"), delegate.messages)
    }

    @Test
    fun `Given a log file with previous content, When a file logger is created, Then previous content is kept`() {
        val file = newLogFile()
        file.writeText("previous session\n")

        FileLogger(RecordingLogger(), file, now).logInfo("new session")

        val lines = file.readLines()
        assertEquals("previous session", lines[0])
        assertEquals("[2026-01-02T03:04:05Z][info] new session", lines[1])
        assertEquals(2, lines.size)
    }
}
