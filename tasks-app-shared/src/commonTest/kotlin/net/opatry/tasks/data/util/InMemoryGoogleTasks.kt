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

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import net.opatry.google.tasks.TaskListsApi
import net.opatry.google.tasks.TasksApi
import net.opatry.google.tasks.TasksApiException
import net.opatry.google.tasks.model.ErrorResponse
import net.opatry.google.tasks.model.ResourceListResponse
import net.opatry.google.tasks.model.ResourceType
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import net.opatry.tasks.DoneTaskPosition
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * In-memory Google Tasks account, shared by any number of [Connection]s (the app under test, "another device"…).
 *
 * Rules come from the Google Tasks API reference or were observed on the REST API with `tools/check_google_tasks_api.py`:
 * - deleting, completing or moving a task to another list applies to all its descendants,
 * - a completed task stays in place, only [TasksApi.clear] hides it, the `hidden` field sent by clients is ignored,
 * - reopening a task leaves its subtasks completed, and doesn't move it unless it was hidden,
 * - a hidden task is put first when reopened, at top level if its parent is completed or is itself a subtask,
 * - a task inserted or moved under a completed task is completed,
 * - reordering changes the update date of the list, not of the tasks; editing a task does the opposite,
 * - the ETag of a task changes along with its content or its position, an update expecting another one is refused with a 412,
 * - deleting a deleted task succeeds, but it can't be moved,
 * - updating a deleted task restores it unless `deleted` is sent: it's put first, at top level if its parent is deleted,
 *   and its subtasks stay deleted,
 * - `parent`, `position` and `updated` can't be written, the time part of `due` is dropped,
 * - an id which was never valid is rejected with a 400, the one of a missing task (deleted, hidden, in another list) with a 404,
 * - tasks can be nested deeper than one level,
 * - the default task list (the first one seeded) can't be deleted,
 * - titles are limited to 1024 characters.
 *
 * Assumption, not verified on the real API: subtasks of a task moved under a completed task are completed too.
 */
