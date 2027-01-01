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

import kotlinx.coroutines.flow.first
import net.opatry.tasks.data.util.InMemoryGoogleTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Task lists are stored before their tasks are fetched, until then their tasks are unknown and must not be shown
 * as an empty list.
 */
class InitialFetchSyncTest {
    private val threeTaskLists: InMemoryGoogleTasks.() -> Unit = {
        seedTaskList("A") { task("a1") }
        seedTaskList("B") { task("b1") }
        seedTaskList("C") { task("c1") }
    }

    @Test
    fun tasks_are_not_known_as_fetched_until_a_sync_fetches_every_task_list() = runSyncTest(threeTaskLists) {
        restartApp()
        assertFalse(repository.hasFetchedAllTasks.first(), "Nothing fetched yet in this app session")

        repository.sync()

        assertTrue(repository.hasFetchedAllTasks.first())
    }

    @Test
    fun tasks_are_not_known_as_fetched_when_a_task_list_failed_to_be_fetched() = runSyncTest(threeTaskLists) {
        restartApp()
        val taskListId = otherDevice.taskListRemoteId("B")
        app.beforeRequest = { name, id -> if (name == "tasks.list" && id == taskListId) throw tasksApiException(500, "backendError") }

        runCatching { repository.sync() }

        assertFalse(repository.hasFetchedAllTasks.first())
    }
}
