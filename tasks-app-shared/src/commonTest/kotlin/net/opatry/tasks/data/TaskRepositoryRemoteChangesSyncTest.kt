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
import net.opatry.google.tasks.listAll
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.test.Test
import kotlin.test.assertEquals

/** Changes made on another device, then synced by the app. Comments are scenario ids in `sync_checklist.md`. */
class TaskRepositoryRemoteChangesSyncTest {
    // r01
    @Test
    fun task_list_renamed_remotely_is_renamed() = runSyncTest(flatTasks) {
        otherDevice.renameTaskList("A", "Z")

        assertStateAfterSync("Z[t1, t2, t3] B[]")
    }

    // r02
    @Test
    fun task_list_deleted_remotely_is_deleted() = runSyncTest(tasksWithSubtasks) {
        otherDevice.deleteTaskList("B")

        assertStateAfterSync("A[p, >c1, >c2, x]")
    }

    // r03
    @Test
    fun task_deleted_remotely_is_deleted() = runSyncTest(flatTasks) {
        otherDevice.deleteTask("t2")

        assertStateAfterSync("A[t1, t3] B[]")
    }

    // r04
    @Test
    fun parent_task_deleted_remotely_is_deleted_with_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        otherDevice.deleteTask("p")

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    // r05
    @Test
    fun task_indented_remotely_is_indented() = runSyncTest(flatTasks) {
        otherDevice.moveTask("t2", parentTitle = "t1")

        assertStateAfterSync("A[t1, >t2, t3] B[]")
    }

    // r06
    @Test
    fun task_unindented_remotely_is_unindented() = runSyncTest(tasksWithSubtasks) {
        otherDevice.moveTask("c1", previousTitle = "p")

        assertStateAfterSync("A[p, >c2, c1, x] B[b1, b2]")
    }

    // r07
    @Test
    fun tasks_of_a_task_list_deleted_remotely_are_not_kept_locally() = runSyncTest(tasksWithSubtasks) {
        otherDevice.deleteTaskList("B")

        assertStateAfterSync("A[p, >c1, >c2, x]")
        val storedTasks = database.getTaskDao().getAllAsFlow().first().map { it.title }
        assertEquals(listOf("c1", "c2", "p", "x"), storedTasks.sorted())
    }

    @Test
    fun task_moved_to_another_list_remotely_is_moved() = runSyncTest(flatTasks) {
        otherDevice.moveTask("t2", destinationTaskListTitle = "B")

        assertStateAfterSync("A[t1, t3] B[t2]")
    }

    // r07
    @Test
    fun parent_task_moved_to_another_list_remotely_is_moved_with_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        otherDevice.moveTask("p", destinationTaskListTitle = "B")

        assertStateAfterSync("A[x] B[p, >c1, >c2, b1, b2]")
    }

    // r10
    @Test
    fun task_moved_to_another_list_remotely_keeps_its_local_id() = runSyncTest(flatTasks) {
        val localId = taskId("t2")
        otherDevice.moveTask("t2", destinationTaskListTitle = "B")

        repository.sync()

        assertEquals(localId, taskId("t2"))
    }

    // r10
    @Test
    fun parent_task_moved_to_another_list_remotely_keeps_its_local_id_as_well_as_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        val localIds = listOf(taskId("p"), taskId("c1"), taskId("c2"))
        otherDevice.moveTask("p", destinationTaskListTitle = "B")

        repository.sync()

        assertEquals(localIds, listOf(taskId("p"), taskId("c1"), taskId("c2")))
        assertLocalState("A[x] B[p, >c1, >c2, b1, b2]")
    }

    // r10
    @Test
    fun task_moved_to_a_list_which_cant_be_fetched_is_back_once_it_can() = runSyncTest(flatTasks) {
        otherDevice.moveTask("t2", destinationTaskListTitle = "B")
        val destinationId = app.taskListsApi.listAll().first { it.title == "B" }.id
        app.beforeRequest = { _, taskListId ->
            if (taskListId == destinationId) throw tasksApiException(500, "backendError")
        }
        runCatching { repository.sync() }
        app.beforeRequest = { _, _ -> }

        assertStateAfterSync("A[t1, t3] B[t2]")
    }

    // r11
    @Test
    fun parent_task_completed_remotely_is_completed_with_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        otherDevice.completeTask("p")

        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
    }

    // r12
    @Test
    fun task_reopened_remotely_keeps_its_position() = runSyncTest(flatTasks) {
        otherDevice.completeTask("t2")
        repository.sync()

        otherDevice.reopenTask("t2")

        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    @Test
    fun hidden_task_reopened_remotely_is_put_first() = runSyncTest(flatTasks) {
        otherDevice.completeTask("t3")
        otherDevice.clearCompletedTasks("A")
        repository.sync()

        otherDevice.reopenTask("t3")

        assertStateAfterSync("A[t3, t1, t2] B[]")
    }

    // r13
    @Test
    fun subtask_reopened_remotely_under_a_completed_parent_stays_under_it() = runSyncTest(tasksWithSubtasks) {
        otherDevice.completeTask("p")
        repository.sync()

        otherDevice.reopenTask("c1")

        assertStateAfterSync("A[x, ✓p, >c1, >✓c2] B[b1, b2]")
    }

    @Test
    fun hidden_subtask_reopened_remotely_under_a_completed_parent_becomes_top_level() = runSyncTest(tasksWithSubtasks) {
        otherDevice.completeTask("p")
        otherDevice.clearCompletedTasks("A")
        repository.sync()

        otherDevice.reopenTask("c1")

        assertStateAfterSync("A[c1, x, ✓p, >✓c2] B[b1, b2]")
    }

    // r14
    @Test
    fun task_reordered_remotely_is_reordered() = runSyncTest(flatTasks) {
        otherDevice.moveTask("t3")

        assertStateAfterSync("A[t3, t1, t2] B[]")
    }

    // r08
    @Test
    fun subtasks_listed_before_their_parent_are_visible_after_a_single_sync() = runSyncTest(tasksWithSubtasks) {
        otherDevice.createTask("B", "new parent")
        otherDevice.createTask("B", "new child", parentTitle = "new parent")
        app.listingOrder = { tasks -> tasks.sortedBy { it.parent == null } }

        repository.sync()

        assertLocalState("A[p, >c1, >c2, x] B[new parent, >new child, b1, b2]")
    }

    // r09
    @Test
    fun task_list_failing_to_sync_does_not_prevent_others_from_being_synced() = runSyncTest(flatTasks) {
        otherDevice.createTask("B", "new")
        var isFirstTaskList = true
        app.beforeRequest = { name, _ ->
            if (name == "tasks.list" && isFirstTaskList) {
                isFirstTaskList = false
                throw tasksApiException(503, "backendError")
            }
        }

        runCatching { repository.sync() }

        assertLocalState("A[t1, t2, t3] B[new]")
    }

    // r15
    @Test
    fun all_pages_of_tasks_are_synced() = runSyncTest(flatTasks) {
        repeat(150) { otherDevice.createTask("B", "task$it") }

        repository.sync()

        assertEquals(150, repository.getTaskLists().first().last().tasks.size)
    }
}
