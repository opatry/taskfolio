/*
 * Copyright (c) 2026 Olivier Patry
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense,
 * and/or sell copies of the Software, and to permit persons to whom the Software
 * is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.opatry.logging

import io.ktor.util.network.UnresolvedAddressException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException

/** Same stack trace as [e], without its message nor its causes. */
private class RedactedException(message: String, e: Exception) : Exception(message) {
    init {
        stackTrace = e.stackTrace
    }
}

/**
 * Messages are breadcrumbs, attached to next crash or non-fatal error. Exceptions are non-fatal errors, except the ones
 * expected in a normal use: no network, or cancellation.
 *
 * @param addBreadcrumb see `FirebaseCrashlytics.log`.
 * @param recordError see `FirebaseCrashlytics.recordException`.
 */
class CrashlyticsLogger(
    private val addBreadcrumb: (String) -> Unit,
    private val recordError: (Throwable) -> Unit,
) : Logger {
    override fun logInfo(message: String) = addBreadcrumb("[info] $message")

    override fun logError(message: String) = addBreadcrumb("[error] $message")

    override fun logError(message: String, e: Exception) {
        val causes = generateSequence<Throwable>(e, Throwable::cause).take(10).toList()
        when {
            // its message quotes the JSON, with the content of tasks
            causes.any { it is SerializationException } -> {
                logError("$message (unreadable JSON)")
                recordError(RedactedException("Unreadable JSON", e))
            }

            causes.any { it.isExpected } -> logError("$message ($e)")

            else -> {
                logError("$message ($e)")
                recordError(e)
            }
        }
    }

    override fun logError(e: Exception) = logError("Unexpected error", e)

    private val Throwable.isExpected: Boolean
        get() = this is IOException || this is UnresolvedAddressException || this is CancellationException
}
