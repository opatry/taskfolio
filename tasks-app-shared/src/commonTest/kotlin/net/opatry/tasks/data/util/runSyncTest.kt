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

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import net.opatry.google.tasks.listAll
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.TasksAppDatabase
import net.opatry.tasks.data.model.TaskDataModel
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

internal val flatTasks: InMemoryGoogleTasks.() -> Unit = {
    seedTaskList("A") {
        task("t1")
        task("t2")
        task("t3")
    }
    seedTaskList("B")
}

internal val tasksWithSubtasks: InMemoryGoogleTasks.() -> Unit = {
    seedTaskList("A") {
        task("p") {
            task("c1")
            task("c2")
        }
        task("x")
    }
    seedTaskList("B") {
        task("b1")
        task("b2")
    }
}

/**
 * Runs [test] with an app already in sync with [account], and another device connected to the same account.
 *
 * States are compared as text, for instance `A[t1, >sub, ✓done] B[]` for 2 task lists:
 * tasks are in display order, completed ones last by title, `>` stands for a subtask (`>>` for a level deeper), `✓` for a completed task.
 *
 * Known bugs: assertions accept a `currently` state, the wrong one obtained today.
 * They fail as soon as the expected state is reached, `currently` must then be removed.
 */
internal fun runSyncTest(
    seed: InMemoryGoogleTasks.() -> Unit,
    test: suspend SyncTestScope.() -> Unit,
) {
    val clock = TickingClock()
    val account = InMemoryGoogleTasks(clock).apply(seed)
    val app = account.connect()
    runDatabaseTest { db ->
        val logger = RecordingLogger()
        val repository = createTaskRepository(db, SingleAccountConnector(app), clock, logger)
        repository.sync()
        SyncTestScope(this, db, clock, logger, repository, app, OtherDevice(account.connect()), account).test()
    }
}

internal class SyncTestScope(
    val testScope: TestScope,
    val database: TasksAppDatabase,
    val clock: TickingClock,
    val logger: RecordingLogger,
    repository: TaskRepository,
    val app: InMemoryGoogleTasks.Connection,
    val otherDevice: OtherDevice,
    val account: InMemoryGoogleTasks,
) {
    var repository: TaskRepository = repository
        private set

    /** Same database, but nothing left in memory. */
    fun restartApp() {
        repository = createTaskRepository(database, SingleAccountConnector(app), clock, logger)
    }

    suspend fun activeAccountId(): Long = checkNotNull(database.getUserDao().getActiveUser()).id

    suspend fun taskListId(title: String): Long =
        repository.getTaskLists().first().first { it.title == title }.id

    suspend fun findTask(title: String): TaskDataModel =
        repository.getTaskLists().first().flatMap { it.tasks }.first { it.title == title }

    suspend fun taskId(title: String): Long = findTask(title).id

    suspend fun createTask(taskListTitle: String, title: String, parentTitle: String? = null): Long =
        repository.createTask(taskListId(taskListTitle), parentTitle?.let { taskId(it) }, title)

    /** Runs [actions] in the app without network. */
    suspend fun offline(actions: suspend TaskRepository.() -> Unit) {
        app.isNetworkAvailable = false
        repository.actions()
        app.isNetworkAvailable = true
    }

    suspend fun localState(): String = repository.getTaskLists().first().joinToString(" ") { taskList ->
        // each task is followed by its subtasks
        fun List<TaskDataModel>.flatten(indent: Int): List<String> {
            val starts = indices.filter { this[it].indent == indent }
            return starts.mapIndexed { index, start -> subList(start, starts.getOrElse(index + 1) { size }) }
                .sortedWith(compareBy({ it.first().isCompleted }, { it.first().title.takeIf { _ -> it.first().isCompleted } }))
                .flatMap { tasks ->
                    val task = tasks.first()
                    listOf(task.title.decorated(level = indent, isCompleted = task.isCompleted)) +
                            tasks.drop(1).flatten(indent + 1)
                }
        }
        taskList.title + taskList.tasks.flatten(0)
    }

    suspend fun assertLocalState(expected: String, currently: String? = null) {
        assertState(expected, currently, localState(), "local")
    }

    /** Syncs until both sides are stable then checks they both are in [expected] state. */
    suspend fun assertStateAfterSync(
        expected: String,
        currently: String? = null,
        currentlyRemote: String? = currently,
    ) {
        repeat(3) { repository.sync() }
        assertState(expected, currently, localState(), "local")
        assertState(expected, currentlyRemote, otherDevice.state(), "remote")
    }
}

