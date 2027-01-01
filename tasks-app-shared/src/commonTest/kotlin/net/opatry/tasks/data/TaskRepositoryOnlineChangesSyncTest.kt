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

import kotlin.test.Test
import kotlin.test.assertFailsWith
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksWithSubtasks

/** Changes made in the app with network. Comments are scenario ids in `sync_checklist.md`. */
class TaskRepositoryOnlineChangesSyncTest {
    // o01
    @Test
    fun task_created_is_put_first() = runSyncTest(flatTasks) {
        createTask("A", "n")

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    // o02
    @Test
    fun subtask_created_is_put_under_its_parent() = runSyncTest(flatTasks) {
        createTask("A", "n", parentTitle = "t1")

        assertStateAfterSync("A[t1, >n, t2, t3] B[]")
    }

    // m01
    @Test
    fun subtask_created_under_a_parent_not_synced_yet_stays_under_it() = runSyncTest(flatTasks) {
        offline { createTask("A", "p") }

        createTask("A", "c", parentTitle = "p")

        assertStateAfterSync("A[p, >c, t1, t2, t3] B[]")
    }

    // o03
    @Test
    fun task_indented_becomes_a_subtask_of_the_previous_one() = runSyncTest(flatTasks) {
        repository.indentTask(taskId("t2"))

        assertStateAfterSync("A[t1, >t2, t3] B[]")
    }

    // o04
    @Test
    fun task_can_be_indented_under_a_task_just_created() = runSyncTest(flatTasks) {
        createTask("A", "n")
        repository.indentTask(taskId("t1"))

        assertStateAfterSync("A[n, >t1, t2, t3] B[]")
    }

    // o05
    @Test
    fun subtask_unindented_is_put_after_its_parent() = runSyncTest(tasksWithSubtasks) {
        repository.unindentTask(taskId("c1"))

        assertStateAfterSync("A[p, >c2, c1, x] B[b1, b2]")
    }

    // o06
    @Test
    fun task_moved_to_top_is_put_first() = runSyncTest(flatTasks) {
        repository.moveToTop(taskId("t3"))

        assertStateAfterSync("A[t3, t1, t2] B[]")
    }

    @Test
    fun task_moved_after_another_one_is_put_after_it() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("p"), taskId("x"), parentTaskId = null)

