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

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import net.opatry.google.tasks.TasksApiException
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/** How local changes are kept then sent to Google Tasks. */
class PendingChangesSyncTest {
    private suspend fun SyncTestScope.hasPendingChanges() = database.getPendingChangeDao().hasAny(activeAccountId())

    @Test
    fun offline_changes_are_sent_after_an_app_restart() = runSyncTest(tasksWithSubtasks) {
        offline {
            updateTaskTitle(taskId("c1"), "z")
            deleteTask(taskId("x"))
        }

        restartApp()

        assertStateAfterSync("A[p, >z, >c2] B[b1, b2]")
        assertFalse(hasPendingChanges())
    }

    @Test
    fun offline_changes_are_sent_along_with_next_online_change() = runSyncTest(flatTasks) {
        offline { updateTaskTitle(taskId("t1"), "z") }

        createTask("B", "n")

        assertEquals("A[z, t2, t3] B[n]", otherDevice.state())
    }

    @Test
    fun several_changes_on_the_same_items_are_sent_in_order() = runSyncTest(tasksWithSubtasks) {
        offline {
            val taskListId = createTaskList("N")
            val taskId = createTask(taskListId, title = "n")
            updateTaskTitle(taskId, "m")
            moveToTop(taskId("x"))
            createTask(taskListId("A"), taskId("x"), "y")
            moveToList(taskId("x"), taskListId)
            indentTask(taskId)
            updateTaskNotes(taskId, "notes")
            renameTaskList(taskListId, "M")
            moveToList(taskId("c1"), taskListId("B"))
            deleteTask(taskId("p"))
        }

        assertLocalState("A[] B[c1, b1, b2] M[x, >y, >m]")
        assertStateAfterSync("A[] B[c1, b1, b2] M[x, >y, >m]")
        assertEquals("notes", findTask("m").notes)
    }

    @Test
    fun edits_of_the_same_task_are_sent_once() = runSyncTest(flatTasks) {
        offline {
            updateTaskTitle(taskId("t1"), "a")
            updateTaskNotes(taskId("a"), "notes")
            updateTaskTitle(taskId("a"), "b")
        }

        assertStateAfterSync("A[b, t2, t3] B[]")
        assertEquals("notes", findTask("b").notes)
        assertEquals(1, app.requests.count { it == "tasks.update" })
    }

    @Test
    fun task_with_subtasks_created_then_deleted_is_never_sent() = runSyncTest(flatTasks) {
        offline {
            val parentId = createTask(taskListId("A"), title = "p")
            createTask(taskListId("A"), parentId, "c")
            deleteTask(parentId)
        }

        assertStateAfterSync("A[t1, t2, t3] B[]")
        assertFalse("tasks.insert" in app.requests)
    }

    @Test
    fun remote_data_does_not_replace_changes_which_can_not_be_sent_yet() = runSyncTest(flatTasks) {
        listOf(
            tasksApiException(503, "backendError"),
            tasksApiException(429, "rateLimitExceeded"),
            tasksApiException(403, "quotaExceeded"),
            tasksApiException(401, "authError"),
            SerializationException("unreadable error page"),
            IOException("Timeout"),
        ).forEachIndexed { index, error ->
            clock.advanceBy(1.hours)
            app.beforeRequest = { name, _ -> if (name == "tasks.update") throw error }
            repository.updateTaskTitle(taskId(if (index == 0) "t1" else "edit${index - 1}"), "edit$index")

            repository.sync()

            assertLocalState("A[edit$index, t2, t3] B[]")
            assertTrue(hasPendingChanges())
        }
        app.beforeRequest = { _, _ -> }
        clock.advanceBy(1.hours)

        assertStateAfterSync("A[edit5, t2, t3] B[]")
    }

    @Test
    fun rejected_change_does_not_block_next_ones() = runSyncTest(flatTasks) {
        listOf(
            tasksApiException(400, "invalid"),
            tasksApiException(403, "forbidden"),
            tasksApiException(404, "notFound"),
        ).forEachIndexed { index, error ->
            offline {
                updateTaskTitle(taskId(if (index == 0) "t1" else "edit${index - 1}"), "edit$index")
                createTask(taskListId("B"), title = "n$index")
            }
            app.beforeRequest = { name, _ -> if (name == "tasks.update") throw error }

            repository.sync()

            assertEquals("n$index", findTask("n$index").title)
            assertTrue("n$index" in otherDevice.state())
        }

        assertStateAfterSync("A[t1, t2, t3] B[n2, n1, n0]")
    }

    @Test
    fun too_long_title_does_not_block_next_changes() = runSyncTest(flatTasks) {
        offline {
            createTask(taskListId("A"), title = "x".repeat(1025))
            createTask(taskListId("B"), title = "n")
        }

        repository.sync()

        assertEquals("A[t1, t2, t3] B[n]", otherDevice.state())
        assertEquals(4, repository.getTaskLists().first().first { it.title == "A" }.tasks.size, "task is kept locally")
    }

    @Test
    fun local_only_data_prior_to_pending_changes_is_sent() = runSyncTest(flatTasks) {
        val date = Instant.parse("2025-01-01T00:00:00Z")
        val taskListId = database.getTaskListDao().insert(TaskListEntity(accountId = activeAccountId(), title = "N", lastUpdateDate = date))
        suspend fun insert(title: String, position: Int, parentId: Long? = null, isCompleted: Boolean = false) = database.getTaskDao().insert(
            TaskEntity(
                title = title,
                parentListLocalId = taskListId,
                parentTaskLocalId = parentId,
                position = position.toString().padStart(20, '0'),
                lastUpdateDate = date,
                isCompleted = isCompleted,
                completionDate = date.takeIf { isCompleted },
            )
        )
        val parentId = insert("p", 0)
        insert("q", 1)
        insert("done", 2, isCompleted = true)
        insert("c1", 0, parentId)
        insert("c2", 1, parentId)

        assertStateAfterSync("A[t1, t2, t3] B[] N[p, >c1, >c2, q, ✓done]")
    }

