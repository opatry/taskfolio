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
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Changes made in the app without network, then synced once it is back. Comments are scenario ids in `sync_checklist.md`. */
class TaskRepositoryOfflineChangesSyncTest {
    // f01
    @Test
    fun task_list_created_with_subtasks_keeps_its_hierarchy() = runSyncTest(flatTasks) {
        offline {
            val taskListId = createTaskList("N")
            createTask(taskListId, title = "q")
            val parentId = createTask(taskListId, title = "p")
            createTask(taskListId, parentId, "c")
        }

        assertStateAfterSync("A[t1, t2, t3] B[] N[p, >c, q]")
    }

    // f02
    @Test
    fun tasks_created_keep_their_order() = runSyncTest(flatTasks) {
        offline {
            createTask(taskListId("A"), title = "n1")
            createTask(taskListId("A"), title = "n2")
            createTask(taskListId("A"), title = "n3")
        }

        assertStateAfterSync("A[n3, n2, n1, t1, t2, t3] B[]")
    }

    // f03
    @Test
    fun subtask_created_stays_under_its_parent() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("A"), taskId("t1"), "n") }

        assertStateAfterSync("A[t1, >n, t2, t3] B[]")
    }

    // f04
    @Test
    fun task_list_renamed_is_renamed() = runSyncTest(flatTasks) {
        offline { renameTaskList(taskListId("A"), "Z") }

        assertStateAfterSync("Z[t1, t2, t3] B[]")
    }

    // f05
    @Test
    fun task_edited_is_edited() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "z") }

        assertStateAfterSync("A[z, t2, t3] B[]")
    }

    // f06
    @Test
    fun task_completed_is_completed() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(taskId("t2")) }

        assertStateAfterSync("A[t1, t3, ✓t2] B[]")
    }

    // f07
    @Test
    fun task_deleted_is_deleted() = runSyncTest(flatTasks) {
        offline { deleteTask(taskId("t2")) }

        assertStateAfterSync("A[t1, t3] B[]")
    }

    // f08
    @Test
    fun task_list_deleted_is_deleted() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTaskList(taskListId("B")) }

        assertStateAfterSync("A[p, >c1, >c2, x]")
    }

    // f14
    @Test
    fun completed_tasks_cleared_are_deleted() = runSyncTest({
    seedTaskList("A") {
        task("todo")
        task("done", isCompleted = true)
    }
}) {
        offline { clearTaskListCompletedTasks(taskListId("A")) }

        assertStateAfterSync("A[todo]")
    }

    // f09
    @Test
    fun task_indented_is_indented() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t2")) }

        assertStateAfterSync("A[t1, >t2, t3] B[]")
    }

    // f10
    @Test
    fun subtask_unindented_is_unindented() = runSyncTest(tasksWithSubtasks) {
        offline { unindentTask(taskId("c1")) }

        assertStateAfterSync("A[p, >c2, c1, x] B[b1, b2]")
    }

    // f11
    @Test
    fun task_moved_to_top_is_put_first() = runSyncTest(flatTasks) {
        offline { moveToTop(taskId("t3")) }

        assertStateAfterSync("A[t3, t1, t2] B[]")
    }

    @Test
    fun task_moved_after_another_one_is_put_after_it() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("p"), taskId("x"), parentTaskId = null) }

        assertStateAfterSync("A[x, p, >c1, >c2] B[b1, b2]")
    }

    @Test
    fun subtask_moved_after_another_one_stays_under_its_parent() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("c1"), taskId("c2"), taskId("p")) }

        assertStateAfterSync("A[p, >c2, >c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_moved_first_stays_under_its_parent() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("c2"), null, taskId("p")) }

        assertStateAfterSync("A[p, >c2, >c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_moved_after_a_top_level_task_leaves_its_parent() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("c1"), taskId("x"), parentTaskId = null) }

        assertStateAfterSync("A[p, >c2, x, c1] B[b1, b2]")
    }

    @Test
    fun subtask_moved_first_at_top_level_leaves_its_parent() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("c2"), null, parentTaskId = null) }

        assertStateAfterSync("A[c2, p, >c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_moved_under_another_task_changes_parent() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("c1"), null, taskId("x")) }

        assertStateAfterSync("A[p, >c2, x, >c1] B[b1, b2]")
    }

    @Test
    fun task_moved_between_subtasks_becomes_one_of_them() = runSyncTest(tasksWithSubtasks) {
        offline { moveTaskAfter(taskId("x"), taskId("c1"), taskId("p")) }

        assertStateAfterSync("A[p, >c1, >x, >c2] B[b1, b2]")
    }

    // f12
    @Test
    fun tasks_of_a_deleted_task_list_are_not_kept_locally() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTaskList(taskListId("B")) }

        assertStateAfterSync("A[p, >c1, >c2, x]")
        val storedTasks = database.getTaskDao().getAllAsFlow().first().map { it.title }
        assertEquals(listOf("c1", "c2", "p", "x"), storedTasks.sorted())
    }

    @Test
    fun task_moved_to_another_list_is_moved() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("x"), taskListId("B")) }

        assertStateAfterSync("A[p, >c1, >c2] B[x, b1, b2]")
    }

    // f13
    @Test
    fun task_moved_to_a_new_list_is_moved() = runSyncTest(flatTasks) {
        offline { moveToNewList(taskId("t2"), "N") }

        assertStateAfterSync("A[t1, t3] B[] N[t2]")
    }

    // f15
    @Test
    fun task_edited_then_moved_to_another_list_is_edited_and_moved() = runSyncTest(flatTasks) {
        offline {
            updateTaskTitle(taskId("t2"), "z")
            moveToList(taskId("z"), taskListId("B"))
        }

        assertStateAfterSync("A[t1, t3] B[z]")
    }

    // f16
    @Test
    fun task_created_then_deleted_is_never_sent() = runSyncTest(flatTasks) {
        offline { deleteTask(createTask(taskListId("A"), title = "n")) }

        assertStateAfterSync("A[t1, t2, t3] B[]")
        assertFalse("tasks.insert" in app.requests)
        assertFalse("tasks.delete" in app.requests)
    }

    // f17
    @Test
    fun task_created_then_completed_is_created_as_completed() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(createTask(taskListId("A"), title = "n")) }

        assertStateAfterSync("A[t1, t2, t3, ✓n] B[]")
    }

    // v05
    @Test
    fun parent_task_deleted_before_being_synced_is_deleted_with_its_subtasks() = runSyncTest(flatTasks) {
        offline {
            val parentId = createTask(taskListId("A"), title = "p")
            createTask(taskListId("A"), parentId, "c")
            deleteTask(parentId)
        }

        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    // v01
    @Test
    fun subtask_unindented_is_visible_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline { unindentTask(taskId("c1")) }

        assertLocalState("A[p, >c2, c1, x] B[b1, b2]")
    }

    // v02
    @Test
    fun subtask_moved_to_another_list_is_visible_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("c1"), taskListId("B")) }

        assertLocalState("A[p, >c2, x] B[c1, b1, b2]")
    }

    // v03
    @Test
    fun parent_task_moved_to_another_list_carries_its_subtasks_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("p"), taskListId("B")) }

        assertLocalState("A[x] B[p, >c1, >c2, b1, b2]")
    }

    // v04
    @Test
    fun task_moved_to_another_list_shifts_positions_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("x"), taskListId("B")) }

        assertEquals(listOf(0, 1, 2), listOf("x", "b1", "b2").map { findTask(it).position.toInt() })
    }

    // v06
    @Test
    fun completed_task_reopened_is_put_first_before_sync() = runSyncTest({
    seedTaskList("A") {
        task("todo")
        task("done", isCompleted = true)
    }
}) {
        offline { toggleTaskCompletionState(taskId("done")) }

        assertLocalState("A[done, todo]")
    }

    // v07
    @Test
    fun task_reopened_can_be_deleted_before_sync() = runSyncTest({
    seedTaskList("A") {
        task("done1", isCompleted = true)
        task("done2", isCompleted = true)
    }
}) {
        offline {
            toggleTaskCompletionState(taskId("done1"))
            toggleTaskCompletionState(taskId("done2"))

            deleteTask(taskId("done2"))
        }

        assertLocalState("A[done1]")
    }

    @Test
    fun parent_task_moved_to_a_new_list_carries_its_subtasks_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline { moveToNewList(taskId("p"), "N") }

        assertLocalState("A[x] B[b1, b2] N[p, >c1, >c2]")
    }

    @Test
    fun parent_task_completed_is_completed_with_its_subtasks_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline { toggleTaskCompletionState(taskId("p")) }

        assertLocalState("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
    }

    @Test
    fun parent_task_reopened_leaves_its_subtasks_completed_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline {
            toggleTaskCompletionState(taskId("p"))
            toggleTaskCompletionState(taskId("p"))
        }

        assertLocalState("A[p, >✓c1, >✓c2, x] B[b1, b2]")
    }

    @Test
    fun subtask_reopened_under_a_completed_parent_stays_under_it_before_sync() = runSyncTest(tasksWithSubtasks) {
        offline {
            toggleTaskCompletionState(taskId("p"))
            toggleTaskCompletionState(taskId("c1"))
        }

        assertLocalState("A[x, ✓p, >c1, >✓c2] B[b1, b2]")
    }
}
