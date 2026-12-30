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
    fun `task list created with subtasks keeps its hierarchy`() = runSyncTest(flatTasks) {
        offline {
            val taskListId = createTaskList("N")
            createTask(taskListId, title = "q")
            val parentId = createTask(taskListId, title = "p")
            createTask(taskListId, parentId, "c")
        }

        assertStateAfterSync(
            expected = "A[t1, t2, t3] B[] N[p, >c, q]",
            currently = "A[t1, t2, t3] B[] N[q, c, p]",
        )
    }

    // f02
    @Test
    fun `tasks created keep their order`() = runSyncTest(flatTasks) {
        offline {
            createTask(taskListId("A"), title = "n1")
            createTask(taskListId("A"), title = "n2")
            createTask(taskListId("A"), title = "n3")
        }

        assertStateAfterSync(
            expected = "A[n3, n2, n1, t1, t2, t3] B[]",
            currently = "A[n1, n2, n3, t1, t2, t3] B[]",
        )
    }

    // f03
    @Test
    fun `subtask created stays under its parent`() = runSyncTest(flatTasks) {
        offline { createTask(taskListId("A"), taskId("t1"), "n") }

        assertStateAfterSync(
            expected = "A[t1, >n, t2, t3] B[]",
            currently = "A[n, t1, t2, t3] B[]",
        )
    }

    // f04
    @Test
    fun `task list renamed is renamed`() = runSyncTest(flatTasks) {
        offline { renameTaskList(taskListId("A"), "Z") }

        assertStateAfterSync(
            expected = "Z[t1, t2, t3] B[]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f05
    @Test
    fun `task edited is edited`() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "z") }

        assertStateAfterSync(
            expected = "A[z, t2, t3] B[]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f06
    @Test
    fun `task completed is completed`() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(taskId("t2")) }

        assertStateAfterSync(
            expected = "A[t1, t3, ✓t2] B[]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f07
    @Test
    fun `task deleted is deleted`() = runSyncTest(flatTasks) {
        offline { deleteTask(taskId("t2")) }

        assertStateAfterSync(
            expected = "A[t1, t3] B[]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f08
    @Test
    fun `task list deleted is deleted`() = runSyncTest(tasksWithSubtasks) {
        offline { deleteTaskList(taskListId("B")) }

        assertStateAfterSync(
            expected = "A[p, >c1, >c2, x]",
            currently = "A[p, >c1, >c2, x] B[b1, b2]",
        )
    }

    // f14
    @Test
    fun `completed tasks cleared are deleted`() = runSyncTest({
    seedTaskList("A") {
        task("todo")
        task("done", isCompleted = true)
    }
}) {
        offline { clearTaskListCompletedTasks(taskListId("A")) }

        assertStateAfterSync(
            expected = "A[todo]",
            currently = "A[todo, ✓done]",
        )
    }

    // f09
    @Test
    fun `task indented is indented`() = runSyncTest(flatTasks) {
        offline { indentTask(taskId("t2")) }

        assertStateAfterSync(
            expected = "A[t1, >t2, t3] B[]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f10
    @Test
    fun `subtask unindented is unindented`() = runSyncTest(tasksWithSubtasks) {
        offline { unindentTask(taskId("c1")) }

        assertStateAfterSync(
            expected = "A[p, >c2, c1, x] B[b1, b2]",
            currently = "A[p, >c1, >c2, x] B[b1, b2]",
        )
    }

    // f11
    @Test
    fun `task moved to top is put first`() = runSyncTest(flatTasks) {
        offline { moveToTop(taskId("t3")) }

        assertStateAfterSync(
            expected = "A[t3, t1, t2] B[]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f12
    @Test
    fun `task moved to another list is moved`() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("x"), taskListId("B")) }

        assertStateAfterSync(
            expected = "A[p, >c1, >c2] B[x, b1, b2]",
            currently = "A[p, >c1, >c2, x] B[b1, b2]",
        )
    }

    // f13
    @Test
    fun `task moved to a new list is moved`() = runSyncTest(flatTasks) {
        offline { moveToNewList(taskId("t2"), "N") }

        assertStateAfterSync(
            expected = "A[t1, t3] B[] N[t2]",
            currently = "A[t1, t2, t3] B[] N[]",
        )
    }

    // f15
    @Test
    fun `task edited then moved to another list is edited and moved`() = runSyncTest(flatTasks) {
        offline {
            updateTaskTitle(taskId("t2"), "z")
            moveToList(taskId("z"), taskListId("B"))
        }

        assertStateAfterSync(
            expected = "A[t1, t3] B[z]",
            currently = "A[t1, t2, t3] B[]",
        )
    }

    // f16
    @Test
    fun `task created then deleted is never sent`() = runSyncTest(flatTasks) {
        offline { deleteTask(createTask(taskListId("A"), title = "n")) }

        assertStateAfterSync("A[t1, t2, t3] B[]")
        assertFalse("tasks.insert" in app.requests)
        assertFalse("tasks.delete" in app.requests)
    }

    // f17
    @Test
    fun `task created then completed is created as completed`() = runSyncTest(flatTasks) {
        offline { toggleTaskCompletionState(createTask(taskListId("A"), title = "n")) }

        assertStateAfterSync("A[t1, t2, t3, ✓n] B[]")
    }

    // v05
    @Test
    fun `parent task deleted before being synced is deleted with its subtasks`() = runSyncTest(flatTasks) {
        offline {
            val parentId = createTask(taskListId("A"), title = "p")
            createTask(taskListId("A"), parentId, "c")
            deleteTask(parentId)
        }

        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    // v01
    @Test
    fun `subtask unindented is visible before sync`() = runSyncTest(tasksWithSubtasks) {
        offline { unindentTask(taskId("c1")) }

        assertLocalState("A[p, >c2, c1, x] B[b1, b2]")
    }

    // v02
    @Test
    fun `subtask moved to another list is visible before sync`() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("c1"), taskListId("B")) }

        assertLocalState("A[p, >c2, x] B[c1, b1, b2]")
    }

    // v03
    @Test
    fun `parent task moved to another list carries its subtasks before sync`() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("p"), taskListId("B")) }

        assertLocalState("A[x] B[p, >c1, >c2, b1, b2]")
    }

    // v04
    @Test
    fun `task moved to another list shifts positions before sync`() = runSyncTest(tasksWithSubtasks) {
        offline { moveToList(taskId("x"), taskListId("B")) }

        assertEquals(listOf(0, 1, 2), listOf("x", "b1", "b2").map { findTask(it).position.toInt() })
    }

    // v06
    @Test
    fun `completed task reopened is put first before sync`() = runSyncTest({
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
    fun `task reopened can be deleted before sync`() = runSyncTest({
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
    fun `parent task moved to a new list carries its subtasks before sync`() = runSyncTest(tasksWithSubtasks) {
        offline { moveToNewList(taskId("p"), "N") }

        assertLocalState("A[x] B[b1, b2] N[p, >c1, >c2]")
    }

    @Test
    fun `parent task completed is completed with its subtasks before sync`() = runSyncTest(tasksWithSubtasks) {
        offline { toggleTaskCompletionState(taskId("p")) }

        assertLocalState("A[x, ✓p, >✓c1, >✓c2] B[b1, b2]")
        assertEquals(0, findTask("x").position.toInt())
    }

    @Test
    fun `parent task reopened leaves its subtasks completed before sync`() = runSyncTest(tasksWithSubtasks) {
        offline {
            toggleTaskCompletionState(taskId("p"))
            toggleTaskCompletionState(taskId("p"))
        }

        assertLocalState("A[p, >✓c1, >✓c2, x] B[b1, b2]")
    }

    @Test
    fun `subtask reopened under a completed parent becomes top level before sync`() = runSyncTest(tasksWithSubtasks) {
        offline {
            toggleTaskCompletionState(taskId("p"))
            toggleTaskCompletionState(taskId("c1"))
        }

        assertLocalState("A[c1, x, ✓p, >✓c2] B[b1, b2]")
    }
}
