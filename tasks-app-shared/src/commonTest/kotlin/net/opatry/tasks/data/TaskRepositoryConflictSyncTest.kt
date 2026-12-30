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
import kotlin.test.Test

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
}
