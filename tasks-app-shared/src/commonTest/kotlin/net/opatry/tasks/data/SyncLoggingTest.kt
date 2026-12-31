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

import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import net.opatry.google.tasks.TasksApiException
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Failures the user isn't told about can still be investigated. */
class SyncLoggingTest {
    private fun SyncTestScope.failOn(requestName: String, e: Exception) {
        app.beforeRequest = { name, _ -> if (name == requestName) throw e }
    }

    @Test
    fun successful_sync_logs_no_error() = runSyncTest(flatTasks) {
        repository.updateTaskTitle(taskId("t1"), "z")
        repository.sync()

        assertTrue(logger.exceptions.isEmpty())
    }

    @Test
    fun change_refused_by_google_tasks_is_logged() = runSyncTest(flatTasks) {
        failOn("tasks.update", tasksApiException(400, "invalid"))

        repository.updateTaskTitle(taskId("t1"), "z")
        repository.sync()

        val e = assertIs<TasksApiException>(logger.exceptions.first())
        assertTrue(e.message.orEmpty().startsWith("400"))
    }

    @Test
    fun unreadable_response_to_a_change_is_logged() = runSyncTest(flatTasks) {
        failOn("tasks.update", SerializationException("not JSON"))

        repository.updateTaskTitle(taskId("t1"), "z")
        repository.sync()

        assertIs<SerializationException>(logger.exceptions.first())
    }

    @Test
    fun change_not_sent_is_logged() = runSyncTest(flatTasks) {
        app.isNetworkAvailable = false

        repository.updateTaskTitle(taskId("t1"), "z")
        repository.sync()

        assertIs<IOException>(logger.exceptions.first())
    }

    @Test
    fun failure_to_fetch_task_lists_is_logged() = runSyncTest(flatTasks) {
        failOn("tasklists.list", tasksApiException(500, "backendError"))

        repository.sync()

        assertIs<TasksApiException>(logger.exceptions.single())
    }
}