        assertStateAfterSync("A[x, p, >c1, >c2] B[b1, b2]")
    }

    @Test
    fun subtask_moved_after_another_one_stays_under_its_parent() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("c1"), taskId("c2"), taskId("p"))

        assertStateAfterSync("A[p, >c2, >c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_moved_first_stays_under_its_parent() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("c2"), null, taskId("p"))

        assertStateAfterSync("A[p, >c2, >c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_moved_after_a_top_level_task_leaves_its_parent() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("c1"), taskId("x"), parentTaskId = null)

        assertStateAfterSync("A[p, >c2, x, c1] B[b1, b2]")
    }

    @Test
    fun subtask_moved_first_at_top_level_leaves_its_parent() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("c2"), null, parentTaskId = null)

        assertStateAfterSync("A[c2, p, >c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_moved_under_another_task_changes_parent() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("c1"), null, taskId("x"))

        assertStateAfterSync("A[p, >c2, x, >c1] B[b1, b2]")
    }

    @Test
    fun task_moved_between_subtasks_becomes_one_of_them() = runSyncTest(tasksWithSubtasks) {
        repository.moveTaskAfter(taskId("x"), taskId("c1"), taskId("p"))

        assertStateAfterSync("A[p, >c1, >x, >c2] B[b1, b2]")
    }

    // o07
    @Test
    fun task_moved_to_another_list_is_put_first() = runSyncTest(tasksWithSubtasks) {
        repository.moveToList(taskId("x"), taskListId("B"))

        assertStateAfterSync("A[p, >c1, >c2] B[x, b1, b2]")
    }

    // o08
    @Test
    fun subtask_moved_to_another_list_becomes_top_level() = runSyncTest(tasksWithSubtasks) {
        repository.moveToList(taskId("c1"), taskListId("B"))

        assertStateAfterSync("A[p, >c2, x] B[c1, b1, b2]")
    }

    // o09
    @Test
    fun parent_task_moved_to_another_list_carries_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        repository.moveToList(taskId("p"), taskListId("B"))

        assertStateAfterSync("A[x] B[p, >c1, >c2, b1, b2]")
    }

    // o13
    @Test
    fun task_moved_to_a_new_list_creates_it() = runSyncTest(flatTasks) {
        repository.moveToNewList(taskId("t2"), "N")

        assertStateAfterSync("A[t1, t3] B[] N[t2]")
    }

    // o10
    @Test
    fun parent_task_deleted_is_deleted_with_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        repository.deleteTask(taskId("p"))

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    // o11
    @Test
    fun task_list_renamed_keeps_its_tasks() = runSyncTest(flatTasks) {
        repository.renameTaskList(taskListId("A"), "Z")

        assertStateAfterSync("Z[t1, t2, t3] B[]")
    }

    // o12
    @Test
    fun subtask_edited_stays_under_its_parent() = runSyncTest(tasksWithSubtasks) {
        repository.updateTaskTitle(taskId("c1"), "z")

        assertStateAfterSync("A[p, >z, >c2, x] B[b1, b2]")
    }

    @Test
    fun parent_task_reopened_leaves_its_subtasks_completed() = runSyncTest(tasksWithSubtasks) {
        repository.toggleTaskCompletionState(taskId("p"))
        repository.toggleTaskCompletionState(taskId("p"))

        assertLocalState("A[p, >✓c1, >✓c2, x] B[b1, b2]")
        assertStateAfterSync("A[p, >✓c1, >✓c2, x] B[b1, b2]")
    }

    @Test
    fun task_reopened_keeps_its_position() = runSyncTest(flatTasks) {
        repository.toggleTaskCompletionState(taskId("t2"))
        repository.toggleTaskCompletionState(taskId("t2"))

        assertLocalState("A[t1, t2, t3] B[]")
        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    @Test
    fun hidden_task_reopened_is_put_first() = runSyncTest(flatTasks) {
        otherDevice.completeTask("t2")
        otherDevice.clearCompletedTasks("A")
        repository.sync()

        repository.toggleTaskCompletionState(taskId("t2"))

        assertLocalState("A[t2, t1, t3] B[]")
        assertStateAfterSync("A[t2, t1, t3] B[]")
    }

    @Test
    fun subtask_reopened_under_a_completed_parent_stays_under_it() = runSyncTest(tasksWithSubtasks) {
        repository.toggleTaskCompletionState(taskId("p"))
        repository.toggleTaskCompletionState(taskId("c1"))

        assertLocalState("A[x, ✓p, >c1, >✓c2] B[b1, b2]")
        assertStateAfterSync("A[x, ✓p, >c1, >✓c2] B[b1, b2]")
    }

    // o14
    @Test
    fun parent_task_completed_is_completed_with_its_subtasks() = runSyncTest(tasksWithSubtasks) {
        repository.toggleTaskCompletionState(taskId("p"))

        assertLocalState("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
    }

    @Test
    fun task_indented_after_a_completed_one_goes_under_the_previous_remaining_task() = runSyncTest(flatTasks) {
        repository.toggleTaskCompletionState(taskId("t2"))

        repository.indentTask(taskId("t3"))

        assertStateAfterSync("A[t1, >t3, ✓t2] B[]")
    }

    @Test
    fun task_with_completed_subtasks_only_can_not_be_indented() = runSyncTest(tasksWithSubtasks) {
        repository.moveToTop(taskId("x"))
        repository.toggleTaskCompletionState(taskId("c1"))
        repository.toggleTaskCompletionState(taskId("c2"))

        assertFailsWith<IllegalArgumentException> {
            repository.indentTask(taskId("p"))
        }

        assertStateAfterSync("A[x, p, >✓c1, >✓c2] B[b1, b2]")
    }
}
