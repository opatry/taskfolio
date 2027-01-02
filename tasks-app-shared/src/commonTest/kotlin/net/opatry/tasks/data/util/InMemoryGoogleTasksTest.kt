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

package net.opatry.tasks.data.util

import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import net.opatry.google.tasks.TasksApi
import net.opatry.google.tasks.TasksApiException
import net.opatry.google.tasks.listAll
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Ensures the fake backend honors the Google Tasks behavior described in `sync_checklist.md`. */
class InMemoryGoogleTasksTest {
    private val connection = InMemoryGoogleTasks(TickingClock())
        .seedTaskList("A") {
            task("parent") {
                task("child1") { task("grandchild") }
                task("child2")
            }
            task("other")
        }
        .seedTaskList("B") { task("b") }
        .connect()

    private val api = connection.tasksApi

    private suspend fun taskListId(title: String) = connection.taskListsApi.listAll().first { it.title == title }.id

    private suspend fun tasks(taskListTitle: String, showDeleted: Boolean = false) =
        api.listAll(taskListId(taskListTitle), showHidden = true, showDeleted = showDeleted)

    private suspend fun task(title: String, taskListTitle: String = "A") =
        tasks(taskListTitle, showDeleted = true).first { it.title == title }

    private suspend fun taskListDate(title: String) = connection.taskListsApi.get(taskListId(title)).updatedDate

    private suspend fun TasksApi.complete(title: String): Task =
        update(taskListId("A"), task(title).id, task(title).copy(status = Task.Status.Completed))

    private suspend fun TasksApi.reopen(title: String): Task =
        update(taskListId("A"), task(title).id, task(title).copy(status = Task.Status.NeedsAction, completedDate = null))

    private suspend fun assertApiError(code: Int, block: suspend () -> Unit) {
        assertEquals(code, assertFailsWith<TasksApiException> { block() }.errorResponse.error.code)
    }

    private fun Int.asPosition() = toString().padStart(20, '0')

    @Test
    fun connections_share_the_same_account() = runTest {
        val account = InMemoryGoogleTasks()
        val taskList = account.connect().taskListsApi.insert(TaskList("list"))
        account.connect().tasksApi.insert(taskList.id, Task("task"))

        assertEquals("task", account.connect().tasksApi.listAll(taskList.id).single().title)
    }

    @Test
    fun insert_puts_task_first_or_after_previous_task() = runTest {
        val listId = taskListId("A")
        val first = api.insert(listId, Task("first"))
        val second = api.insert(listId, Task("second"), previousTaskId = first.id)

        assertEquals(0.asPosition(), first.position)
        assertEquals(1.asPosition(), second.position)
        assertEquals(2.asPosition(), task("parent").position)
        assertEquals(0.asPosition(), task("child1").position, "subtasks have their own positions")
    }

    @Test
    fun insert_under_or_after_an_invalid_task_is_rejected() = runTest {
        val listId = taskListId("A")
        val childId = task("child1").id
        val otherListTaskId = task("b", "B").id

        assertApiError(400) { api.insert(listId, Task("x"), parentTaskId = "unknown") }
        assertApiError(404) { api.insert(listId, Task("x"), parentTaskId = otherListTaskId) }
        assertApiError(404) { api.insert(listId, Task("x"), previousTaskId = otherListTaskId) }
        assertApiError(400) { api.insert(listId, Task("x"), previousTaskId = childId) }
        assertApiError(400) { api.insert("unknown", Task("x")) }
    }

    @Test
    fun update_ignores_read_only_fields_and_drops_due_time() = runTest {
        val child = task("child2")

        val updated = api.update(
            taskListId("A"),
            child.id,
            Task("edited", notes = "notes", dueDate = Instant.parse("2026-03-04T15:16:17Z")).copy(position = "42"),
        )

        assertEquals("edited", updated.title)
        assertEquals("notes", updated.notes)
        assertEquals(Instant.parse("2026-03-04T00:00:00Z"), updated.dueDate)
        assertEquals(child.id, updated.id)
        assertEquals(child.parent, updated.parent)
        assertEquals(child.position, updated.position)
        assertNotEquals(child.etag, updated.etag)
    }

