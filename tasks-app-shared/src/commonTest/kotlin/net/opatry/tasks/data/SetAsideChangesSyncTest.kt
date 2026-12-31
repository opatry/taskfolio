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

import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import net.opatry.tasks.data.util.InMemoryGoogleTasks
import net.opatry.tasks.data.util.OtherDevice
import net.opatry.tasks.data.util.createTaskRepository
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.flatTasks
import net.opatry.tasks.data.util.runSyncTest
import net.opatry.tasks.data.util.tasksApiException
import net.opatry.tasks.data.util.tasksWithSubtasks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.hours

/** Changes refused by Google Tasks, or failing again and again, don't prevent others from being synced. */
class SetAsideChangesSyncTest {
    private val tooLongTitle = "x".repeat(1025)

    private suspend fun SyncTestScope.syncSeveralTimes() = repeat(5) { repository.sync() }

    private fun SyncTestScope.failOn(requestName: String, code: Int = 500, reason: String = "backendError") {
        app.beforeRequest = { name, _ -> if (name == requestName) throw tasksApiException(code, reason) }
    }

    @Test
    fun change_failing_again_and_again_does_not_block_other_changes() = runSyncTest(flatTasks) {
        failOn("tasks.update")
        repository.updateTaskTitle(taskId("t1"), "z")
        createTask("B", "n")

        syncSeveralTimes()

        assertEquals("A[t1, t2, t3] B[n]", otherDevice.state())
        assertLocalState("A[z, t2, t3] B[n]")
    }

    @Test
    fun change_failing_for_a_while_ends_up_being_sent() = runSyncTest(flatTasks) {
        failOn("tasks.update")
        repository.updateTaskTitle(taskId("t1"), "z")
        syncSeveralTimes()

        app.beforeRequest = { _, _ -> }
        clock.advanceBy(1.hours)

        assertStateAfterSync("A[z, t2, t3] B[]")
    }

    @Test
    fun change_failing_again_and_again_does_not_block_remote_changes() = runSyncTest(tasksWithSubtasks) {
        failOn("tasks.update")
        repository.updateTaskTitle(taskId("p"), "z")
        otherDevice.createTask("B", "remote")
        otherDevice.renameTask("c1", "remote c1")
        otherDevice.deleteTask("x")

        syncSeveralTimes()

        assertLocalState("A[z, >remote c1, >c2] B[remote, b1, b2]")
    }

    @Test
    fun task_whose_deletion_fails_does_not_come_back() = runSyncTest(tasksWithSubtasks) {
        failOn("tasks.delete")
        repository.deleteTask(taskId("p"))
        otherDevice.renameTask("x", "remote")

        syncSeveralTimes()

        assertLocalState("A[remote] B[b1, b2]")
    }

    @Test
    fun task_whose_move_fails_stays_where_it_was_moved() = runSyncTest(tasksWithSubtasks) {
        failOn("tasks.move")
        repository.moveToList(taskId("p"), taskListId("B"))
        otherDevice.renameTask("x", "remote")

        syncSeveralTimes()

        assertLocalState("A[remote] B[p, >c1, >c2, b1, b2]")
    }

    @Test
    fun subtask_whose_move_fails_is_not_deleted_along_with_its_previous_parent() = runSyncTest(tasksWithSubtasks) {
        failOn("tasks.move")
        repository.unindentTask(taskId("c1"))
        repository.deleteTask(taskId("p"))
        syncSeveralTimes()

        app.beforeRequest = { _, _ -> }
        clock.advanceBy(1.hours)

        assertStateAfterSync("A[c1, x] B[b1, b2]")
    }

    @Test
    fun subtask_changed_while_the_move_of_its_parent_to_another_list_fails_is_changed() = runSyncTest(tasksWithSubtasks) {
        failOn("tasks.move")
        repository.moveToList(taskId("p"), taskListId("B"))
        repository.updateTaskTitle(taskId("c1"), "z")
        syncSeveralTimes()

        app.beforeRequest = { _, _ -> }
        clock.advanceBy(1.hours)

        assertStateAfterSync("A[x] B[p, >z, >c2, b1, b2]")
    }

