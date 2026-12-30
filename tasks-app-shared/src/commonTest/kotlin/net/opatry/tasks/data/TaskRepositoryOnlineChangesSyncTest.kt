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
    fun `task created is put first`() = runSyncTest(flatTasks) {
        createTask("A", "n")

        assertStateAfterSync("A[n, t1, t2, t3] B[]")
    }

    // o02
    @Test
    fun `subtask created is put under its parent`() = runSyncTest(flatTasks) {
        createTask("A", "n", parentTitle = "t1")

        assertStateAfterSync("A[t1, >n, t2, t3] B[]")
    }

    // m01
    @Test
    fun `subtask created under a parent not synced yet stays under it`() = runSyncTest(flatTasks) {
        offline { createTask("A", "p") }

        createTask("A", "c", parentTitle = "p")

        assertStateAfterSync("A[p, >c, t1, t2, t3] B[]")
    }

    // o03
    @Test
    fun `task indented becomes a subtask of the previous one`() = runSyncTest(flatTasks) {
        repository.indentTask(taskId("t2"))

        assertStateAfterSync("A[t1, >t2, t3] B[]")
    }

    // o04
    @Test
    fun `task can be indented under a task just created`() = runSyncTest(flatTasks) {
        createTask("A", "n")
        repository.indentTask(taskId("t1"))

        assertStateAfterSync("A[n, >t1, t2, t3] B[]")
    }

    // o05
    @Test
    fun `subtask unindented is put after its parent`() = runSyncTest(tasksWithSubtasks) {
        repository.unindentTask(taskId("c1"))

        assertStateAfterSync("A[p, >c2, c1, x] B[b1, b2]")
    }

    // o06
    @Test
    fun `task moved to top is put first`() = runSyncTest(flatTasks) {
        repository.moveToTop(taskId("t3"))

        assertStateAfterSync("A[t3, t1, t2] B[]")
    }

    // o07
    @Test
    fun `task moved to another list is put first`() = runSyncTest(tasksWithSubtasks) {
        repository.moveToList(taskId("x"), taskListId("B"))

        assertStateAfterSync("A[p, >c1, >c2] B[x, b1, b2]")
    }

    // o08
    @Test
    fun `subtask moved to another list becomes top level`() = runSyncTest(tasksWithSubtasks) {
        repository.moveToList(taskId("c1"), taskListId("B"))

        assertStateAfterSync("A[p, >c2, x] B[c1, b1, b2]")
    }

    // o09
    @Test
    fun `parent task moved to another list carries its subtasks`() = runSyncTest(tasksWithSubtasks) {
        repository.moveToList(taskId("p"), taskListId("B"))

        assertStateAfterSync("A[x] B[p, >c1, >c2, b1, b2]")
    }

    // o13
    @Test
    fun `task moved to a new list creates it`() = runSyncTest(flatTasks) {
        repository.moveToNewList(taskId("t2"), "N")

        assertStateAfterSync("A[t1, t3] B[] N[t2]")
    }

    // o10
    @Test
    fun `parent task deleted is deleted with its subtasks`() = runSyncTest(tasksWithSubtasks) {
        repository.deleteTask(taskId("p"))

        assertStateAfterSync("A[x] B[b1, b2]")
    }

    // o11
    @Test
    fun `task list renamed keeps its tasks`() = runSyncTest(flatTasks) {
        repository.renameTaskList(taskListId("A"), "Z")

        assertStateAfterSync("Z[t1, t2, t3] B[]")
    }

    // o12
    @Test
    fun `subtask edited stays under its parent`() = runSyncTest(tasksWithSubtasks) {
        repository.updateTaskTitle(taskId("c1"), "z")

        assertStateAfterSync("A[p, >z, >c2, x] B[b1, b2]")
    }

    @Test
    fun `parent task reopened leaves its subtasks completed`() = runSyncTest(tasksWithSubtasks) {
        repository.toggleTaskCompletionState(taskId("p"))
        repository.toggleTaskCompletionState(taskId("p"))

        assertLocalState("A[p, >✓c1, >✓c2, x] B[b1, b2]")
        assertStateAfterSync("A[p, >✓c1, >✓c2, x] B[b1, b2]")
    }

    @Test
    fun `task reopened keeps its position`() = runSyncTest(flatTasks) {
        repository.toggleTaskCompletionState(taskId("t2"))
        repository.toggleTaskCompletionState(taskId("t2"))

        assertLocalState("A[t1, t2, t3] B[]")
        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    @Test
    fun `hidden task reopened is put first`() = runSyncTest(flatTasks) {
        otherDevice.completeTask("t2")
        otherDevice.clearCompletedTasks("A")
        repository.sync()

        repository.toggleTaskCompletionState(taskId("t2"))

        assertLocalState("A[t2, t1, t3] B[]")
        assertStateAfterSync("A[t2, t1, t3] B[]")
    }

    @Test
    fun `subtask reopened under a completed parent stays under it`() = runSyncTest(tasksWithSubtasks) {
        repository.toggleTaskCompletionState(taskId("p"))
        repository.toggleTaskCompletionState(taskId("c1"))

        assertLocalState("A[x, ✓p, >c1, >✓c2] B[b1, b2]")
        assertStateAfterSync("A[x, ✓p, >c1, >✓c2] B[b1, b2]")
    }

    // o14
    @Test
    fun `parent task completed is completed with its subtasks`() = runSyncTest(tasksWithSubtasks) {
        repository.toggleTaskCompletionState(taskId("p"))

        assertLocalState("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
        assertStateAfterSync("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
    }

    @Test
    fun `task indented after a completed one goes under the previous remaining task`() = runSyncTest(flatTasks) {
        repository.toggleTaskCompletionState(taskId("t2"))

        repository.indentTask(taskId("t3"))

        assertStateAfterSync("A[t1, >t3, ✓t2] B[]")
    }

    @Test
    fun `task with completed subtasks only can not be indented`() = runSyncTest(tasksWithSubtasks) {
        repository.moveToTop(taskId("x"))
        repository.toggleTaskCompletionState(taskId("c1"))
        repository.toggleTaskCompletionState(taskId("c2"))

        assertFailsWith<IllegalArgumentException> {
            repository.indentTask(taskId("p"))
        }

        assertStateAfterSync("A[x, p, >✓c1, >✓c2] B[b1, b2]")
    }
}