    @Test
    fun any_sequence_of_offline_changes_gives_the_same_state_once_synced() = checkRandomChanges()

    @Test
    fun any_sequence_of_offline_changes_gives_the_same_state_once_synced_even_when_responses_are_lost() =
        checkRandomChanges(lostResponseRate = 0.3)

    @Test
    fun any_sequence_of_offline_changes_gives_the_same_content_once_synced_even_when_the_server_fails() =
        checkRandomChanges(serverErrorRate = 0.3)

    private fun checkRandomChanges(lostResponseRate: Double = 0.0, serverErrorRate: Double = 0.0) {
        repeat(200) { seed ->
            runSyncTest(tasksWithSubtasks) {
                val random = Random(seed)
                val changes = mutableListOf<String>()
                var count = 0
                offline {
                    repeat(15) {
                        val taskLists = getTaskLists().first()
                        val taskList = taskLists.random(random)
                        val task = taskLists.flatMap { it.tasks }.filterNot { it.isCompleted }.randomOrNull(random)
                        val name = "n${count++}"
                        when (random.nextInt(12)) {
                            0 -> changes += "create $name in ${taskList.title}".also { createTask(taskList.id, title = name) }
                            1 -> if (task != null && task.indent == 0) {
                                val parentList = taskLists.first { task in it.tasks }
                                changes += "create $name under ${task.title}".also { createTask(parentList.id, task.id, name) }
                            }

                            2 -> if (task != null) changes += "rename ${task.title} to $name".also { updateTaskTitle(task.id, name) }
                            3 -> if (task != null) changes += "delete ${task.title}".also { deleteTask(task.id) }
                            4 -> if (task != null && task.indent == 0) changes += "top ${task.title}".also { moveToTop(task.id) }
                            5 -> if (task != null) {
                                changes += "indent ${task.title}".takeIf { runCatching { indentTask(task.id) }.isSuccess }.orEmpty()
                            }

                            6 -> if (task != null && task.indent > 0) changes += "unindent ${task.title}".also { unindentTask(task.id) }
                            7 -> if (task != null && task !in taskList.tasks) {
                                changes += "move ${task.title} to ${taskList.title}".also { moveToList(task.id, taskList.id) }
                            }

                            8 -> if (task != null) changes += "move ${task.title} to new $name".also { moveToNewList(task.id, name) }
                            9 -> if (task != null) changes += "toggle ${task.title}".also { toggleTaskCompletionState(task.id) }
                            10 -> changes += "rename list ${taskList.title} to $name".also { renameTaskList(taskList.id, name) }
                            11 -> if (task != null) {
                                val siblings = taskLists.first { task in it.tasks }.tasks
                                val parentTask = siblings.filter { it.indent == 0 }.randomOrNull(random).takeIf { random.nextBoolean() }
                                val previousTask = siblings.randomOrNull(random).takeIf { random.nextBoolean() }
                                changes += "move ${task.title} after ${previousTask?.title} under ${parentTask?.title}"
                                    .takeIf { runCatching { moveTaskAfter(task.id, previousTask?.id, parentTask?.id) }.isSuccess }.orEmpty()
                            }
                        }
                    }
                }
                // changes set aside are sent after next ones, order isn't kept
                fun String.comparable() = if (serverErrorRate == 0.0) this else content()
                val expectedState = localState().comparable()

                fun failRandomly() {
                    if (random.nextDouble() < lostResponseRate) throw IOException("Timeout")
                    if (random.nextDouble() < serverErrorRate) throw tasksApiException(500, "backendError")
                }
                app.beforeRequest = { _, _ -> failRandomly() }
                app.beforeResponse = { _, _ -> failRandomly() }
                for (attempt in 1..200) {
                    if (attempt > 1 && !hasPendingChanges()) break
                    try {
                        repository.sync()
                    } catch (_: IOException) {
                        // listing tasks failed
                    } catch (_: TasksApiException) {
                        // listing tasks failed
                    }
                    clock.advanceBy(10.minutes)
                }
                app.beforeRequest = { _, _ -> }
                app.beforeResponse = { _, _ -> }
                repository.sync()

                assertFalse(hasPendingChanges())
                assertEquals(expectedState, otherDevice.state().comparable(), "remote state, seed $seed: ${changes.filter(String::isNotEmpty)}")
                assertEquals(expectedState, localState().comparable(), "local state, seed $seed: ${changes.filter(String::isNotEmpty)}")
            }
        }
    }

    /** State regardless of the order of siblings. */
    private fun String.content(): String = Regex("""(\S+)\[(.*?)]""").findAll(this).map { match ->
        val (taskListTitle, tasks) = match.destructured
        val families = mutableListOf<MutableList<String>>()
        tasks.split(", ").filter(String::isNotEmpty).forEach { task ->
            if (task.startsWith(">")) families.last() += task else families += mutableListOf(task)
        }
        taskListTitle + families.map { family -> family.take(1) + family.drop(1).sorted() }.sortedBy { it.first() }
    }.sorted().joinToString(" ")
}
