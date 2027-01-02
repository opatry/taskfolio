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
import net.opatry.tasks.data.util.OtherDevice
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.test.Test
import kotlin.test.assertEquals

/** Changes made both in the app without network and on another device. Comments are scenario ids in `sync_checklist.md`. */
class TaskRepositoryConflictSyncTest {
    // c03
    @Test
    fun most_recent_edit_wins_when_it_is_local() = runSyncTest(flatTasks) {
        otherDevice.renameTask("t1", "remote")
        offline { updateTaskTitle(taskId("t1"), "local") }

        assertStateAfterSync("A[local, t2, t3] B[]")
    }

    // c04
    @Test
    fun most_recent_edit_wins_when_it_is_remote() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[remote, t2, t3] B[]")
    }

    // c01
    @Test
    fun subtask_created_under_a_task_deleted_remotely_becomes_top_level() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("A"), taskId("t1"), "n") }
        otherDevice.deleteTask("t1")

        assertStateAfterSync("A[n, t2, t3] B[]")
    }

    // c02
    @Test
    fun task_created_in_a_task_list_deleted_remotely_is_not_lost() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("B"), title = "n") }
        otherDevice.deleteTaskList("B")

        assertStateAfterSync("A[n, t1, t2, t3]")
    }

    @Test
    fun task_edited_after_being_deleted_remotely_stays_deleted() = runSyncTest(flatTasks) {
        otherDevice.deleteTask("t1")
        offline { updateTaskTitle(taskId("t1"), "local") }

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun task_moved_under_a_task_deleted_remotely_becomes_top_level() = runSyncTest(flatTasks) {
        otherDevice.deleteTask("t1")
        offline { indentTask(taskId("t2")) }

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun move_and_remote_edit_are_both_kept() = runSyncTest(flatTasks) {
        offline { moveToList(taskId("t1"), taskListId("B")) }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[t2, t3] B[remote]")
    }

    @Test
    fun edit_and_remote_move_to_another_list_are_both_kept() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        otherDevice.moveTask("t1", destinationTaskListTitle = "B")

        assertStateAfterSync("A[t2, t3] B[local]")
    }

    @Test
    fun completion_and_remote_edit_are_both_kept() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(taskId("t1")) }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[t2, t3, ✓remote] B[]")
    }

    @Test
    fun edit_and_remote_completion_are_both_kept() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        otherDevice.completeTask("t1")

        assertStateAfterSync("A[t2, t3, ✓local] B[]")
    }

    @Test
    fun most_recent_task_list_renaming_wins() = runSyncTest(flatTasks) {
        offline {
            renameTaskList(taskListId("A"), "local A")
            renameTaskList(taskListId("B"), "older B")
        }
        otherDevice.renameTaskList("B", "remote B")

        assertStateAfterSync("local A[t1, t2, t3] remote B[]")
    }

    @Test
    fun different_fields_edited_on_both_sides_keep_the_most_recent_edit_as_a_whole() = runSyncTest(flatTasks) {
        otherDevice.renameTask("t1", "remote 1")
        offline { updateTaskNotes(taskId("t1"), "local 1") }
        offline { updateTaskNotes(taskId("t2"), "local 2") }
        otherDevice.renameTask("t2", "remote 2")

        assertStateAfterSync("A[t1, remote 2, t3] B[]")
        assertEquals("local 1", findTask("t1").notes)
        assertEquals("", findTask("remote 2").notes)
    }

    @Test
    fun task_deleted_stays_deleted_despite_a_more_recent_remote_edit() = runSyncTest(flatTasks) {
        offline { deleteTask(taskId("t1")) }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun parent_task_deleted_is_deleted_with_a_subtask_created_remotely() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTask(taskId("p")) }
        otherDevice.createTask("A", "n", parentTitle = "p")

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    @Test
    fun task_list_deleted_is_deleted_with_a_task_created_remotely() = runSyncTest(flatTasks) {
        offline { deleteTaskList(taskListId("B")) }
        otherDevice.createTask("B", "n")

        assertStateAfterSync("A[t1, t2, t3]")
    }

    @Test
    fun task_deleted_on_both_sides_is_deleted() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTask(taskId("p")) }
        otherDevice.deleteTask("p")

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    @Test
    fun task_list_deleted_on_both_sides_is_deleted() = runSyncTest(flatTasks) {
        offline { deleteTaskList(taskListId("B")) }
        otherDevice.deleteTaskList("B")

        assertStateAfterSync("A[t1, t2, t3]")
    }

    @Test
    fun task_moved_under_a_task_completed_remotely_is_completed() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t2")) }
        otherDevice.completeTask("t1")

        assertStateAfterSync("A[t3, ✓t1, >✓t2] B[]")
    }

    @Test
    fun task_moved_under_a_task_moved_to_another_list_remotely_becomes_top_level() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t2")) }
        otherDevice.moveTask("t1", destinationTaskListTitle = "B")

        assertStateAfterSync("A[t2, t3] B[t1]")
    }

    @Test
    fun task_moved_under_a_task_indented_remotely_is_nested_deeper() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t3")) }
        otherDevice.moveTask("t2", parentTitle = "t1")

        repository.sync()

        assertEquals("A[t1, >t2, >>t3] B[]", otherDevice.state())
        // the app only displays 2 levels, but keeps the hierarchy
        val storedTasks = database.getTaskDao().getAllAsFlow().first().associateBy { it.title }
        assertEquals(storedTasks.getValue("t1").id, storedTasks.getValue("t2").parentTaskLocalId)
        assertEquals(storedTasks.getValue("t2").id, storedTasks.getValue("t3").parentTaskLocalId)
    }

    @Test
    fun task_moved_to_a_task_list_deleted_remotely_is_not_lost() = runSyncTest(threeTaskLists) {
        offline { moveToList(taskId("b"), taskListId("C")) }
        otherDevice.deleteTaskList("C")

        assertStateAfterSync("A[a] B[b]")
    }

    @Test
    fun task_moved_to_different_lists_on_both_sides_follows_the_local_move_when_it_is_the_most_recent() = runSyncTest(threeTaskLists) {
        otherDevice.moveTask("a", destinationTaskListTitle = "B")
        offline { moveToList(taskId("a"), taskListId("C")) }

        assertStateAfterSync("A[] B[b] C[a, c]")
    }

    @Test
    fun task_moved_to_different_lists_on_both_sides_follows_the_remote_move_when_it_is_the_most_recent() = runSyncTest(threeTaskLists) {
        offline { moveToList(taskId("a"), taskListId("C")) }
        otherDevice.moveTask("a", destinationTaskListTitle = "B")

        // the date of the task doesn't tell when it was moved: it's also changed by an edit, or by a move of its parent
        assertStateAfterSync("A[] B[a, b] C[c]", currently = "A[] B[b] C[a, c]")
    }

    @Test
    fun different_tasks_reordered_on_both_sides_are_both_reordered() = runSyncTest(flatTasks) {
        offline { moveToTop(taskId("t3")) }
        otherDevice.moveTask("t1", previousTitle = "t2")

        assertStateAfterSync("A[t3, t2, t1] B[]")
    }

    @Test
    fun same_task_reordered_on_both_sides_follows_the_local_order_Google_Tasks_does_not_date_the_remote_one() = runSyncTest(flatTasks) {
        offline { moveToTop(taskId("t2")) }
        otherDevice.moveTask("t2", previousTitle = "t3")

        assertStateAfterSync("A[t2, t1, t3] B[]")
    }

    @Test
    fun parent_task_completed_completes_a_subtask_created_remotely() = runSyncTest(tasksWithSubtasks) {
        offline { toggleTaskCompletionState(taskId("p")) }
        otherDevice.createTask("A", "n", parentTitle = "p")

        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2, >✓n] B[b1, b2]")
    }

    @Test
    fun subtask_created_under_a_task_completed_remotely_is_completed() = runSyncTest(tasksWithSubtasks) {
        offline { createTask(taskListId("A"), taskId("p"), "n") }
        otherDevice.completeTask("p")

        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2, >✓n] B[b1, b2]")
    }

    @Test
    fun subtask_reopened_under_a_task_completed_remotely_becomes_top_level() = runSyncTest(completedSubtask) {
        offline { toggleTaskCompletionState(taskId("c")) }
        otherDevice.completeTask("p")

        assertStateAfterSync("A[c, ✓p]")
    }

    private val threeTaskLists: InMemoryGoogleTasks.() -> Unit = {
        seedTaskList("A") { task("a") }
        seedTaskList("B") { task("b") }
        seedTaskList("C") { task("c") }
    }

    private val completedSubtask: InMemoryGoogleTasks.() -> Unit = {
        seedTaskList("A") {
            task("p") {
                task("c", isCompleted = true)
            }
        }
    }

    /** Runs [action] on the other device right before the next [count] task updates, once the app has read the task. */
    private fun SyncTestScope.beforeUpdates(count: Int = 1, action: suspend OtherDevice.(index: Int) -> Unit) {
        var index = 0
        app.beforeRequest = { name, _ ->
            if (name == "tasks.update" && index < count) {
                otherDevice.action(index++)
            }
        }
    }

    @Test
    fun remote_edit_made_while_an_edit_is_being_sent_is_not_overwritten() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        beforeUpdates { renameTask("t1", "remote") }

        assertStateAfterSync("A[remote, t2, t3] B[]")
    }

    @Test
    fun remote_edit_made_while_a_completion_is_being_sent_is_kept() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(taskId("t1")) }
        beforeUpdates { renameTask("t1", "remote") }

        assertStateAfterSync("A[t2, t3, ✓remote] B[]")
    }

    @Test
    fun remote_completion_made_while_an_edit_is_being_sent_is_kept() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        beforeUpdates { completeTask("t1") }

        // the most recent change wins for the title, completing the task doesn't change it
        assertStateAfterSync("A[t2, t3, ✓local] B[]")
    }

    @Test
    fun task_deleted_remotely_while_an_edit_is_being_sent_stays_deleted() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        beforeUpdates { deleteTask("t1") }

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun edit_is_kept_for_the_next_sync_when_the_task_keeps_changing_remotely() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        beforeUpdates(count = 3) { index -> if (index % 2 == 0) completeTask("t1") else reopenTask("t1") }

        repository.sync()
        assertEquals(3, app.requests.count { it == "tasks.update" })
        assertEquals("A[t2, t3, ✓t1] B[]", otherDevice.state())

        assertStateAfterSync("A[t2, t3, ✓local] B[]")
    }
}
