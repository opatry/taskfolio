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
import net.opatry.tasks.data.util.assertState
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

        assertStateAfterSync(
            expected = "A[local, t2, t3] B[]",
            currently = "A[remote, t2, t3] B[]",
        )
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

        repository.sync()

        assertState(
            expected = true,
            currently = false,
            actual = repository.getTaskLists().first().flatMap { it.tasks }.any { it.title == "n" },
            name = "task still exists",
        )
    }
}
