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
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours

/** Periodic syncs only fetch the open task list and the ones which changed, to spare requests. */
class ChangedTaskListsSyncTest {
    private val threeTaskLists: InMemoryGoogleTasks.() -> Unit = {
        seedTaskList("A") {
            task("a1")
            task("a2")
        }
        seedTaskList("B") { task("b") }
        seedTaskList("C") { task("c") }
    }

    private suspend fun SyncTestScope.requestsDuring(block: suspend SyncTestScope.() -> Unit): List<String> {
        val initialCount = app.requests.size
        block()
        return app.requests.drop(initialCount)
    }

    private suspend fun SyncTestScope.syncChanges(openTaskList: String? = null) {
        repository.syncChanges(openTaskList?.let { taskListId(it) })
    }

    @Test
    fun `only task lists are requested when nothing changed`() = runSyncTest(threeTaskLists) {
        assertEquals(listOf("tasklists.list"), requestsDuring { syncChanges() })
    }

    @Test
    fun `all task lists are fetched by the first sync`() = runSyncTest(threeTaskLists) {
        otherDevice.renameTask("b", "edited")
        restartApp()

        syncChanges()

        assertLocalState("A[a1, a2] B[edited] C[c]")
    }

    @Test
    fun `open task list is always fetched`() = runSyncTest(threeTaskLists) {
        otherDevice.renameTask("b", "edited")

        val requests = requestsDuring { syncChanges(openTaskList = "B") }

        assertEquals(listOf("tasklists.list", "tasks.list"), requests)
        assertLocalState("A[a1, a2] B[edited] C[c]")
    }

    @Test
    fun `task edited in another task list is updated once the list is open or everything is synced`() = runSyncTest(threeTaskLists) {
        otherDevice.renameTask("b", "edited b")
        otherDevice.renameTask("c", "edited c")
        syncChanges(openTaskList = "A")
        assertLocalState("A[a1, a2] B[b] C[c]")

        syncChanges(openTaskList = "B")
        assertLocalState("A[a1, a2] B[edited b] C[c]")

        repository.sync()
        assertLocalState("A[a1, a2] B[edited b] C[edited c]")
    }

    @Test
    fun `task lists changed remotely are fetched once`() = runSyncTest(threeTaskLists) {
        otherDevice.createTask("A", "n")
        otherDevice.completeTask("b")

        val requests = requestsDuring { syncChanges() }

        assertEquals(listOf("tasklists.list", "tasks.list", "tasks.list"), requests)
        assertLocalState("A[n, a1, a2] B[✓b] C[c]")
        assertEquals(listOf("tasklists.list"), requestsDuring { syncChanges() })
    }

    @Test
    fun `task lists created and deleted remotely are created and deleted`() = runSyncTest(threeTaskLists) {
        otherDevice.createTaskList("D")
        otherDevice.createTask("D", "d")
        otherDevice.deleteTaskList("B")

        syncChanges()

        assertLocalState("A[a1, a2] C[c] D[d]")
    }

    @Test
    fun `task moved to another task list remotely is moved and keeps its local id`() = runSyncTest(threeTaskLists) {
        val taskId = taskId("a1")
        otherDevice.moveTask("a1", destinationTaskListTitle = "B")

        syncChanges()

        assertLocalState("A[a2] B[a1, b] C[c]")
        assertEquals(taskId, taskId("a1"))
    }

    @Test
    fun `task list which failed to be fetched is fetched next time`() = runSyncTest(threeTaskLists) {
        val taskListId = otherDevice.taskListRemoteId("B")
        otherDevice.createTask("B", "n")
        app.beforeRequest = { name, id -> if (name == "tasks.list" && id == taskListId) throw tasksApiException(500, "backendError") }
        runCatching { syncChanges() }
        app.beforeRequest = { _, _ -> }

        syncChanges()

        assertLocalState("A[a1, a2] B[n, b] C[c]")
    }

    @Test
    fun `task is back when its deletion is refused`() = runSyncTest(threeTaskLists) {
        app.beforeRequest = { name, _ -> if (name == "tasks.delete") throw tasksApiException(403, "forbidden") }
        repository.deleteTask(taskId("b"))
        assertLocalState("A[a1, a2] B[] C[c]")

        syncChanges()

        assertLocalState("A[a1, a2] B[b] C[c]")
    }

    @Test
    fun `task list is back with its tasks when its deletion is refused`() = runSyncTest(threeTaskLists) {
        repository.deleteTaskList(taskListId("A"))

        syncChanges()

        assertLocalState("B[b] C[c] A[a1, a2]")
    }

    @Test
    fun `task is back in its task list when its move is refused`() = runSyncTest(threeTaskLists) {
        app.beforeRequest = { name, _ -> if (name == "tasks.move") throw tasksApiException(403, "forbidden") }
        repository.moveToList(taskId("b"), taskListId("C"))

        syncChanges()

        assertLocalState("A[a1, a2] B[b] C[c]")
    }

