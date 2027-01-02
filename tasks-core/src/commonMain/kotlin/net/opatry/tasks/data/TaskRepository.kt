/*
 * Copyright (c) 2025 Olivier Patry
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

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.datetime.LocalDate
import net.opatry.google.tasks.TaskListsApi
import net.opatry.tasks.DoneTaskPosition
import net.opatry.tasks.NowProvider
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import net.opatry.tasks.data.model.DatedTask
import net.opatry.tasks.data.model.TaskDataModel
import net.opatry.tasks.data.model.TaskListDataModel
import kotlin.time.Instant

enum class TaskListSorting {
    Manual,
    DueDate,
    Deadline,
    Title,
}

private fun TaskListEntity.asTaskListDataModel(tasks: List<TaskEntity>): TaskListDataModel {
    val parentIds = tasks.map(TaskEntity::parentTaskLocalId).toSet()
    val (sorting, sortedTasks) = when (sorting) {
        TaskListEntity.Sorting.UserDefined -> TaskListSorting.Manual to sortTasksManualOrdering(tasks).map { (task, indent) ->
            // a subtask can have its own subtasks when coming from Google Tasks, see `TaskRepository.repairTaskList`
            val isParentTask = indent == 0 && task.id in parentIds
            task.asTaskDataModel(indent, !task.isCompleted && isParentTask)
        }

        TaskListEntity.Sorting.DueDate -> TaskListSorting.DueDate to sortTasksDateOrdering(tasks).map { task ->
            task.asTaskDataModel(0, !task.isCompleted && task.id in parentIds)
        }

        TaskListEntity.Sorting.Deadline -> TaskListSorting.Deadline to sortTasksDeadlineOrdering(tasks).map { task ->
            task.asTaskDataModel(0, !task.isCompleted && task.id in parentIds)
        }

        TaskListEntity.Sorting.Title -> TaskListSorting.Title to sortTasksTitleOrdering(tasks).map { task ->
            task.asTaskDataModel(0, !task.isCompleted && task.id in parentIds)
        }
    }
    return TaskListDataModel(
        id = id,
        title = title,
        lastUpdate = lastUpdateDate,
        tasks = sortedTasks,
        sorting = sorting,
        // FIXME quick & dirty inferred hack to determine the default task list
        //  remote ID seems to be 32 chars for default list while it is 22 for others.
        // TODO add a column boolean is_default using TaskListsApi.default() for proper impl
        isDefault = if (remoteId != null) {
            remoteId.length > 22
        } else {
            id == 1L
        }
    )
}

private fun TaskEntity.asTaskDataModel(indent: Int, isParentTask: Boolean): TaskDataModel {
    return TaskDataModel(
        id = id,
        title = title,
        notes = notes,
        isCompleted = isCompleted,
        dueDate = dueDate,
        deadline = deadline,
        lastUpdateDate = lastUpdateDate,
        completionDate = completionDate,
        position = position,
        indent = indent,
        isParentTask = isParentTask,
        parentTaskId = parentTaskLocalId,
    )
}

fun sortTasksManualOrdering(tasks: List<TaskEntity>): List<Pair<TaskEntity, Int>> {
    // Step 1: Create a map of tasks by their IDs for easy lookup
    val taskMap = tasks.associateBy(TaskEntity::id).toMutableMap()

    // Step 2: Build a tree structure with parent-child relationships
    val tree = mutableMapOf<Long, MutableList<TaskEntity>>()
    tasks.forEach { task ->
        val parentId = task.parentTaskLocalId
        if (parentId == null || parentId !in taskMap) {
            // Tasks with no parent (or a missing one) go directly into the root of the tree
            tree.getOrPut(task.id) { mutableListOf() }
        } else {
            // Add child task under its parent's list of children
            tree.getOrPut(parentId) { mutableListOf() }.add(task)
        }
    }

    // Step 3: Sort the child tasks by position
    tree.forEach { (_, children) ->
        children.sortBy(TaskEntity::position)
    }

    // Step 4: Recursive function to traverse tasks and assign indentation levels
    fun traverseTasks(taskId: Long, level: Int, result: MutableList<Pair<TaskEntity, Int>>) {
        val task = taskMap[taskId] ?: return
        result.add(task to level)
        val children = tree[taskId] ?: return
        for (child in children) {
            traverseTasks(child.id, level + 1, result)
        }
    }

    // Step 5: Start traversal from the root tasks (tasks with no parents)
    val sortedTasks = mutableListOf<Pair<TaskEntity, Int>>()
    tree.keys.filter { taskMap[it]?.parentTaskLocalId !in taskMap }.sortedBy { taskMap[it]?.position }.forEach {
        traverseTasks(it, 0, sortedTasks)
    }

    return sortedTasks
}

fun sortTasksDateOrdering(tasks: List<TaskEntity>): List<TaskEntity> {
    val (completedTasks, remainingTasks) = tasks.partition(TaskEntity::isCompleted)
    val sortedRemainingTasks = remainingTasks.sortedWith(
        compareBy<TaskEntity> { it.dueDate == null }
            .thenBy(TaskEntity::dueDate)
    )
    return sortedRemainingTasks + sortCompletedTasks(completedTasks)
}

fun sortTasksDeadlineOrdering(tasks: List<TaskEntity>): List<TaskEntity> {
    val (completedTasks, remainingTasks) = tasks.partition(TaskEntity::isCompleted)
    val sortedRemainingTasks = remainingTasks.sortedWith(
        compareBy<TaskEntity> { it.deadline == null }
            .thenBy(TaskEntity::deadline)
    )
    return sortedRemainingTasks + sortCompletedTasks(completedTasks)
}

fun sortTasksTitleOrdering(tasks: List<TaskEntity>): List<TaskEntity> {
    val (completedTasks, remainingTasks) = tasks.partition(TaskEntity::isCompleted)
    val sortedRemainingTasks = remainingTasks.sortedWith(
        compareBy<TaskEntity> { it.title.lowercase() }
            .thenByDescending(TaskEntity::title)
    )
    return sortedRemainingTasks + sortCompletedTasks(completedTasks)
}

fun sortCompletedTasks(tasks: List<TaskEntity>): List<TaskEntity> {
    require(tasks.all(TaskEntity::isCompleted)) { "Only completed tasks can be sorted" }
    return tasks.sortedBy(TaskEntity::position)
}

/**
 * Updates the position of tasks among the provided list of tasks.
 * The tasks to complete are kept in the same order and their position is recomputed starting from `newPositionStart`.
 * The completed tasks are sorted last and sorted by completion date.
 * Position is reset for each list & parent task.
 */