internal fun <T> assertState(expected: T, currently: T?, actual: T, name: String) {
    if (currently == null) {
        assertEquals(expected, actual, "Unexpected $name state")
    } else {
        assertNotEquals(expected, actual, "Known bug on $name state is fixed, remove 'currently' parameter")
        assertEquals(currently, actual, "Known bug on $name state changed")
    }
}

private fun String.decorated(level: Int, isCompleted: Boolean) = buildString {
    repeat(level) { append('>') }
    if (isCompleted) append('✓')
    append(this@decorated)
}

/** Google Tasks used from another device, always online. */
internal class OtherDevice(private val connection: InMemoryGoogleTasks.Connection) {
    private val taskListsApi = connection.taskListsApi
    private val tasksApi = connection.tasksApi

    private suspend fun taskListId(title: String) = taskListsApi.listAll().first { it.title == title }.id

    suspend fun taskListRemoteId(title: String): String = taskListId(title)

    private suspend fun findTask(title: String): Pair<String, Task> = taskListsApi.listAll().firstNotNullOf { taskList ->
        tasksApi.listAll(taskList.id, showHidden = true).find { it.title == title }?.let { taskList.id to it }
    }

    suspend fun state(): String = taskListsApi.listAll().map { taskList ->
        val tasks = tasksApi.listAll(taskList.id, showHidden = true)
            .sortedWith(compareBy(Task::isCompleted, { it.title.takeIf { _ -> it.isCompleted } }, Task::position))
            .groupBy(Task::parent)
        fun flatten(parentId: String?, level: Int): List<String> = tasks[parentId].orEmpty().flatMap { task ->
            listOf(task.title.decorated(level, isCompleted = task.isCompleted)) + flatten(task.id, level + 1)
        }
        taskList.title + flatten(parentId = null, level = 0)
    }.joinToString(" ")

    /** Titles of tasks by task list title. */
    suspend fun titles(): Map<String, List<String>> = taskListsApi.listAll().associate { taskList ->
        taskList.title to tasksApi.listAll(taskList.id, showHidden = true).map(Task::title)
    }

    suspend fun renameTaskList(title: String, newTitle: String) {
        val taskList = taskListsApi.get(taskListId(title))
        taskListsApi.update(taskList.id, taskList.copy(title = newTitle))
    }

    suspend fun createTaskList(title: String) {
        taskListsApi.insert(TaskList(title))
    }

    suspend fun deleteTaskList(title: String) = taskListsApi.delete(taskListId(title))

    suspend fun createTask(taskListTitle: String, title: String, parentTitle: String? = null) {
        tasksApi.insert(taskListId(taskListTitle), Task(title), parentTitle?.let { findTask(it).second.id })
    }

    suspend fun renameTask(title: String, newTitle: String) = update(title) { it.copy(title = newTitle) }

    suspend fun setDeadline(title: String, deadline: LocalDate?) = update(title) {
        it.copy(deadline = Task.Deadline(deadline?.run { Task.Deadline.Date(year, month.number, day) }))
    }

    suspend fun deadline(title: String): LocalDate? = findTask(title).second.deadline.date?.run { LocalDate(year, month, day) }

    suspend fun completeTask(title: String) = update(title) { it.copy(status = Task.Status.Completed) }

    suspend fun clearCompletedTasks(taskListTitle: String) = tasksApi.clear(taskListId(taskListTitle))

    suspend fun reopenTask(title: String) = update(title) { it.copy(status = Task.Status.NeedsAction, completedDate = null) }

    suspend fun deleteTask(title: String) {
        val (taskListId, task) = findTask(title)
        tasksApi.delete(taskListId, task.id)
    }

    suspend fun moveTask(
        title: String,
        parentTitle: String? = null,
        previousTitle: String? = null,
        destinationTaskListTitle: String? = null,
    ) {
        val (taskListId, task) = findTask(title)
        tasksApi.move(
            taskListId = taskListId,
            taskId = task.id,
            parentTaskId = parentTitle?.let { findTask(it).second.id },
            previousTaskId = previousTitle?.let { findTask(it).second.id },
            destinationTaskListId = destinationTaskListTitle?.let { taskListId(it) },
        )
    }

    private suspend fun update(title: String, change: (Task) -> Task) {
        val (taskListId, task) = findTask(title)
        tasksApi.update(taskListId, task.id, change(task))
    }
}