    @Test
    fun update_clears_omitted_fields() = runTest {
        val listId = taskListId("A")
        val id = task("other").id
        api.update(listId, id, Task("other", notes = "notes", dueDate = Instant.parse("2026-03-04T00:00:00Z")))

        val updated = api.update(listId, id, Task("other"))

        assertNull(updated.notes)
        assertNull(updated.dueDate)
    }

    @Test
    fun update_of_an_unknown_task_is_rejected() = runTest {
        assertApiError(400) { api.update(taskListId("A"), "unknown", Task("x")) }
    }

    @Test
    fun edit_changes_task_date_but_not_list_date() = runTest {
        val initialTask = task("other")
        val initialListDate = taskListDate("A")

        api.update(taskListId("A"), initialTask.id, Task("edited"))

        assertTrue(task("edited").updatedDate > initialTask.updatedDate)
        assertEquals(initialListDate, taskListDate("A"))
    }

    @Test
    fun reorder_changes_list_date_but_not_task_dates() = runTest {
        val initialDates = tasks("A").associate { it.id to it.updatedDate }
        val initialListDate = taskListDate("A")

        api.move(taskListId("A"), task("other").id)

        assertEquals(initialDates, tasks("A").associate { it.id to it.updatedDate })
        assertTrue(taskListDate("A") > initialListDate)
        assertEquals(0.asPosition(), task("other").position)
        assertEquals(1.asPosition(), task("parent").position)
    }

    @Test
    fun move_down_puts_task_right_after_previous_task() = runTest {
        val listId = taskListId("B")
        val y = api.insert(listId, Task("y"))
        val x = api.insert(listId, Task("x"))

        api.move(listId, x.id, previousTaskId = y.id)

        assertContentEquals(listOf("y", "x", "b"), tasks("B").sortedBy(Task::position).map(Task::title))
    }

    @Test
    fun move_to_another_list_carries_descendants_with_same_ids_and_no_tombstone() = runTest {
        val initialTasks = tasks("A").associateBy(Task::title)
        val initialListDates = listOf(taskListDate("A"), taskListDate("B"))

        api.move(taskListId("A"), initialTasks.getValue("parent").id, destinationTaskListId = taskListId("B"))

        assertContentEquals(listOf("other"), tasks("A", showDeleted = true).map(Task::title))
        listOf("parent", "child1", "child2", "grandchild").forEach { title ->
            val initialTask = initialTasks.getValue(title)
            val movedTask = task(title, "B")
            assertEquals(initialTask.id, movedTask.id)
            assertEquals(initialTask.parent, movedTask.parent)
            assertTrue(movedTask.updatedDate > initialTask.updatedDate)
        }
        assertEquals(0.asPosition(), task("parent", "B").position)
        assertTrue(taskListDate("A") > initialListDates[0])
        assertTrue(taskListDate("B") > initialListDates[1])
    }

    @Test
    fun subtask_moved_alone_to_another_list_becomes_top_level() = runTest {
        api.move(taskListId("A"), task("child2").id, destinationTaskListId = taskListId("B"))

        assertNull(task("child2", "B").parent)
    }

    @Test
    fun move_under_an_invalid_task_is_rejected() = runTest {
        val listId = taskListId("A")
        val parentId = task("parent").id

        assertApiError(400) { api.move(listId, parentId, parentTaskId = parentId) }
        assertApiError(400) { api.move(listId, parentId, parentTaskId = task("child1").id) }
        assertApiError(400) { api.move(listId, parentId, parentTaskId = "unknown") }
        assertApiError(400) { api.move(listId, "unknown") }
    }