fun computeTaskPositions(tasks: List<TaskEntity>, newPositionStart: Int = 0): List<TaskEntity> {
    return buildList {
        val tasksByList = tasks.groupBy(TaskEntity::parentListLocalId)
        tasksByList.forEach { (_, tasks) ->
            tasks.groupBy(TaskEntity::parentTaskLocalId).forEach { (_, subTasks) ->
                val (completed, todo) = subTasks.partition { it.isCompleted && it.completionDate != null }
                val completedWithPositions = completed.map { it.copy(position = computeCompletedTaskPosition(it).value) }
                val todoWithPositions = todo.mapIndexed { index, taskEntity ->
                    taskEntity.copy(position = (newPositionStart + index).toTaskPosition())
                }

                val sortedSubTasks = (todoWithPositions + completedWithPositions).sortedBy(TaskEntity::position)
                addAll(sortedSubTasks)
            }
        }
    }
}

private fun Number.toTaskPosition(): String = this.toString().padStart(20, '0')

/** Position of hidden tasks relies on completion date instead of being an index. */
private val TaskEntity.isHidden: Boolean
    get() = position > Int.MAX_VALUE.toTaskPosition()

private fun computeCompletedTaskPosition(task: TaskEntity): DoneTaskPosition {
    val completionDate = task.completionDate
    require(task.isCompleted && completionDate != null) {
        "Task must be completed and have a completion date"
    }
    // ignore milliseconds, on backend side, Google Tasks API truncates milliseconds
    val truncatedDate = Instant.fromEpochMilliseconds(completionDate.toEpochMilliseconds() / 1000 * 1000)
    return DoneTaskPosition.fromCompletionDate(truncatedDate)
}