    @Test
    fun task_list_renamed_several_times_while_failing_gets_the_last_title() = runSyncTest(flatTasks) {
        failOn("tasklists.update")
        repository.renameTaskList(taskListId("B"), "y")
        syncSeveralTimes()
        repository.renameTaskList(taskListId("y"), "z")
        app.beforeRequest = { _, _ -> }
        createTask("z", "n")
        syncSeveralTimes()

        clock.advanceBy(1.hours)

        assertStateAfterSync("A[t1, t2, t3] z[n]")
    }

    @Test
    fun task_list_whose_deletion_fails_does_not_come_back() = runSyncTest(tasksWithSubtasks) {
        failOn("tasklists.delete")
        repository.deleteTaskList(taskListId("B"))
        otherDevice.renameTask("x", "remote")

        syncSeveralTimes()

        assertLocalState("A[p, >c1, >c2, remote]")
    }

    @Test
    fun task_whose_creation_fails_after_being_applied_is_not_duplicated_by_next_syncs() = runSyncTest(flatTasks) {
        val taskListRemoteId = database.getTaskListDao().getById(taskListId("B"))?.remoteId
        app.beforeResponse = { name, _ -> if (name == "tasks.insert") throw tasksApiException(500, "backendError") }
        // looking for the created task fails too
        var failures = 0
        app.beforeRequest = { name, taskListId ->
            if (name == "tasks.list" && taskListId == taskListRemoteId && failures++ < 2) throw tasksApiException(500, "backendError")
        }
        createTask("B", "n")

        syncSeveralTimes()

        assertLocalState("A[t1, t2, t3] B[n]")
        clock.advanceBy(1.hours)
        assertStateAfterSync("A[t1, t2, t3] B[n]")
        assertFalse(database.getPendingChangeDao().hasAny())
    }

    @Test
    fun refused_edit_is_kept_locally() = runSyncTest(flatTasks) {
        repository.updateTask(taskId("t1"), tooLongTitle, "notes", null)
        otherDevice.renameTask("t2", "remote")

        syncSeveralTimes()

        assertLocalState("A[$tooLongTitle, remote, t3] B[]")
    }

    @Test
    fun refused_edit_is_sent_once_fixed() = runSyncTest(flatTasks) {
        repository.updateTask(taskId("t1"), tooLongTitle, "notes", null)
        syncSeveralTimes()

        repository.updateTaskTitle(taskId(tooLongTitle), "z")

        assertStateAfterSync("A[z, t2, t3] B[]")
        assertEquals("notes", findTask("z").notes)
    }

    @Test
    fun refused_creation_is_sent_once_fixed_with_its_subtasks() = runSyncTest(flatTasks) {
        val taskId = repository.createTask(taskListId("B"), title = tooLongTitle)
        repository.createTask(taskListId("B"), taskId, "c")
        syncSeveralTimes()
        assertEquals("A[t1, t2, t3] B[]", otherDevice.state())

        repository.updateTaskTitle(taskId, "p")

        assertStateAfterSync("A[t1, t2, t3] B[p, >c]")
    }

    @Test
    fun refused_task_list_creation_is_sent_once_fixed_with_its_tasks() = runSyncTest(flatTasks) {
        val taskListId = repository.createTaskList(tooLongTitle)
        repository.createTask(taskListId, title = "n")
        syncSeveralTimes()
        assertEquals("A[t1, t2, t3] B[]", otherDevice.state())

        repository.renameTaskList(taskListId, "N")

        assertStateAfterSync("A[t1, t2, t3] B[] N[n]")
    }

    @Test
    fun refused_creation_can_be_deleted() = runSyncTest(flatTasks) {
        val taskId = repository.createTask(taskListId("B"), title = tooLongTitle)
        syncSeveralTimes()

        repository.deleteTask(taskId)

        assertStateAfterSync("A[t1, t2, t3] B[]")
        assertFalse(database.getPendingChangeDao().hasAny())
    }

    @Test
    fun refused_creation_moved_to_another_list_does_not_block_other_changes() = runSyncTest(tasksWithSubtasks) {
        val taskId = repository.createTask(taskListId("A"), title = tooLongTitle)
        repository.moveToList(taskId, taskListId("B"))
        repository.toggleTaskCompletionState(taskId("p"))
        repository.deleteTask(taskId("b1"))
        repository.updateTaskTitle(taskId("b2"), "z")

        syncSeveralTimes()

        assertEquals("A[x, ✓p, >✓c1, >✓c2] B[z]", otherDevice.state())
    }