class InMemoryGoogleTasks(
    private val clock: Clock = Clock.System,
    /** Makes ids different from the ones of another account. */
    private val idPrefix: String = "",
) {
    private class StoredTaskList(var info: TaskList) {
        /** Siblings are in display order, deleted tasks included. */
        val tasks = mutableListOf<Task>()
    }

    private val mutex = Mutex()
    private val storage = linkedMapOf<String, StoredTaskList>()
    private var defaultTaskListId: String? = null
    private var revision = 0

    /** The API doesn't tell which tasks are recurring, it only refuses their deadline. */
    private val recurringTaskIds = mutableSetOf<String>()

    /** As done from Google Tasks or Google Calendar, the API can't. */
    fun makeRecurring(title: String) {
        recurringTaskIds += storage.values.flatMap { it.tasks }.first { it.title == title }.id
    }

    /** Ids of all the tasks and task lists ever created. */
    private val knownIds = mutableSetOf<String>()

    /** Adds a task list before the test starts. The first one is the default task list. */
    fun seedTaskList(title: String, tasks: TaskSeed.() -> Unit = {}): InMemoryGoogleTasks {
        val isDefault = defaultTaskListId == null
        val taskList = createTaskList(title, isDefault)
        if (isDefault) {
            defaultTaskListId = taskList.id
        }
        TaskSeed(taskList.id, parentId = null).tasks()
        return this
    }

    inner class TaskSeed internal constructor(private val taskListId: String, private val parentId: String?) {
        /** @param isCompleted completed and hidden */
        fun task(title: String, isCompleted: Boolean = false, subtasks: TaskSeed.() -> Unit = {}) {
            val tasks = storage.getValue(taskListId).tasks
            val task = newTask(Task(title = title), parentId).let {
                if (isCompleted) it.completed(clock.now()).copy(isHidden = true) else it
            }
            tasks += task
            TaskSeed(taskListId, task.id).subtasks()
        }
    }

    /** Opens a new, independent, access to the account. */
    fun connect() = Connection()

    inner class Connection internal constructor() {
        var isNetworkAvailable = true

        /** Called before a request reaches the backend: suspend to delay it, throw to make it fail. */
        var beforeRequest: suspend (name: String, taskListId: String?) -> Unit = { _, _ -> }

        /** Called once the backend applied a request: suspend to delay the response, throw to lose it. */
        var beforeResponse: suspend (name: String, taskListId: String?) -> Unit = { _, _ -> }

        /** Order in which tasks are listed, the API doesn't guarantee any. */
        var listingOrder: (List<Task>) -> List<Task> = { it }

        private val _requests = mutableListOf<String>()

        /** Names of requests sent so far, such as `tasks.insert` or `tasklists.list`. */
        val requests: List<String>
            get() = _requests.toList()

        val taskListsApi: TaskListsApi = ConnectedTaskListsApi(this)
        val tasksApi: TasksApi = ConnectedTasksApi(this)

        internal suspend fun <R> request(name: String, taskListId: String? = null, logic: () -> R): R {
            if (!isNetworkAvailable) throw IOException("Network unavailable")
            mutex.withLock { _requests += name }
            beforeRequest(name, taskListId)
            val result = mutex.withLock { logic() }
            beforeResponse(name, taskListId)
            return result
        }
    }

    // region Storage

    private fun nextRevision() = ++revision

    private fun findTaskList(taskListId: String): StoredTaskList {
        val id = if (taskListId == "@default") defaultTaskListId else taskListId
        return storage[id] ?: throw missingResourceException(taskListId)
    }

    private fun StoredTaskList.findTask(taskId: String): Task =
        tasks.find { it.id == taskId } ?: throw missingResourceException(taskId)

    private fun missingResourceException(id: String) = if (id in knownIds) {
        tasksApiException(404, "notFound", "Not Found")
    } else {
        tasksApiException(400, "invalid", "Invalid ID")
    }

    private fun checkTitle(title: String) {
        if (title.length > 1024) {
            throw tasksApiException(400, "invalid", "Title is too long")
        }
    }

    private fun StoredTaskList.touch() {
        info = info.copy(updatedDate = clock.now(), etag = "etag-${nextRevision()}")
    }

    private fun StoredTaskList.replace(task: Task): Task {
        tasks[tasks.indexOfFirst { it.id == task.id }] = task
        return task
    }

    private fun StoredTaskList.descendantsOf(taskId: String): List<Task> =
        tasks.filter { it.parent == taskId }.flatMap { listOf(it) + descendantsOf(it.id) }

    private fun StoredTaskList.insertAfter(previousTaskId: String?, task: Task) {
        tasks.add(tasks.indexOfFirst { it.id == previousTaskId } + 1, task)
    }

    private fun StoredTaskList.checkDestination(parentTaskId: String?, previousTaskId: String?) {
        fun findVisible(taskId: String) = tasks.find { it.id == taskId && !it.isDeleted && !it.isHidden }
            ?: throw missingResourceException(taskId)

        parentTaskId?.let(::findVisible)
        if (previousTaskId != null && findVisible(previousTaskId).parent != parentTaskId) {
            throw tasksApiException(400, "invalid", "Task ($previousTaskId) isn't a sibling")
        }
    }

    /** Tasks as exposed by the API, with their position among siblings. */
    private fun StoredTaskList.positionedTasks(): List<Task> {
        val nextIndexes = mutableMapOf<String?, Int>()
        return tasks.map { task ->
            val completedDate = task.completedDate
            when {
                task.isDeleted -> task
                task.isHidden && completedDate != null -> task.copy(
                    position = DoneTaskPosition.fromCompletionDate(completedDate).value,
                )

                else -> {
                    val index = nextIndexes[task.parent] ?: 0
                    nextIndexes[task.parent] = index + 1
                    task.copy(
                        position = index.toString().padStart(20, '0'),
                        etag = "${task.etag}-${task.parent}-$index",
                    )
                }
            }
        }
    }

    private fun StoredTaskList.positioned(taskId: String): Task = positionedTasks().first { it.id == taskId }

    private fun createTaskList(title: String, isDefault: Boolean = false): TaskList {
        checkTitle(title)
        val id = nextRevision()
        val taskList = TaskList(
            // TaskRepository relies on id length to find the default task list
            id = if (isDefault) "${idPrefix}default-$id".padEnd(32, '-') else "${idPrefix}list-$id".padEnd(22, '-'),
            etag = "etag-$id",
            title = title,
            updatedDate = clock.now(),
        )
        storage[taskList.id] = StoredTaskList(taskList)
        knownIds += taskList.id
        return taskList
    }

    private fun newTask(task: Task, parentTaskId: String?): Task {
        val id = nextRevision()
        val now = clock.now()
        val newTask = Task(
            id = "${idPrefix}task-$id".also(knownIds::add),
            etag = "etag-$id",
            title = task.title,
            notes = task.notes,
            dueDate = task.dueDate?.startOfDay(),
            deadline = task.deadline,
            updatedDate = now,
            parent = parentTaskId,
        )
        return if (task.status == Task.Status.Completed) newTask.completed(task.completedDate ?: now) else newTask
    }

    private fun Task.touched() = copy(updatedDate = clock.now(), etag = "etag-${nextRevision()}")

    private fun Task.completed(date: Instant) = copy(status = Task.Status.Completed, completedDate = date)

    // endregion

    // region Operations

    private fun insertTask(taskListId: String, task: Task, parentTaskId: String?, previousTaskId: String?): Task {
        checkTitle(task.title)
        val taskList = findTaskList(taskListId)
        taskList.checkDestination(parentTaskId, previousTaskId)
        val isParentCompleted = parentTaskId != null && taskList.findTask(parentTaskId).isCompleted
        val newTask = newTask(task, parentTaskId).let {
            if (isParentCompleted && !it.isCompleted) it.completed(clock.now()) else it
        }
        taskList.insertAfter(previousTaskId, newTask)
        taskList.touch()
        return taskList.positioned(newTask.id)
    }

    private fun StoredTaskList.restore(task: Task): Task {
        val restoredTask = task.copy(
            isDeleted = false,
            parent = task.parent?.takeUnless { findTask(it).isDeleted },
        )
        tasks.remove(task)
        insertAfter(previousTaskId = null, restoredTask)
        touch()
        return restoredTask
    }

    private fun updateTask(taskListId: String, taskId: String, task: Task, ifMatch: String? = null): Task {
        checkTitle(task.title)
        val taskList = findTaskList(taskListId)
        val currentTask = taskList.findTask(taskId)
        if (ifMatch != null && ifMatch != taskList.positioned(taskId).etag) {
            throw tasksApiException(412, "conditionNotMet", "Precondition Failed")
        }
        if (taskId in recurringTaskIds && task.deadline.date != null) {
            throw tasksApiException(400, "invalid", "Deadline isn't allowed on a recurring task")
        }
        val initialTask = currentTask.let {
            if (it.isDeleted && !task.isDeleted) taskList.restore(it) else it
        }
        val editedTask = initialTask.copy(
            title = task.title,
            notes = task.notes,
            dueDate = task.dueDate?.startOfDay(),
            deadline = task.deadline,
            isDeleted = task.isDeleted,
        ).touched()

        val isCompleted = task.status == Task.Status.Completed
        when {
            isCompleted -> {
                val completionDate = task.completedDate ?: initialTask.completedDate ?: clock.now()
                taskList.replace(editedTask.completed(completionDate))
                if (!initialTask.isCompleted) {
                    taskList.descendantsOf(taskId)
                        .filterNot { it.isCompleted || it.isDeleted }
                        .forEach { taskList.replace(it.completed(completionDate).touched()) }
                    taskList.touch()
                }
            }

            initialTask.isCompleted && !initialTask.isHidden -> {
                taskList.replace(editedTask.copy(status = Task.Status.NeedsAction, completedDate = null))
                taskList.touch()
            }

            initialTask.isCompleted -> {
                val parent = taskList.tasks.find { it.id == initialTask.parent }
                val canJoinParent = parent != null && !parent.isDeleted && !parent.isCompleted && parent.parent == null
                taskList.tasks.removeAll { it.id == taskId }
                taskList.insertAfter(
                    previousTaskId = null,
                    editedTask.copy(
                        status = Task.Status.NeedsAction,
                        completedDate = null,
                        isHidden = false,
                        parent = parent?.id?.takeIf { canJoinParent },
                    ),
                )
                taskList.touch()
            }

            else -> taskList.replace(editedTask)
        }
        return taskList.positioned(taskId)
    }

    private fun deleteTask(taskListId: String, taskId: String) {
        val taskList = findTaskList(taskListId)
        (listOf(taskList.findTask(taskId)) + taskList.descendantsOf(taskId)).forEach {
            taskList.replace(it.copy(isDeleted = true).touched())
        }
        taskList.touch()
    }

    private fun moveTask(
        taskListId: String,
        taskId: String,
        parentTaskId: String?,
        previousTaskId: String?,
        destinationTaskListId: String?,
    ): Task {
        val source = findTaskList(taskListId)
        val destination = destinationTaskListId?.let(::findTaskList) ?: source
        val task = source.findTask(taskId)
        if (task.isDeleted) {
            throw missingResourceException(taskId)
        }
        destination.checkDestination(parentTaskId, previousTaskId)
        if (task.isCompleted && task.isHidden && (parentTaskId != null || previousTaskId != null)) {
            throw tasksApiException(400, "invalid", "Hidden task ($taskId) can only be moved first at top level")
        }
        if (taskId == parentTaskId || taskId == previousTaskId || source.descendantsOf(taskId).any { it.id == parentTaskId }) {
            throw tasksApiException(400, "invalid", "Task ($taskId) can't be moved relatively to itself")
        }

        val movedTask = task.copy(parent = parentTaskId)
        if (source === destination) {
            source.tasks.remove(task)
            source.insertAfter(previousTaskId, movedTask)
        } else {
            val descendants = source.descendantsOf(taskId).filterNot(Task::isDeleted)
            source.tasks.removeAll(descendants + task)
            destination.insertAfter(previousTaskId, movedTask.touched())
            destination.tasks += descendants.map { it.touched() }
            destination.touch()
        }
        if (parentTaskId != null && destination.findTask(parentTaskId).isCompleted) {
            (listOf(destination.findTask(taskId)) + destination.descendantsOf(taskId))
                .filterNot { it.isCompleted || it.isDeleted }
                .forEach { destination.replace(it.completed(clock.now()).touched()) }
        }
        source.touch()
        return destination.positioned(taskId)
    }

    private fun clearTasks(taskListId: String) {
        val taskList = findTaskList(taskListId)
        taskList.tasks
            .filter { it.isCompleted && !it.isHidden && !it.isDeleted }
            .forEach { taskList.replace(it.copy(isHidden = true).touched()) }
        taskList.touch()
    }

    private fun updateTaskList(taskListId: String, title: String): TaskList {
        checkTitle(title)
        val taskList = findTaskList(taskListId)
        taskList.info = taskList.info.copy(title = title)
        taskList.touch()
        return taskList.info
    }

    private fun deleteTaskList(taskListId: String) {
        val taskList = findTaskList(taskListId)
        if (taskList.info.id == defaultTaskListId) {
            throw tasksApiException(400, "invalid", "Default task list can't be deleted")
        }
        storage.remove(taskList.info.id)
    }

    // endregion

    private inner class ConnectedTaskListsApi(private val connection: Connection) : TaskListsApi {
        override suspend fun delete(taskListId: String) =
            connection.request("tasklists.delete", taskListId) { deleteTaskList(taskListId) }

        override suspend fun default(): TaskList = get("@default")

        override suspend fun get(taskListId: String): TaskList =
            connection.request("tasklists.get", taskListId) { findTaskList(taskListId).info }

        override suspend fun insert(taskList: TaskList): TaskList =
            connection.request("tasklists.insert") { createTaskList(taskList.title) }

        override suspend fun list(maxResults: Int, pageToken: String?): ResourceListResponse<TaskList> =
            connection.request("tasklists.list") {
                storage.values.map(StoredTaskList::info).toPage(ResourceType.TaskLists, maxResults, pageToken)
            }

        override suspend fun patch(taskListId: String, taskList: TaskList): TaskList =
            connection.request("tasklists.patch", taskListId) { updateTaskList(taskListId, taskList.title) }

        override suspend fun update(taskListId: String, taskList: TaskList): TaskList =
            connection.request("tasklists.update", taskListId) { updateTaskList(taskListId, taskList.title) }
    }

    private inner class ConnectedTasksApi(private val connection: Connection) : TasksApi {
        override suspend fun clear(taskListId: String) =
            connection.request("tasks.clear", taskListId) { clearTasks(taskListId) }

        override suspend fun delete(taskListId: String, taskId: String) =
            connection.request("tasks.delete", taskListId) { deleteTask(taskListId, taskId) }

        override suspend fun get(taskListId: String, taskId: String): Task =
            connection.request("tasks.get", taskListId) {
                val taskList = findTaskList(taskListId)
                taskList.positioned(taskList.findTask(taskId).id)
            }

        override suspend fun insert(taskListId: String, task: Task, parentTaskId: String?, previousTaskId: String?): Task =
            connection.request("tasks.insert", taskListId) { insertTask(taskListId, task, parentTaskId, previousTaskId) }

        override suspend fun list(
            taskListId: String,
            completedMin: Instant?,
            completedMax: Instant?,
            dueMin: Instant?,
            dueMax: Instant?,
            maxResults: Int,
            pageToken: String?,
            showCompleted: Boolean,
            showDeleted: Boolean,
            showHidden: Boolean,
            updatedMin: Instant?,
            showAssigned: Boolean,
        ): ResourceListResponse<Task> = connection.request("tasks.list", taskListId) {
            val tasks = findTaskList(taskListId).positionedTasks().filter { task ->
                val completed = task.completedDate
                val due = task.dueDate
                when {
                    !showCompleted && task.isCompleted -> false
                    !showDeleted && task.isDeleted -> false
                    !showHidden && task.isHidden -> false
                    !showAssigned && task.assignmentInfo != null -> false
                    completedMin != null && (completed == null || completed < completedMin) -> false
                    completedMax != null && (completed == null || completed > completedMax) -> false
                    dueMin != null && (due == null || due < dueMin) -> false
                    dueMax != null && (due == null || due > dueMax) -> false
                    updatedMin != null && task.updatedDate < updatedMin -> false
                    else -> true
                }
            }
            connection.listingOrder(tasks).toPage(ResourceType.Tasks, maxResults, pageToken)
        }

        override suspend fun move(
            taskListId: String,
            taskId: String,
            parentTaskId: String?,
            previousTaskId: String?,
            destinationTaskListId: String?,
        ): Task = connection.request("tasks.move", taskListId) {
            moveTask(taskListId, taskId, parentTaskId, previousTaskId, destinationTaskListId)
        }

        // Task has no notion of "absent" field, patch can't be distinguished from update
        override suspend fun patch(taskListId: String, taskId: String, task: Task): Task =
            connection.request("tasks.patch", taskListId) { updateTask(taskListId, taskId, task) }

        override suspend fun update(taskListId: String, taskId: String, task: Task, ifMatch: String?): Task =
            connection.request("tasks.update", taskListId) { updateTask(taskListId, taskId, task, ifMatch) }
    }
}

fun tasksApiException(code: Int, reason: String, message: String = reason) = TasksApiException(
    ErrorResponse(
        ErrorResponse.Error(
            code = code,
            message = message,
            errors = listOf(ErrorResponse.Error.ErrorDetail(message = message, domain = "global", reason = reason)),
        )
    )
)

private const val SECONDS_PER_DAY = 86_400L

private fun Instant.startOfDay() = Instant.fromEpochSeconds(epochSeconds.floorDiv(SECONDS_PER_DAY) * SECONDS_PER_DAY)

private fun <T> List<T>.toPage(kind: ResourceType, maxResults: Int, pageToken: String?): ResourceListResponse<T> {
    val start = pageToken?.toInt() ?: 0
    val end = minOf(start + maxResults.coerceIn(1, 100), size)
    return ResourceListResponse(
        kind = kind,
        etag = "etag",
        nextPageToken = end.takeIf { it < size }?.toString(),
        items = subList(start, end),
    )
}