class TaskRepository(
    private val userDao: UserDao,
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val pendingChangeRecorder: PendingChangeRecorder,
    private val transactionRunner: TransactionRunner,
    private val nowProvider: NowProvider,
    private val taskSynchronizer: TaskSynchronizer,
) {
    /** Task lists of the active account. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getTaskLists(): Flow<List<TaskListDataModel>> = userDao.getActiveUserIdAsFlow()
        .distinctUntilChanged()
        .flatMapLatest { accountId ->
            accountId?.let(taskListDao::getAllTaskListsWithTasksAsFlow) ?: flowOf(emptyMap())
        }
        .distinctUntilChanged()
        .mapLatest { entries ->
            entries.map { (list, tasks) ->
                list.asTaskListDataModel(tasks)
            }
        }

    /** Remaining tasks with a due date, whatever their account. */
    fun getRemainingDatedTasks(): Flow<List<DatedTask>> = taskDao.getRemainingDatedTasksAsFlow().distinctUntilChanged()

    /** @see TaskSynchronizer.sync */
    suspend fun sync(onTasksAvailable: () -> Unit = {}) = taskSynchronizer.sync(onTasksAvailable)

    /** @see TaskSynchronizer.syncAllAccounts */
    suspend fun syncAllAccounts() = taskSynchronizer.syncAllAccounts()

    /** @see TaskSynchronizer.syncChanges */
    suspend fun syncChanges(openTaskListId: Long?, onTasksAvailable: () -> Unit = {}) =
        taskSynchronizer.syncChanges(openTaskListId, onTasksAvailable)

    /** Something prevents a local change from being synced, although Google Tasks is reachable. */
    val syncIssues: Flow<SyncIssue> = taskSynchronizer.issues

    /** @see TaskSynchronizer.activeAccountId */
    val activeAccountId: Flow<Long?> = taskSynchronizer.activeAccountId

    val accountIdsWithUnsentChanges: Flow<Set<Long>> = taskSynchronizer.accountIdsWithPendingChanges

    /** @see TaskSynchronizer.hasFetchedAllTasks */
    val hasFetchedAllTasks: Flow<Boolean> = taskSynchronizer.hasFetchedAllTasks

    /** @see TaskSynchronizer.accountIdentifications */
    val accountIdentifications: Flow<Unit> = taskSynchronizer.accountIdentifications

    /** @see TaskSynchronizer.identifyAccount */
    suspend fun identifyAccount(): Boolean = taskSynchronizer.identifyAccount()

    /** @see TaskSynchronizer.changeAccount */
    suspend fun changeAccount(change: suspend () -> Unit) = taskSynchronizer.changeAccount(change)

    /** @see TaskSynchronizer.signOut */
    suspend fun signOut(accountId: Long) = taskSynchronizer.signOut(accountId)

    /** Applies a change locally and keeps track of it as a whole, then sends it if possible. */
    private suspend fun <R> applyChange(change: suspend (date: Instant) -> R): R {
        val result = transactionRunner.runInTransaction { change(nowProvider.now()) }
        taskSynchronizer.sendPendingChanges()
        return result
    }

    private suspend fun getDescendants(taskId: Long): List<TaskEntity> {
        return taskDao.getSubTasks(taskId).flatMap { subTask -> listOf(subTask) + getDescendants(subTask.id) }
    }

    suspend fun createTaskList(title: String): Long = applyChange { now ->
        insertTaskList(title, now)
    }

    private suspend fun insertTaskList(title: String, now: Instant): Long {
        val taskListEntity = TaskListEntity(accountId = userDao.getOrCreateActiveUserId(), title = title, lastUpdateDate = now)
        val taskListId = taskListDao.insert(taskListEntity)
        pendingChangeRecorder.recordTaskListCreation(taskListEntity.copy(id = taskListId), now)
        return taskListId
    }

    suspend fun deleteTaskList(taskListId: Long) = applyChange { now ->
        val taskListEntity = requireNotNull(taskListDao.getById(taskListId)) { "Invalid task list id $taskListId" }
        taskListDao.deleteTaskList(taskListId)
        pendingChangeRecorder.recordTaskListDeletion(taskListEntity, now)
    }

    suspend fun renameTaskList(taskListId: Long, newTitle: String) = applyChange { now ->
        val taskListEntity = requireNotNull(taskListDao.getById(taskListId)) { "Invalid task list id $taskListId" }
        taskListDao.upsert(taskListEntity.copy(title = newTitle, lastUpdateDate = now))
        pendingChangeRecorder.recordTaskListRenaming(taskListEntity, newTitle, now)
    }

    /**
     * Turns any task deeper than a subtask into a subtask of its top level task, same as "Update list" of Google Tasks.
     * The list looks the same otherwise: such a task stays right after the one it was displayed after.
     *
     * Hidden tasks are left as is, Google Tasks refuses to nest them.
     */
    suspend fun repairTaskList(taskListId: Long) = applyChange { now ->
        requireNotNull(taskListDao.getById(taskListId)) { "Invalid task list id $taskListId" }

        val taskTrees = mutableListOf<Pair<TaskEntity, MutableList<Pair<TaskEntity, Int>>>>()
        sortTasksManualOrdering(taskDao.getTasks(taskListId)).forEach { (task, indent) ->
            if (indent == 0) {
                taskTrees += task to mutableListOf()
            } else if (!task.isHidden) {
                taskTrees.last().second += task to indent
            }
        }

        taskTrees
            .filter { (_, subtasks) -> subtasks.any { (_, indent) -> indent > 1 } }
            .forEach { (topLevelTask, subtasks) ->
                val repairedTasks = subtasks.mapIndexed { index, (task, indent) ->
                    if (indent > 1) {
                        pendingChangeRecorder.recordTaskMove(
                            initialTask = task,
                            parentTask = topLevelTask,
                            // already a subtask of the top level task at this point, previous moves being sent first
                            previousTask = subtasks.getOrNull(index - 1)?.first,
                            destinationTaskList = null,
                            date = now,
                        )
                        task.copy(
                            parentTaskLocalId = topLevelTask.id,
                            parentTaskRemoteId = topLevelTask.remoteId,
                            lastUpdateDate = now,
                            position = index.toTaskPosition(),
                        )
                    } else {
                        task.copy(position = index.toTaskPosition())
                    }
                }
                taskDao.upsertAll(repairedTasks)
            }
    }

    suspend fun clearTaskListCompletedTasks(taskListId: Long) = applyChange { now ->
        requireNotNull(taskListDao.getById(taskListId)) { "Invalid task list id $taskListId" }
        // TODO local update date task list
        val completedTasks = taskDao.getCompletedTasks(taskListId)
        taskDao.deleteTasks(completedTasks.map(TaskEntity::id))
        completedTasks.forEach { pendingChangeRecorder.recordTaskDeletion(it, now) }
    }

    suspend fun sortTasksBy(taskListId: Long, sorting: TaskListSorting) {
        val dbSorting = when (sorting) {
            TaskListSorting.Manual -> TaskListEntity.Sorting.UserDefined
            TaskListSorting.DueDate -> TaskListEntity.Sorting.DueDate
            TaskListSorting.Deadline -> TaskListEntity.Sorting.Deadline
            TaskListSorting.Title -> TaskListEntity.Sorting.Title
        }
        // no update date change, it's a local only information unrelated to remote tasks
        taskListDao.sortTasksBy(taskListId, dbSorting)
    }

    suspend fun createTask(
        taskListId: Long,
        parentTaskId: Long? = null,
        title: String,
        notes: String = "",
        dueDate: Instant? = null,
        deadline: LocalDate? = null,
    ): Long = applyChange { now ->
        requireNotNull(taskListDao.getById(taskListId)) { "Invalid task list id $taskListId" }
        parentTaskId?.let { requireNotNull(taskDao.getById(it)) { "Invalid parent task id $parentTaskId" } }
        val firstPosition = 0.toTaskPosition()
        val currentTasks = taskDao.getTasksFromPositionOnward(taskListId, parentTaskId, firstPosition)
            .toMutableList()
        val taskEntity = TaskEntity(
            parentListLocalId = taskListId,
            parentTaskLocalId = parentTaskId,
            title = title,
            notes = notes,
            lastUpdateDate = now,
            dueDate = dueDate,
            deadline = deadline,
            position = firstPosition,
        )
        val taskId = taskDao.insert(taskEntity)
        if (currentTasks.isNotEmpty()) {
            val updatedTasks = computeTaskPositions(currentTasks, newPositionStart = 1)
            taskDao.upsertAll(updatedTasks)
        }

        pendingChangeRecorder.recordTaskCreation(taskEntity.copy(id = taskId), now)
        taskId
    }

    suspend fun deleteTask(taskId: Long) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        // subtasks are deleted alongside their parent, same as Google Tasks
        val descendants = getDescendants(taskId)
        taskDao.deleteTasks(descendants.map(TaskEntity::id) + taskId)

        val tasksToUpdated = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, taskEntity.parentTaskLocalId, taskEntity.position)
        if (tasksToUpdated.isNotEmpty()) {
            val updatedTasks = computeTaskPositions(tasksToUpdated, newPositionStart = taskEntity.position.toInt())
            taskDao.upsertAll(updatedTasks)
        }

        // no need to create a subtask remotely if it's only to delete it
        descendants.reversed()
            .filter { it.remoteId == null }
            .forEach { pendingChangeRecorder.recordTaskDeletion(it, now) }
        pendingChangeRecorder.recordTaskDeletion(taskEntity, now)
    }

    private suspend fun editTask(taskId: Long, edit: (TaskEntity) -> TaskEntity) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        val editedTaskEntity = edit(taskEntity).copy(lastUpdateDate = now)
        taskDao.upsert(editedTaskEntity)
        pendingChangeRecorder.recordTaskEdition(taskEntity, editedTaskEntity, now)
    }

    /** @return `true` when the task is now completed, `false` when it is reopened. */
    suspend fun toggleTaskCompletionState(taskId: Long): Boolean = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        updateTaskCompletion(taskEntity, isCompleted = !taskEntity.isCompleted, now)
    }

    /** Unlike [toggleTaskCompletionState], a task already completed is left as is: asking twice never reopens it. */
    suspend fun completeTask(taskId: Long) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        if (!taskEntity.isCompleted) {
            updateTaskCompletion(taskEntity, isCompleted = true, now)
        }
    }

    /**
     * Completes all the tasks at once, along with their subtasks. Missing and already completed tasks are ignored.
     *
     * @return The tasks actually completed, subtasks included, to give back to [reopenTasks] to undo.
     */
    suspend fun completeTasks(taskIds: List<Long>): List<Long> = applyChange { now ->
        buildList {
            taskIds.forEach { taskId ->
                val taskEntity = taskDao.getById(taskId)
                if (taskEntity != null && !taskEntity.isCompleted) {
                    val openSubtaskIds = getDescendants(taskId).filterNot(TaskEntity::isCompleted).map(TaskEntity::id)
                    updateTaskCompletion(taskEntity, isCompleted = true, now)
                    add(taskId)
                    addAll(openSubtaskIds)
                }
            }
        }
    }

    /** Missing and not completed tasks are ignored. */
    suspend fun reopenTasks(taskIds: List<Long>) = applyChange { now ->
        taskIds.forEach { taskId ->
            val taskEntity = taskDao.getById(taskId)
            if (taskEntity != null && taskEntity.isCompleted) {
                updateTaskCompletion(taskEntity, isCompleted = false, now)
            }
        }
    }

    /** @return `true` when the task is now completed, `false` when it is reopened. */
    private suspend fun updateTaskCompletion(taskEntity: TaskEntity, isCompleted: Boolean, now: Instant): Boolean {
        val updatedTaskEntity = if (isCompleted) {
            completeTask(taskEntity, now)
        } else {
            reopenTask(taskEntity, now)
        }
        taskDao.upsert(updatedTaskEntity)
        pendingChangeRecorder.recordTaskCompletion(taskEntity, updatedTaskEntity.isCompleted, now)
        return updatedTaskEntity.isCompleted
    }

    /** Same as Google Tasks, subtasks are completed alongside their parent and tasks keep their position. */
    private suspend fun completeTask(taskEntity: TaskEntity, completionDate: Instant): TaskEntity {
        fun TaskEntity.completed() = copy(
            isCompleted = true,
            completionDate = completionDate,
            lastUpdateDate = completionDate,
        )

        taskDao.upsertAll(getDescendants(taskEntity.id).filterNot(TaskEntity::isCompleted).map(TaskEntity::completed))

        return taskEntity.completed()
    }

    /**
     * Same as Google Tasks, subtasks are left completed and the task keeps its position, unless it was hidden.
     * A hidden task is put first, a hidden subtask only goes back under its parent if it's an uncompleted top level task.
     */
    private suspend fun reopenTask(taskEntity: TaskEntity, updateTime: Instant): TaskEntity {
        val reopenedTaskEntity = taskEntity.copy(
            isCompleted = false,
            completionDate = null,
            lastUpdateDate = updateTime,
        )
        if (!taskEntity.isHidden) return reopenedTaskEntity

        val parentTaskEntity = taskEntity.parentTaskLocalId
            ?.let { taskDao.getById(it) }
            ?.takeIf { !it.isCompleted && it.parentTaskLocalId == null }

        val siblings = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, parentTaskEntity?.id, 0.toTaskPosition())
        taskDao.upsertAll(computeTaskPositions(siblings, newPositionStart = 1))

        return reopenedTaskEntity.copy(
            parentTaskLocalId = parentTaskEntity?.id,
            parentTaskRemoteId = parentTaskEntity?.remoteId,
            position = 0.toTaskPosition(),
        )
    }

    suspend fun updateTask(taskId: Long, title: String, notes: String, dueDate: Instant?, deadline: LocalDate?) =
        editTask(taskId) { it.copy(title = title, notes = notes, dueDate = dueDate, deadline = deadline) }

    suspend fun updateTaskTitle(taskId: Long, title: String) = editTask(taskId) { it.copy(title = title) }

    suspend fun updateTaskNotes(taskId: Long, notes: String) = editTask(taskId) { it.copy(notes = notes) }

    suspend fun updateTaskDueDate(taskId: Long, dueDate: Instant?) = editTask(taskId) { it.copy(dueDate = dueDate) }

    suspend fun updateTaskDeadline(taskId: Long, deadline: LocalDate?) = editTask(taskId) { it.copy(deadline = deadline) }

    suspend fun indentTask(taskId: Long) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        require(taskEntity.parentTaskLocalId == null) { "Cannot indent subtask" }
        val parentTaskEntity = requireNotNull(taskDao.getPreviousSiblingTask(taskEntity)) {
            "Cannot indent top level task at first position"
        }
        require(parentTaskEntity.parentTaskLocalId == null) { "Parent task must be a top level task" }

        require(taskDao.getSubTasks(taskId).isEmpty()) { "Cannot indent task with subtasks" }

        val targetPosition = Int.MAX_VALUE.toTaskPosition()
        val updatedTaskEntity = taskEntity.copy(
            parentTaskLocalId = parentTaskEntity.id,
            parentTaskRemoteId = parentTaskEntity.remoteId,
            lastUpdateDate = now,
            position = targetPosition,
        )

        // compute final subtasks position and find previous sibling subtask
        val subtasksToUpdate = taskDao.getTasksUpToPosition(taskEntity.parentListLocalId, parentTaskEntity.id, targetPosition)
            .toMutableList()
        val previousSubtask = subtasksToUpdate.lastOrNull()
        subtasksToUpdate += updatedTaskEntity
        val updatedSubtaskEntities = computeTaskPositions(subtasksToUpdate)
        taskDao.upsertAll(updatedSubtaskEntities)

        // indent tasks position after the indented task
        val tasksToUpdate = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, null, taskEntity.position)
        if (tasksToUpdate.isNotEmpty()) {
            val updatedTaskEntities = computeTaskPositions(tasksToUpdate, taskEntity.position.toInt())
            taskDao.upsertAll(updatedTaskEntities)
        }

        pendingChangeRecorder.recordTaskMove(
            initialTask = taskEntity,
            parentTask = parentTaskEntity,
            previousTask = previousSubtask,
            destinationTaskList = null,
            date = now,
        )
    }

    suspend fun unindentTask(taskId: Long) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        val parentTaskId = requireNotNull(taskEntity.parentTaskLocalId) { "Cannot unindent top level task" }
        val parentTaskEntity = requireNotNull(taskDao.getById(parentTaskId)) { "Invalid parent task id ${taskEntity.parentTaskLocalId}" }

        val parentTaskPosition = parentTaskEntity.position
        val newPosition = parentTaskPosition.toInt() + 1

        val updatedTaskEntity = taskEntity.copy(
            parentTaskLocalId = null,
            parentTaskRemoteId = null,
            lastUpdateDate = now,
            position = newPosition.toTaskPosition(),
        )

        // compute final subtasks position
        val subtasksToUpdate = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, parentTaskEntity.id, taskEntity.position)
            .toMutableList()
        subtasksToUpdate.removeAll { it.id == taskEntity.id }
        val updatedSubtaskEntities = computeTaskPositions(subtasksToUpdate, taskEntity.position.toInt())
        taskDao.upsertAll(updatedSubtaskEntities)

        // compute final tasks position
        val tasksToUpdate = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, null, updatedTaskEntity.position)
            .toMutableList()
        // put the updated task at the beginning of the list to enforce proper ordering
        tasksToUpdate.add(0, updatedTaskEntity)
        val updatedTaskEntities = computeTaskPositions(tasksToUpdate, newPositionStart = newPosition)
        taskDao.upsertAll(updatedTaskEntities)

        pendingChangeRecorder.recordTaskMove(
            initialTask = taskEntity,
            parentTask = null,
            previousTask = parentTaskEntity,
            destinationTaskList = null,
            date = now,
        )
    }

    suspend fun moveToTop(taskId: Long) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        require(!taskEntity.isCompleted) { "Can't move completed tasks" }
        val updatedTaskEntity = taskEntity.copy(
            position = 0.toTaskPosition(),
            lastUpdateDate = now,
        )
        val tasksToUpdate = taskDao.getTasksUpToPosition(taskEntity.parentListLocalId, null, taskEntity.position)
            .toMutableList()
        tasksToUpdate.removeAll { it.id == taskEntity.id }
        // put the updated task at the beginning of the list to enforce proper ordering
        tasksToUpdate.add(0, updatedTaskEntity)
        val updatedTaskEntities = computeTaskPositions(tasksToUpdate)
        taskDao.upsertAll(updatedTaskEntities)

        pendingChangeRecorder.recordTaskMove(
            initialTask = taskEntity,
            parentTask = null,
            previousTask = null,
            destinationTaskList = null,
            date = now,
        )
    }

    /**
     * Moves a task within its list, under [parentTaskId] or at top level when it's `null`.
     * It's put right after [previousTaskId], which must be there too, or first when [previousTaskId] is `null`.
     * The subtasks of the task move along with it.
     */
    suspend fun moveTaskAfter(taskId: Long, previousTaskId: Long?, parentTaskId: Long?) = applyChange { now ->
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        require(!taskEntity.isCompleted) { "Can't move completed tasks" }
        require(previousTaskId != taskId) { "Can't move a task after itself" }
        val parentTaskEntity = parentTaskId?.let { requireNotNull(taskDao.getById(it)) { "Invalid parent task id $it" } }
        val isSameParent = parentTaskId == taskEntity.parentTaskLocalId
        if (parentTaskEntity != null && !isSameParent) {
            require(parentTaskId != taskId) { "Can't move a task under itself" }
            require(parentTaskEntity.parentListLocalId == taskEntity.parentListLocalId) { "Parent task must be in the same list" }
            require(parentTaskEntity.parentTaskLocalId == null) { "Parent task must be a top level task" }
            require(!parentTaskEntity.isCompleted) { "Can't move a task under a completed one" }
            require(taskDao.getSubTasks(taskId).isEmpty()) { "Can't move a task with subtasks under another one" }
        }

        val initialSiblings = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, taskEntity.parentTaskLocalId, 0.toTaskPosition())
        val initialIndex = initialSiblings.indexOfFirst { it.id == taskId }
        val remainingSiblings = initialSiblings.filterNot { it.id == taskId }
        val targetSiblings = when {
            isSameParent -> remainingSiblings
            else -> taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, parentTaskId, 0.toTaskPosition())
        }.toMutableList()
        val previousTaskEntity = previousTaskId?.let { id ->
            requireNotNull(targetSiblings.find { it.id == id }) { "Task $id isn't a remaining task under $parentTaskId" }
        }
        val targetIndex = previousTaskEntity?.let { targetSiblings.indexOf(it) + 1 } ?: 0
        if (isSameParent && targetIndex == initialIndex) return@applyChange

        val updatedTaskEntity = when {
            isSameParent -> taskEntity
            else -> taskEntity.copy(parentTaskLocalId = parentTaskId, parentTaskRemoteId = parentTaskEntity?.remoteId)
        }
        targetSiblings.add(targetIndex, updatedTaskEntity.copy(lastUpdateDate = now))
        taskDao.upsertAll(computeTaskPositions(targetSiblings))
        if (!isSameParent) {
            taskDao.upsertAll(computeTaskPositions(remainingSiblings))
        }

        pendingChangeRecorder.recordTaskMove(
            initialTask = taskEntity,
            parentTask = parentTaskEntity,
            previousTask = previousTaskEntity,
            destinationTaskList = null,
            date = now,
        )
    }

    suspend fun moveToList(taskId: Long, destinationListId: Long) = applyChange { now ->
        moveToList(taskId, destinationListId, now)
    }

    private suspend fun moveToList(taskId: Long, destinationListId: Long, now: Instant) {
        val taskEntity = requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }
        val destinationTaskListEntity = requireNotNull(taskListDao.getById(destinationListId)) { "Invalid task list id $destinationListId" }
        val initialTaskListEntity = taskListDao.getById(taskEntity.parentListLocalId)
        require(initialTaskListEntity == null || initialTaskListEntity.accountId == destinationTaskListEntity.accountId) {
            "Can't move a task to another account"
        }

        val updatedTaskEntity = taskEntity.copy(
            parentListLocalId = destinationListId,
            parentTaskLocalId = null,
            parentTaskRemoteId = null,
            lastUpdateDate = now,
            position = 0.toTaskPosition(),
        )
        taskDao.upsert(updatedTaskEntity)
        // subtasks follow their parent, a subtask moved alone becomes a top level task
        taskDao.upsertAll(getDescendants(taskId).map { it.copy(parentListLocalId = destinationListId) })

        // update positions of source list
        val initialTasksAfter = taskDao.getTasksFromPositionOnward(taskEntity.parentListLocalId, taskEntity.parentTaskLocalId, taskEntity.position)
            .toMutableList()
        if (initialTasksAfter.isNotEmpty()) {
            val updatedTasks = computeTaskPositions(initialTasksAfter, taskEntity.position.toInt())
            taskDao.upsertAll(updatedTasks)
        }

        // update positions of destination list
        val destinationTasksAfter = taskDao.getTasksFromPositionOnward(destinationListId, null, updatedTaskEntity.position)
            .toMutableList()
        destinationTasksAfter.removeAll { it.id == updatedTaskEntity.id }
        if (destinationTasksAfter.isNotEmpty()) {
            val updatedTaskEntities = computeTaskPositions(destinationTasksAfter, newPositionStart = 1)
            taskDao.upsertAll(updatedTaskEntities)
        }

        pendingChangeRecorder.recordTaskMove(
            initialTask = taskEntity,
            parentTask = null,
            previousTask = null,
            destinationTaskList = destinationTaskListEntity.takeIf { it.id != taskEntity.parentListLocalId },
            date = now,
        )
    }

    suspend fun moveToNewList(taskId: Long, newListTitle: String): Long = applyChange { now ->
        requireNotNull(taskDao.getById(taskId)) { "Invalid task id $taskId" }

        val newTaskListId = insertTaskList(newListTitle, now)
        moveToList(taskId, newTaskListId, now)
        newTaskListId
    }
}
