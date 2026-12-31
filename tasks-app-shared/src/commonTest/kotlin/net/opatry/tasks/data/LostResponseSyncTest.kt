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

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.test.Test
import kotlin.test.assertEquals

/** Google Tasks applies a creation, but the app doesn't know. */
class LostResponseSyncTest {
    private fun SyncTestScope.loseNextResponse(requestName: String, error: Exception = IOException("Timeout")) {
        var isResponseLost = false
        app.beforeResponse = { name, _ ->
            if (name == requestName && !isResponseLost) {
                isResponseLost = true
                throw error
            }
        }
    }

    @Test
    fun task_creation_with_a_server_error_after_being_applied_does_not_duplicate_it() = runSyncTest(flatTasks) {
        loseNextResponse("tasks.insert", tasksApiException(503, "backendError"))

        createTask("A", "n")

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    @Test
    fun task_list_creation_with_a_lost_response_does_not_duplicate_it() = runSyncTest(flatTasks) {
        loseNextResponse("tasklists.insert")

        val taskListId = repository.createTaskList("N")
        repository.createTask(taskListId, title = "n")

        assertStateAfterSync("A[t1, t2, t3] B[] N[n]")
    }

    @Test
    fun subtask_creation_with_a_lost_response_does_not_duplicate_it() = runSyncTest(tasksWithSubtasks) {
        loseNextResponse("tasks.insert")

        createTask("A", "n", "p")

        assertStateAfterSync("A[p, >n, >c1, >c2, x] B[b1, b2]")
    }

    @Test
    fun task_creation_with_a_lost_response_is_recognised_after_an_app_restart() = runSyncTest(flatTasks) {
        loseNextResponse("tasks.insert")
        createTask("A", "n")

        restartApp()

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    @Test
    fun task_creation_cancelled_after_being_applied_does_not_duplicate_it() = runSyncTest(flatTasks) {
        val isApplied = CompletableDeferred<Unit>()
        app.beforeResponse = { name, _ ->
            if (name == "tasks.insert") {
                isApplied.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        }
        val creation = testScope.launch { createTask("A", "n") }
        isApplied.await()

        creation.cancelAndJoin()
        app.beforeResponse = { _, _ -> }

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    @Test
    fun task_edited_after_its_creation_response_is_lost_is_edited() = runSyncTest(flatTasks) {
        loseNextResponse("tasks.insert")
        createTask("A", "n")

        repository.updateTaskTitle(taskId("n"), "z")

        assertStateAfterSync("A[z, t1, t2, t3] B[]")
    }

    @Test
    fun task_deleted_after_its_creation_response_is_lost_is_deleted() = runSyncTest(flatTasks) {
        loseNextResponse("tasks.insert")
        createTask("A", "n")

        repository.deleteTask(taskId("n"))

        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    @Test
    fun task_sent_to_the_default_list_with_a_lost_response_is_not_duplicated() = runSyncTest(flatTasks) {
        otherDevice.deleteTaskList("B")
        loseNextResponse("tasks.insert")

        createTask("B", "n")

        assertStateAfterSync("A[n, t1, t2, t3]")
    }

    @Test
    fun identical_tasks_are_all_created() = runSyncTest(flatTasks) {
        createTask("A", "n")
        loseNextResponse("tasks.insert")

        createTask("A", "n")
        createTask("A", "n")

        assertStateAfterSync("A[n, n, n, t1, t2, t3] B[]")
    }

    @Test
    fun task_creation_which_never_reached_the_server_is_sent_again() = runSyncTest(flatTasks) {
        app.beforeRequest = { name, _ -> if (name == "tasks.insert") throw IOException("Timeout") }
        createTask("A", "n")
        app.beforeRequest = { _, _ -> }

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
        assertEquals(2, app.requests.count { it == "tasks.insert" })
    }
}
