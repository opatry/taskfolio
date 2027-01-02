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

package net.opatry.tasks.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Google Tasks asks to slow down: insisting would only make it last longer. */
class QuotaSyncTest {
    private fun SyncTestScope.exceedQuota(code: Int = 429, reason: String = "rateLimitExceeded") {
        app.beforeRequest = { _, _ -> throw tasksApiException(code, reason) }
    }

    private suspend fun SyncTestScope.countRequests(block: suspend SyncTestScope.() -> Unit): Int {
        val initialCount = app.requests.size
        block()
        return app.requests.size - initialCount
    }

    @Test
    fun nothing_is_requested_right_after_too_many_requests() = runSyncTest(flatTasks) {
        listOf(
            429 to "rateLimitExceeded",
            403 to "rateLimitExceeded",
            403 to "userRateLimitExceeded",
            403 to "quotaExceeded",
        ).forEach { (code, reason) ->
            clock.advanceBy(30.minutes)
            exceedQuota(code, reason)
            repository.sync()

            val requestCount = countRequests {
                repository.sync()
                repository.updateTaskTitle(taskId("t1"), "t1")
                createTask("B", reason)
            }

            assertEquals(0, requestCount, "$code $reason")
        }
    }

    @Test
    fun changes_made_after_too_many_requests_are_sent_later() = runSyncTest(flatTasks) {
        exceedQuota()
        repository.sync()
        repository.updateTaskTitle(taskId("t1"), "z")
        otherDevice.createTask("B", "remote")
        app.beforeRequest = { _, _ -> }

        repository.sync()
        assertLocalState("A[z, t2, t3] B[]")
        clock.advanceBy(2.minutes)

        assertStateAfterSync("A[z, t2, t3] B[remote]")
    }

    @Test
    fun remaining_lists_are_not_requested_after_too_many_requests() = runSyncTest({
        repeat(20) { seedTaskList("L$it") { task("t$it") } }
    }) {
        val initialState = localState()
        app.beforeRequest = { name, _ -> if (name == "tasks.list") throw tasksApiException(429, "rateLimitExceeded") }

        val requestCount = countRequests { runCatching { repository.sync() } }

        // task lists, then the few ones requested at once
        assertTrue(requestCount in 2..5, "$requestCount requests")
        assertLocalState(initialState)
    }

    @Test
    fun several_requests_refused_at_once_count_as_a_single_failure() = runSyncTest({
        repeat(4) { seedTaskList("L$it") { task("t$it") } }
    }) {
        val pendingCount = MutableStateFlow(0)
        app.beforeRequest = { name, _ ->
            if (name == "tasks.list") {
                pendingCount.update { it + 1 }
                pendingCount.first { it == 4 }
                throw tasksApiException(429, "rateLimitExceeded")
            }
        }
        runCatching { repository.sync() }
        app.beforeRequest = { _, _ -> }

        clock.advanceBy(1.minutes)

        assertEquals(5, countRequests { repository.sync() })
    }

    @Test
    fun waiting_time_increases_while_there_are_too_many_requests() = runSyncTest(flatTasks) {
        exceedQuota()

        // one attempt every minute at most
        val requestCount = countRequests {
            repeat(60) {
                repository.sync()
                clock.advanceBy(1.minutes)
            }
        }

        // after 0, 1, 3, 8, 18, 28, 38, 48, 58 minutes
        assertEquals(9, requestCount)
    }

    @Test
    fun waiting_time_is_short_again_once_requests_are_accepted() = runSyncTest(flatTasks) {
        exceedQuota()
        repeat(3) {
            repository.sync()
            clock.advanceBy(10.minutes)
        }
        app.beforeRequest = { _, _ -> }
        repository.sync()

        exceedQuota()
        repository.sync()
        clock.advanceBy(2.minutes)

        assertEquals(1, countRequests { repository.sync() })
    }
}