    @Test
    fun delete_applies_to_descendants() = runTest {
        api.delete(taskListId("A"), task("parent").id)

        assertContentEquals(listOf("other"), tasks("A").map(Task::title))
        assertEquals(0.asPosition(), task("other").position)
        assertTrue(listOf("parent", "child1", "child2", "grandchild").all { task(it).isDeleted })
    }

    @Test
    fun delete_twice_succeeds() = runTest {
        val listId = taskListId("A")
        val id = task("other").id

        api.delete(listId, id)
        api.delete(listId, id)

        assertTrue(api.get(listId, id).isDeleted)
        assertApiError(400) { api.delete(listId, "unknown") }
    }

    @Test
    fun deleted_task_cant_be_moved_nor_used_as_previous_task() = runTest {
        val listId = taskListId("A")
        val id = task("other").id
        api.delete(listId, id)

        assertApiError(404) { api.move(listId, id) }
        assertApiError(404) { api.move(listId, task("parent").id, previousTaskId = id) }
    }

    @Test
    fun update_restores_a_deleted_task() = runTest {
        val listId = taskListId("A")
        val id = task("other").id
        api.delete(listId, id)

        assertTrue(api.update(listId, id, Task("still deleted").copy(isDeleted = true)).isDeleted)

        val restored = api.update(listId, id, Task("restored"))
        assertFalse(restored.isDeleted)
        assertEquals(0.asPosition(), restored.position)
    }

    @Test
    fun restored_task_does_not_restore_its_subtasks() = runTest {
        val listId = taskListId("A")
        api.delete(listId, task("parent").id)

        api.update(listId, task("parent").id, Task("parent"))
        assertContentEquals(listOf("parent", "other"), tasks("A").map(Task::title))

        api.update(listId, task("child2").id, Task("child2"))
        assertEquals(task("parent").id, task("child2").parent)
    }

    @Test
    fun subtask_restored_while_its_parent_is_deleted_becomes_top_level() = runTest {
        val listId = taskListId("A")
        api.delete(listId, task("parent").id)

        val restored = api.update(listId, task("child1").id, Task("child1"))

        assertNull(restored.parent)
        assertEquals(0.asPosition(), restored.position)
    }

    @Test
    fun complete_applies_to_descendants() = runTest {
        api.complete("parent")

        assertContentEquals(listOf("other"), tasks("A").filterNot(Task::isCompleted).map(Task::title))
    }

    @Test
    fun completed_task_stays_in_place_and_hidden_cant_be_written() = runTest {
        val completed = api.update(taskListId("A"), task("parent").id, task("parent").copy(status = Task.Status.Completed, isHidden = true))

        assertFalse(completed.isHidden)
        assertEquals(0.asPosition(), completed.position)
        assertEquals(1.asPosition(), task("other").position)
    }

    @Test
    fun reopen_does_not_move_tasks_and_leaves_subtasks_completed() = runTest {
        api.insert(taskListId("A"), Task("first"))
        api.complete("parent")

        api.reopen("parent")

        assertEquals(1.asPosition(), task("parent").position)
        assertTrue(task("child1").isCompleted)
        assertTrue(task("child2").isCompleted)
    }

    @Test
    fun subtask_reopened_under_a_completed_parent_stays_under_it() = runTest {
        api.complete("parent")

        api.reopen("child2")
        api.reopen("grandchild")

        assertEquals(task("parent").id, task("child2").parent)
        assertEquals(1.asPosition(), task("child2").position)
        assertEquals(task("child1").id, task("grandchild").parent)
        assertTrue(task("parent").isCompleted)
    }

    @Test
    fun task_inserted_or_moved_under_a_completed_task_is_completed() = runTest {
        api.complete("other")

        assertTrue(api.insert(taskListId("A"), Task("x"), parentTaskId = task("other").id).isCompleted)
        assertTrue(api.move(taskListId("A"), task("child2").id, parentTaskId = task("other").id).isCompleted)
    }

