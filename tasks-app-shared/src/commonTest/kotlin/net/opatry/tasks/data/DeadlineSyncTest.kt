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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import kotlin.test.Test
import kotlin.test.assertEquals

class DeadlineSyncTest {
    private val deadline = LocalDate(2027, 2, 13)
    private val otherDeadline = LocalDate(2027, 3, 1)

    private suspend fun SyncTestScope.assertDeadline(title: String, expected: LocalDate?) {
        assertEquals(expected, findTask(title).deadline, "Unexpected local deadline")
        assertEquals(expected, otherDevice.deadline(title), "Unexpected remote deadline")
    }

    private suspend fun SyncTestScope.issuesDuring(actions: suspend () -> Unit): List<SyncIssue> {
        val issues = mutableListOf<SyncIssue>()
        val collection = testScope.launch(Dispatchers.Unconfined) { repository.syncIssues.toList(issues) }
        actions()
        collection.cancel()
        return issues
    }

    @Test
    fun deadline_set_then_changed_then_removed_is_sent() = runSyncTest(flatTasks) {
        listOf(deadline, otherDeadline, null).forEach {
            repository.updateTaskDeadline(taskId("t1"), it)
            repository.sync()

            assertDeadline("t1", it)
        }
    }

    @Test
    fun deadline_of_a_new_task_is_sent() = runSyncTest(flatTasks) {
        repository.createTask(taskListId("A"), title = "new", deadline = deadline)
        repository.sync()

        assertDeadline("new", deadline)
    }

    @Test
    fun deadline_of_a_task_created_offline_is_sent() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("A"), title = "new", deadline = deadline) }
        repository.sync()

        assertDeadline("new", deadline)
    }

    @Test
    fun deadline_set_then_removed_from_another_device_is_received() = runSyncTest(flatTasks) {
        otherDevice.setDeadline("t1", deadline)
        repository.sync()
        assertDeadline("t1", deadline)

        otherDevice.setDeadline("t1", null)
        repository.sync()
        assertDeadline("t1", null)
    }

    @Test
    fun completing_moving_and_editing_a_task_keep_its_deadline() = runSyncTest(flatTasks) {
        otherDevice.setDeadline("t1", deadline)
        repository.sync()

        repository.updateTaskDueDate(taskId("t1"), null)
        repository.updateTaskTitle(taskId("t1"), "z")
        repository.moveToList(taskId("z"), taskListId("B"))
        repository.toggleTaskCompletionState(taskId("z"))

        assertStateAfterSync("A[t2, t3] B[✓z]")
        assertDeadline("z", deadline)
    }

    @Test
    fun editing_the_title_keeps_the_deadline_set_meanwhile_on_another_device() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "z") }
        otherDevice.setDeadline("t2", deadline)
        otherDevice.setDeadline("t1", deadline)
        // the last edition wins on the title, the deadline isn't part of it
        offline { updateTaskTitle(taskId("z"), "y") }

        assertStateAfterSync("A[y, t2, t3] B[]")
        assertDeadline("y", deadline)
    }

    @Test
    fun last_deadline_wins_when_changed_on_both_sides() = runSyncTest(flatTasks) {
        otherDevice.setDeadline("t1", deadline)
        offline { updateTaskDeadline(taskId("t1"), otherDeadline) }
        offline { updateTaskDeadline(taskId("t2"), otherDeadline) }
        otherDevice.setDeadline("t2", deadline)

        repository.sync()

        assertDeadline("t1", otherDeadline)
        assertDeadline("t2", deadline)
    }

    @Test
    fun deadline_refused_on_a_recurring_task_is_dropped_but_other_editions_are_sent() = runSyncTest(flatTasks) {
        account.makeRecurring("t1")

        val issues = issuesDuring {
            offline { updateTask(taskId("t1"), "z", "notes", null, deadline) }
            repeat(3) { repository.sync() }
        }

        assertEquals(listOf(SyncIssue.DeadlineRejected), issues)
        assertStateAfterSync("A[z, t2, t3] B[]")
        assertEquals("notes", findTask("z").notes)
        assertDeadline("z", null)
    }

    @Test
    fun deadline_alone_refused_on_a_recurring_task_is_dropped_without_any_other_request() = runSyncTest(flatTasks) {
        account.makeRecurring("t1")
        val updateCount = app.requests.count { it == "tasks.update" }

        val issues = issuesDuring {
            repository.updateTaskDeadline(taskId("t1"), deadline)
            repeat(3) { repository.sync() }
        }

        assertEquals(listOf(SyncIssue.DeadlineRejected), issues)
        assertEquals(updateCount + 1, app.requests.count { it == "tasks.update" })
        assertDeadline("t1", null)
    }

    @Test
    fun refused_deadline_is_dropped_even_if_other_changes_are_still_to_be_sent() = runSyncTest(flatTasks) {
        account.makeRecurring("t1")
        app.beforeRequest = { name, _ -> if (name == "tasks.move") throw tasksApiException(500, "backendError") }

        offline {
            updateTaskDeadline(taskId("t1"), deadline)
            moveToList(taskId("t1"), taskListId("B"))
        }
        repository.sync()

        assertEquals(null, findTask("t1").deadline)
    }

    @Test
    fun change_refused_whatever_the_deadline_is_handled_as_any_other_one() = runSyncTest(flatTasks) {
        val tooLongTitle = "x".repeat(1025)

        val issues = issuesDuring {
            repository.updateTask(taskId("t1"), tooLongTitle, "", null, deadline)
            repeat(3) { repository.sync() }
        }

        assertEquals(listOf(SyncIssue.ChangeRejected), issues)
        assertEquals(deadline, findTask(tooLongTitle).deadline)
        assertEquals(null, otherDevice.deadline("t1"))
    }
}
