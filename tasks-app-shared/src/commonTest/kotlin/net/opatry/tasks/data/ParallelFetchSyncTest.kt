/*
 * Copyright (c) 2027 Olivier Patry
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import net.opatry.tasks.data.util.InMemoryGoogleTasks
import net.opatry.tasks.data.util.runSyncTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Tasks of several lists are downloaded at once, and lists already having tasks are usable in the meantime. */
class ParallelFetchSyncTest {
    private val tenTaskLists: InMemoryGoogleTasks.() -> Unit = {
        repeat(10) { seedTaskList("L$it") { task("t$it") } }
    }

    @Test
    fun tasks_of_four_lists_are_downloaded_at_once_at_most() = runSyncTest(tenTaskLists) {
        val pendingCount = MutableStateFlow(0)
        val maxPendingCount = MutableStateFlow(0)
        app.beforeRequest = { name, _ ->
            if (name == "tasks.list") {
                val count = pendingCount.updateAndGet { it + 1 }
                maxPendingCount.update { maxOf(it, count) }
                // real time, downloads don't run on the test dispatcher
                withContext(Dispatchers.Default) { delay(50.milliseconds) }
                pendingCount.update { it - 1 }
            }
        }

        repository.sync()

        assertEquals(4, maxPendingCount.value)
    }

    @Test
    fun tasks_are_available_before_lists_which_already_have_some_are_updated() = runSyncTest(tenTaskLists) {
        restartApp()
        val response = CompletableDeferred<Unit>()
        app.beforeRequest = { name, _ -> if (name == "tasks.list") response.await() }
        val areTasksAvailable = CompletableDeferred<Unit>()

        val sync = testScope.launch { repository.sync { areTasksAvailable.complete(Unit) } }
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { areTasksAvailable.await() } }

        assertFalse(repository.hasFetchedAllTasks.first())
        response.complete(Unit)
        sync.join()
        assertTrue(repository.hasFetchedAllTasks.first())
    }

    @Test
    fun tasks_are_not_available_until_a_list_without_any_is_fetched() = runSyncTest(tenTaskLists) {
        otherDevice.createTaskList("new")
        otherDevice.createTask("new", "n")
        var stateOnceAvailable: Boolean? = null
        var areNewTasksDownloaded = false
        val newListId = otherDevice.taskListRemoteId("new")
        app.beforeResponse = { name, id -> if (name == "tasks.list" && id == newListId) areNewTasksDownloaded = true }

        repository.sync { stateOnceAvailable = areNewTasksDownloaded }

        assertEquals(true, stateOnceAvailable)
        assertEquals("n", findTask("n").title)
    }

    @Test
    fun tasks_are_not_available_when_task_lists_can_not_be_fetched() = runSyncTest(tenTaskLists) {
        app.isNetworkAvailable = false
        var areTasksAvailable = false

        repository.sync { areTasksAvailable = true }

        assertFalse(areTasksAvailable)
    }
}