    @Test
    fun hidden_task_reopened_is_first() = runTest {
        api.complete("other")
        api.clear(taskListId("A"))

        val reopened = api.reopen("other")

        assertEquals(0.asPosition(), reopened.position)
        assertFalse(reopened.isHidden)
    }

    @Test
    fun hidden_subtask_reopened_under_a_completed_parent_becomes_top_level_for_good() = runTest {
        api.complete("parent")
        api.clear(taskListId("A"))

        api.reopen("child2")
        assertNull(task("child2").parent)
        assertEquals(0.asPosition(), task("child2").position)

        api.reopen("parent")
        assertNull(task("child2").parent)
    }

    @Test
    fun clear_hides_completed_tasks() = runTest {
        val listId = taskListId("A")
        api.complete("other")
        assertFalse(task("other").isHidden)

        api.clear(listId)

        assertTrue(task("other").isHidden)
        assertTrue(task("other").position.startsWith("0999"), "hidden tasks are sorted by completion date, last")
        assertFalse("other" in api.listAll(listId).map(Task::title))
    }

    @Test
    fun update_is_refused_when_the_task_changed_since_the_expected_etag() = runTest {
        val listId = taskListId("A")
        val initialTask = task("other")
        val editedTask = api.update(listId, initialTask.id, initialTask.copy(title = "edited"), ifMatch = initialTask.etag)

        assertApiError(412) { api.update(listId, initialTask.id, initialTask.copy(title = "refused"), ifMatch = initialTask.etag) }
        assertEquals("edited", api.get(listId, initialTask.id).title)

        api.insert(listId, Task("first"))
        assertApiError(412) { api.update(listId, initialTask.id, editedTask.copy(title = "refused"), ifMatch = editedTask.etag) }
    }

    @Test
    fun list_filters_by_update_date() = runTest {
        api.update(taskListId("A"), task("other").id, Task("edited"))

        val updatedTasks = api.listAll(taskListId("A"), updatedMin = task("edited").updatedDate)

        assertContentEquals(listOf("edited"), updatedTasks.map(Task::title))
    }

    @Test
    fun list_is_paginated() = runTest {
        val listId = taskListId("B")
        repeat(249) { api.insert(listId, Task("task$it")) }

        val firstPage = api.list(listId, maxResults = 1_000)
        assertEquals(100, firstPage.items.size)
        assertEquals(20, api.list(listId).items.size)
        assertEquals(250, api.listAll(listId).distinctBy(Task::id).size)
    }

    @Test
    fun default_list_can_not_be_deleted() = runTest {
        assertEquals("A", connection.taskListsApi.default().title)
        assertApiError(400) { connection.taskListsApi.delete(taskListId("A")) }

        val deletedListId = taskListId("B")
        connection.taskListsApi.delete(deletedListId)
        assertContentEquals(listOf("A"), connection.taskListsApi.listAll().map { it.title })
        assertApiError(404) { connection.taskListsApi.delete(deletedListId) }
        assertApiError(400) { connection.taskListsApi.delete("unknown") }
    }

    @Test
    fun network_issues_can_happen_before_or_after_the_request_is_applied() = runTest {
        val listId = taskListId("B")

        connection.isNetworkAvailable = false
        assertFailsWith<IOException> { api.insert(listId, Task("offline")) }
        connection.isNetworkAvailable = true

        connection.beforeRequest = { name, _ -> if (name == "tasks.insert") throw tasksApiException(503, "backendError") }
        assertApiError(503) { api.insert(listId, Task("refused")) }
        connection.beforeRequest = { _, _ -> }

        connection.beforeResponse = { name, _ -> if (name == "tasks.insert") throw IOException("Timeout") }
        assertFailsWith<IOException> { api.insert(listId, Task("lost response")) }
        connection.beforeResponse = { _, _ -> }

        assertContentEquals(listOf("lost response", "b"), tasks("B").map(Task::title))
    }
}
