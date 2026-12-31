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
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.test.Test
import kotlin.test.assertEquals

/** Changes made both in the app without network and on another device. Comments are scenario ids in `sync_checklist.md`. */
class TaskRepositoryConflictSyncTest {
    // c03
    @Test
    fun `most recent edit wins when it is local`() = runSyncTest(flatTasks) {
        otherDevice.renameTask("t1", "remote")
        offline { updateTaskTitle(taskId("t1"), "local") }

        assertStateAfterSync("A[local, t2, t3] B[]")
    }

    // c04
    @Test
    fun `most recent edit wins when it is remote`() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[remote, t2, t3] B[]")
    }

    // c01
    @Test
    fun `subtask created under a task deleted remotely becomes top level`() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("A"), taskId("t1"), "n") }
        otherDevice.deleteTask("t1")

        assertStateAfterSync("A[n, t2, t3] B[]")
    }

    // c02
    @Test
    fun `task created in a task list deleted remotely is not lost`() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("B"), title = "n") }
        otherDevice.deleteTaskList("B")

        assertStateAfterSync("A[n, t1, t2, t3]")
    }

    @Test
    fun `task edited after being deleted remotely stays deleted`() = runSyncTest(flatTasks) {
        otherDevice.deleteTask("t1")
        offline { updateTaskTitle(taskId("t1"), "local") }

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun `task moved under a task deleted remotely becomes top level`() = runSyncTest(flatTasks) {
        otherDevice.deleteTask("t1")
        offline { indentTask(taskId("t2")) }

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun `move and remote edit are both kept`() = runSyncTest(flatTasks) {
        offline { moveToList(taskId("t1"), taskListId("B")) }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[t2, t3] B[remote]")
    }

    @Test
    fun `edit and remote move to another list are both kept`() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        otherDevice.moveTask("t1", destinationTaskListTitle = "B")

        assertStateAfterSync("A[t2, t3] B[local]")
    }

    @Test
    fun `completion and remote edit are both kept`() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(taskId("t1")) }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[t2, t3, ✓remote] B[]")
    }

    @Test
    fun `edit and remote completion are both kept`() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "local") }
        otherDevice.completeTask("t1")

        assertStateAfterSync("A[t2, t3, ✓local] B[]")
    }

    @Test
    fun `most recent task list renaming wins`() = runSyncTest(flatTasks) {
        offline {
            renameTaskList(taskListId("A"), "local A")
            renameTaskList(taskListId("B"), "older B")
        }
        otherDevice.renameTaskList("B", "remote B")

        assertStateAfterSync("local A[t1, t2, t3] remote B[]")
    }

    @Test
    fun `different fields edited on both sides keep the most recent edit as a whole`() = runSyncTest(flatTasks) {
        otherDevice.renameTask("t1", "remote 1")
        offline { updateTaskNotes(taskId("t1"), "local 1") }
        offline { updateTaskNotes(taskId("t2"), "local 2") }
        otherDevice.renameTask("t2", "remote 2")

        assertStateAfterSync("A[t1, remote 2, t3] B[]")
        assertEquals("local 1", findTask("t1").notes)
        assertEquals("", findTask("remote 2").notes)
    }

    @Test
    fun `task deleted stays deleted despite a more recent remote edit`() = runSyncTest(flatTasks) {
        offline { deleteTask(taskId("t1")) }
        otherDevice.renameTask("t1", "remote")

        assertStateAfterSync("A[t2, t3] B[]")
    }

    @Test
    fun `parent task deleted is deleted with a subtask created remotely`() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTask(taskId("p")) }
        otherDevice.createTask("A", "n", parentTitle = "p")

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    @Test
    fun `task list deleted is deleted with a task created remotely`() = runSyncTest(flatTasks) {
        offline { deleteTaskList(taskListId("B")) }
        otherDevice.createTask("B", "n")

        assertStateAfterSync("A[t1, t2, t3]")
    }

    @Test
    fun `task deleted on both sides is deleted`() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTask(taskId("p")) }
        otherDevice.deleteTask("p")

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    @Test
    fun `task list deleted on both sides is deleted`() = runSyncTest(flatTasks) {
        offline { deleteTaskList(taskListId("B")) }
        otherDevice.deleteTaskList("B")

        assertStateAfterSync("A[t1, t2, t3]")
    }

    @Test
    fun `task moved under a task completed remotely is completed`() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t2")) }
        otherDevice.completeTask("t1")

        assertStateAfterSync("A[t3, ✓t1, >✓t2] B[]")
    }

    @Test
    fun `task moved under a task moved to another list remotely becomes top level`() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t2")) }
        otherDevice.moveTask("t1", destinationTaskListTitle = "B")

        assertStateAfterSync("A[t2, t3] B[t1]")
    }

    @Test
    fun `task moved under a task indented remotely is nested deeper`() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t3")) }
        otherDevice.moveTask("t2", parentTitle = "t1")

        repository.sync()

        assertEquals("A[t1, >t2, >t3] B[]", otherDevice.state())
        // the app only displays 2 levels, but keeps the hierarchy
        val storedTasks = database.getTaskDao().getAllAsFlow().first().associateBy { it.title }
        assertEquals(storedTasks.getValue("t1").id, storedTasks.getValue("t2").parentTaskLocalId)
        assertEquals(storedTasks.getValue("t2").id, storedTasks.getValue("t3").parentTaskLocalId)
    }

    @Test
    fun `task moved to a task list deleted remotely is not lost`() = runSyncTest(threeTaskLists) {
        offline { moveToList(taskId("b"), taskListId("C")) }
        otherDevice.deleteTaskList("C")

        assertStateAfterSync("A[a] B[b]")
    }

    @Test
    fun `task moved to different lists on both sides follows the local move when it is the most recent`() = runSyncTest(threeTaskLists) {
        otherDevice.moveTask("a", destinationTaskListTitle = "B")
        offline { moveToList(taskId("a"), taskListId("C")) }

        assertStateAfterSync("A[] B[b] C[a, c]")
    }

    @Test
    fun `task moved to different lists on both sides follows the remote move when it is the most recent`() = runSyncTest(threeTaskLists) {
        offline { moveToList(taskId("a"), taskListId("C")) }
        otherDevice.moveTask("a", destinationTaskListTitle = "B")

        // the date of the task doesn't tell when it was moved: it's also changed by an edit, or by a move of its parent
        assertStateAfterSync("A[] B[a, b] C[c]", currently = "A[] B[b] C[a, c]")
    }

    @Test
    fun `different tasks reordered on both sides are both reordered`() = runSyncTest(flatTasks) {
        offline { moveToTop(taskId("t3")) }
        otherDevice.moveTask("t1", previousTitle = "t2")

        assertStateAfterSync("A[t3, t2, t1] B[]")
    }

    @Test
    fun `same task reordered on both sides follows the local order, Google Tasks does not date the remote one`() = runSyncTest(flatTasks) {
        offline { moveToTop(taskId("t2")) }
        otherDevice.moveTask("t2", previousTitle = "t3")

        assertStateAfterSync("A[t2, t1, t3] B[]")
    }

    @Test
    fun `parent task completed completes a subtask created remotely`() = runSyncTest(tasksWithSubtasks) {
        offline { toggleTaskCompletionState(taskId("p")) }
        otherDevice.createTask("A", "n", parentTitle = "p")

        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2, >✓n] B[b1, b2]")
    }

    @Test
    fun `subtask created under a task completed remotely is completed`() = runSyncTest(tasksWithSubtasks) {
        offline { createTask(taskListId("A"), taskId("p"), "n") }
        otherDevice.completeTask("p")

        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2, >✓n] B[b1, b2]")
    }

    @Test
    fun `subtask reopened under a task completed remotely becomes top level`() = runSyncTest(completedSubtask) {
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
}