    @Test
    fun refused_completion_is_undone() = runSyncTest(flatTasks) {
        failOn("tasks.update", 400, "invalid")

        repository.toggleTaskCompletionState(taskId("t1"))

        assertStateAfterSync("A[t1, t2, t3] B[]")
    }

    @Test
    fun refused_deletion_of_the_default_list_is_undone() = runSyncTest(flatTasks) {
        repository.deleteTaskList(taskListId("A"))

        repository.sync()

        assertLocalState("B[] A[t1, t2, t3]")
        assertEquals("A[t1, t2, t3] B[]", otherDevice.state())
    }

    @Test
    fun user_is_told_once_about_a_refused_change() = runSyncTest(flatTasks) {
        assertEquals(
            listOf(SyncIssue.ChangeRejected),
            issuesDuring {
                repository.updateTaskTitle(taskId("t1"), tooLongTitle)
                syncSeveralTimes()
            }
        )
    }

    @Test
    fun user_is_told_once_about_changes_failing_again_and_again() = runSyncTest(flatTasks) {
        failOn("tasks.update")

        assertEquals(
            listOf(SyncIssue.ChangeDelayed),
            issuesDuring {
                repository.updateTaskTitle(taskId("t1"), "z")
                repository.updateTaskTitle(taskId("t2"), "y")
                repeat(3) { syncSeveralTimes() }
            }
        )
    }

    @Test
    fun user_is_not_told_about_network_errors_nor_remote_deletions() = runSyncTest(flatTasks) {
        otherDevice.deleteTask("t1")

        assertEquals(
            emptyList(),
            issuesDuring {
                offline { updateTaskTitle(taskId("t1"), "z") }
                syncSeveralTimes()
            }
        )
    }

    @Test
    fun discarded_changes_are_never_sent() = runSyncTest(tasksWithSubtasks) {
        offline {
            val taskListId = createTaskList("N")
            createTask(taskListId, title = "n")
            createTask(taskListId("A"), taskId("p"), "c")
            updateTaskTitle(taskId("x"), "z")
            deleteTask(taskId("b1"))
        }
        assertTrue(repository.hasUnsentChanges.first())

        repository.changeAccount { true }

        assertFalse(repository.hasUnsentChanges.first())
        assertStateAfterSync("A[p, >c1, >c2, x] B[b1, b2]")
    }

    private suspend fun SyncTestScope.issuesDuring(actions: suspend () -> Unit): List<SyncIssue> {
        val issues = mutableListOf<SyncIssue>()
        val collection = testScope.launch(Dispatchers.Unconfined) { repository.syncIssues.toList(issues) }
        actions()
        collection.cancel()
        return issues
    }

    @Test
    fun account_isnt_changed_in_the_middle_of_an_exchange() = runSyncTest(flatTasks) {
        val events = mutableListOf<String>()
        app.beforeRequest = { _, _ ->
            events += "request"
            yield()
        }

        val sync = testScope.launch { repository.sync() }
        testScope.launch {
            repository.changeAccount {
                events += "account changed"
                false
            }
        }.join()
        sync.join()

        // all requests of the sync are done with the same account
        assertEquals("account changed", events.last())
        assertTrue(events.size > 1)
    }

    @Test
    fun changes_made_while_signed_out_go_to_the_next_account_except_the_ones_about_previous_account_tasks() = runSyncTest(flatTasks) {
        repository.changeAccount { true }
        app.beforeRequest = { _, _ -> throw tasksApiException(401, "required") }
        repository.updateTaskTitle(taskId("t1"), "edited")
        repository.toggleTaskCompletionState(taskId("t2"))
        createTask("A", "new task")
        repository.createTask(repository.createTaskList("new list"), title = "other new task")

        val nextAccount = InMemoryGoogleTasks(clock, idPrefix = "next-").apply { seedTaskList("Default") { task("d") } }
        val nextRepository = createTaskRepository(database, nextAccount.connect(), clock)
        repeat(3) { nextRepository.sync() }

        assertEquals("Default[new task, d] new list[other new task]", OtherDevice(nextAccount.connect()).state())
        assertEquals(listOf("Default", "new list"), nextRepository.getTaskLists().first().map { it.title }.sorted())
        assertEquals("A[t1, t2, t3] B[]", otherDevice.state())
        assertFalse(nextRepository.hasUnsentChanges.first())
    }
}