    @Test
    fun `remote edit made in the meantime is fetched once a change of the same task list is sent`() = runSyncTest(threeTaskLists) {
        offline { updateTaskTitle(taskId("a1"), "local") }
        otherDevice.renameTask("a2", "remote")

        syncChanges()

        assertLocalState("A[local, remote] B[b] C[c]")
    }

    @Test
    fun `everything is fetched after the account changed`() = runSyncTest(threeTaskLists) {
        repository.changeAccount { false }
        otherDevice.renameTask("b", "edited")

        syncChanges()

        assertLocalState("A[a1, a2] B[edited] C[c]")
    }

    @Test
    fun `full sync requested during another one is not reduced`() = runSyncTest(threeTaskLists) {
        otherDevice.renameTask("b", "edited")
        var isRequested = false
        app.beforeRequest = { name, _ ->
            if (name == "tasklists.list" && !isRequested) {
                isRequested = true
                repository.sync()
                repository.syncChanges(null)
            }
        }

        syncChanges()

        assertLocalState("A[a1, a2] B[edited] C[c]")
    }

    @Test
    fun `nothing is missed whatever the changes made on both sides`() = checkRandomChanges()

    @Test
    fun `nothing is missed whatever the changes made on both sides even when some are refused or fail`() =
        checkRandomChanges(errorRate = 0.3)

    /** Except remote edits, which are only known once the task list is fetched for another reason. */
    private fun checkRandomChanges(errorRate: Double = 0.0) {
        repeat(200) { seed ->
            runSyncTest(threeTaskLists) {
                val random = Random(seed)
                val changes = mutableListOf<String>()
                repeat(20) { index ->
                    app.isNetworkAvailable = random.nextBoolean()
                    app.beforeRequest = { name, _ ->
                        val isChange = name != "tasklists.list" && name != "tasks.list"
                        if (isChange && random.nextDouble() < errorRate) {
                            throw if (random.nextBoolean()) tasksApiException(403, "forbidden") else tasksApiException(500, "backendError")
                        }
                    }
                    val name = "n$index"
                    changes += changeLocally(random, name)
                    changes += changeRemotely(random, "r$name")
                    if (random.nextInt(3) == 0) {
                        changes += "sync"
                        runCatching { repository.syncChanges(null) }
                    }
                }
                app.isNetworkAvailable = true
                app.beforeRequest = { _, _ -> }
                repeat(3) {
                    clock.advanceBy(1.hours)
                    syncChanges()
                }

                val state = localState()
                restartApp()
                repository.sync()
                assertEquals(localState(), state, "seed $seed: $changes")
            }
        }
    }

    private suspend fun SyncTestScope.changeLocally(random: Random, name: String): String {
        val taskLists = repository.getTaskLists().first()
        val taskList = taskLists.randomOrNull(random) ?: return "nothing"
        val task = taskLists.flatMap { it.tasks }.randomOrNull(random)
        return when (random.nextInt(8)) {
            0 -> "create $name in ${taskList.title}".also { repository.createTask(taskList.id, title = name) }
            1 -> "create list $name".also { repository.createTaskList(name) }
            2 -> "delete list ${taskList.title}".also { repository.deleteTaskList(taskList.id) }
            3 -> "delete ${task?.title}".also { task?.let { repository.deleteTask(it.id) } }
            4 -> "toggle ${task?.title}".also { task?.let { repository.toggleTaskCompletionState(it.id) } }
            5 -> "move ${task?.title} to ${taskList.title}".also {
                if (task != null && task !in taskList.tasks) repository.moveToList(task.id, taskList.id)
            }

            6 -> "top ${task?.title}".also { if (task?.isCompleted == false && task.indent == 0) repository.moveToTop(task.id) }
            else -> "rename ${task?.title} to $name".also { task?.let { repository.updateTaskTitle(it.id, name) } }
        }
    }

    private suspend fun SyncTestScope.changeRemotely(random: Random, name: String): String {
        val taskLists = otherDevice.titles()
        val taskListTitle = taskLists.keys.random(random)
        val title = taskLists.values.flatten().randomOrNull(random)
        return when (random.nextInt(7)) {
            0 -> "remote create $name in $taskListTitle".also { otherDevice.createTask(taskListTitle, name) }
            1 -> "remote create list $name".also { otherDevice.createTaskList(name) }
            2 -> "remote delete list $taskListTitle".also { if (taskListTitle != "A") otherDevice.deleteTaskList(taskListTitle) }
            3 -> "remote delete $title".also { title?.let { otherDevice.deleteTask(it) } }
            4 -> "remote complete $title".also { title?.let { otherDevice.completeTask(it) } }
            5 -> "remote move $title to $taskListTitle".also { title?.let { otherDevice.moveTask(it, destinationTaskListTitle = taskListTitle) } }
            else -> "remote rename list $taskListTitle to $name".also {
                if (taskListTitle != "A") otherDevice.renameTaskList(taskListTitle, name)
            }
        }
    }
}
