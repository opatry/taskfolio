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
import kotlinx.coroutines.async
import kotlinx.io.IOException
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import kotlin.test.Test

/** Changes and syncs overlapping each other. Comments are scenario ids in `sync_checklist.md`. */
class TaskRepositoryConcurrencySyncTest {
    // x01
    @Test
    fun sync_during_a_task_creation_does_not_duplicate_it() = runSyncTest(flatTasks) {
        val insertReached = CompletableDeferred<Unit>()
        val insertResponse = CompletableDeferred<Unit>()
        app.beforeResponse = { name, _ ->
            if (name == "tasks.insert" && insertReached.complete(Unit)) insertResponse.await()
        }
        val creation = testScope.async { createTask("A", "n") }
        insertReached.await()

        repository.sync()
        insertResponse.complete(Unit)
        creation.await()

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    // x02
    @Test
    fun edit_during_a_task_creation_is_kept() = runSyncTest(flatTasks) {
        val insertReached = CompletableDeferred<Unit>()
        val insertResponse = CompletableDeferred<Unit>()
        app.beforeResponse = { name, _ ->
            if (name == "tasks.insert" && insertReached.complete(Unit)) insertResponse.await()
        }
        val creation = testScope.async { createTask("A", "n") }
        insertReached.await()

        repository.updateTaskTitle(taskId("n"), "edited")
        insertResponse.complete(Unit)
        creation.await()

        assertStateAfterSync("A[edited, t1, t2, t3] B[]")
    }

    // x03
    @Test
    fun task_created_during_a_sync_stays_visible() = runSyncTest(flatTasks) {
        val listReached = CompletableDeferred<Unit>()
        val listResponse = CompletableDeferred<Unit>()
        app.beforeResponse = { name, _ ->
            if (name == "tasks.list" && listReached.complete(Unit)) listResponse.await()
        }
        val sync = testScope.async { repository.sync() }
        listReached.await()

        createTask("A", "n")
        listResponse.complete(Unit)
        sync.await()

        assertLocalState("A[n, t1, t2, t3] B[]")
    }

    // x04
    @Test
    fun simultaneous_syncs_do_not_duplicate_tasks() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("A"), title = "n") }
        val insertReached = CompletableDeferred<Unit>()
        val insertResponse = CompletableDeferred<Unit>()
        app.beforeResponse = { name, _ ->
            if (name == "tasks.insert" && insertReached.complete(Unit)) insertResponse.await()
        }
        val sync = testScope.async { repository.sync() }
        insertReached.await()

        repository.sync()
        insertResponse.complete(Unit)
        sync.await()

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    // x05
    @Test
    fun task_creation_with_a_lost_response_does_not_duplicate_it() = runSyncTest(flatTasks) {
        var isResponseLost = false
        app.beforeResponse = { name, _ ->
            if (name == "tasks.insert" && !isResponseLost) {
                isResponseLost = true
                throw IOException("Timeout")
            }
        }

        createTask("A", "n")

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }
}
