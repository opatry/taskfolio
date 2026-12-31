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
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CrashlyticsLoggerTest {
    private val breadcrumbs = mutableListOf<String>()
    private val errors = mutableListOf<Throwable>()
    private val logger = CrashlyticsLogger(breadcrumbs::add, errors::add)

    @Test
    fun `messages are only breadcrumbs`() {
        logger.logInfo("syncing")
        logger.logError("sync failed")

        assertEquals(listOf("[info] syncing", "[error] sync failed"), breadcrumbs)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `an exception is a breadcrumb and a non-fatal error`() {
        val e = IllegalStateException("boom")

        logger.logError("sync failed", e)

        assertEquals(listOf("[error] sync failed (java.lang.IllegalStateException: boom)"), breadcrumbs)
        assertSame(e, errors.single())
    }

    @Test
    fun `an exception without any message is a non-fatal error`() {
        val e = IllegalStateException("boom")

        logger.logError(e)

        assertSame(e, errors.single())
    }

    @Test
    fun `no network and cancellation are only breadcrumbs`() {
        val expectedErrors = listOf(
            SocketTimeoutException("timeout"),
            UnresolvedAddressException(),
            CancellationException("cancelled"),
            IllegalStateException(SocketTimeoutException("timeout")),
        )

        expectedErrors.forEach { logger.logError("sync failed", it) }

        assertEquals(expectedErrors.size, breadcrumbs.size)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `content of tasks quoted by a JSON error is never reported`() {
        val e = IllegalStateException("Illegal input: my secret task", SerializationException("JSON input: my secret task"))

        logger.logError("sync failed", e)

        val error = errors.single()
        assertFalse(breadcrumbs.any { "secret" in it })
        assertFalse("secret" in error.toString())
        assertNull(error.cause)
        assertContentEquals(e.stackTrace, error.stackTrace)
    }
}
