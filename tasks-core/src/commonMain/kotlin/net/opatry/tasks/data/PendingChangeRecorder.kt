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

import net.opatry.tasks.data.entity.PendingChangeEntity
import net.opatry.tasks.data.entity.PendingChangeEntity.Type
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import kotlin.time.Instant

/**
 * Keeps track of local changes to be sent to Google Tasks by [TaskSynchronizer].
 * Must be called in the same transaction as the local change.
 */
class PendingChangeRecorder(
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val pendingChangeDao: PendingChangeDao,
) {
    suspend fun recordTaskListCreation(taskList: TaskListEntity, date: Instant) {
        pendingChangeDao.insert(taskList.change(Type.CreateTaskList, date).copy(title = taskList.title))
    }

    suspend fun recordTaskListRenaming(initialTaskList: TaskListEntity, newTitle: String, date: Instant) {
        if (initialTaskList.title == newTitle) return
        pendingChangeDao.insert(
            initialTaskList.change(Type.RenameTaskList, date).copy(title = newTitle, baseTitle = initialTaskList.title)
        )
    }

    suspend fun recordTaskListDeletion(taskList: TaskListEntity, date: Instant) {
        pendingChangeDao.insert(taskList.change(Type.DeleteTaskList, date))
    }

    suspend fun recordTaskCreation(task: TaskEntity, date: Instant) {
        task.recordChange(Type.CreateTask, date) {
            copy(
                parentTaskLocalId = task.parentTaskLocalId,
                parentTaskRemoteId = task.parentTaskLocalId?.let { taskDao.getById(it) }?.remoteId,
                title = task.title,
                notes = task.notes,
                dueDate = task.dueDate,
                deadline = task.deadline,
            )
        }
    }

    suspend fun recordTaskEdition(initialTask: TaskEntity, editedTask: TaskEntity, date: Instant) {
        val isUnchanged = initialTask.title == editedTask.title
                && initialTask.notes == editedTask.notes
                && initialTask.dueDate == editedTask.dueDate
                && initialTask.deadline == editedTask.deadline
        if (isUnchanged) return
        initialTask.recordChange(Type.EditTask, date) {
            copy(
                title = editedTask.title,
                notes = editedTask.notes,
                dueDate = editedTask.dueDate,
                deadline = editedTask.deadline,
                baseTitle = initialTask.title,
                baseNotes = initialTask.notes,
                baseDueDate = initialTask.dueDate,
                baseDeadline = initialTask.deadline,
            )
        }
    }

    suspend fun recordTaskCompletion(task: TaskEntity, isCompleted: Boolean, date: Instant) {
        task.recordChange(Type.SetTaskCompletion, date) { copy(isCompleted = isCompleted) }
    }

    /** @param initialTask The task as it was before the move. */
    suspend fun recordTaskMove(
        initialTask: TaskEntity,
        parentTask: TaskEntity?,
        previousTask: TaskEntity?,
        destinationTaskList: TaskListEntity?,
        date: Instant,
    ) {
        initialTask.recordChange(Type.MoveTask, date) {
            copy(
                parentTaskLocalId = parentTask?.id,
                parentTaskRemoteId = parentTask?.remoteId,
                previousTaskLocalId = previousTask?.id,
                previousTaskRemoteId = previousTask?.remoteId,
                destinationTaskListLocalId = destinationTaskList?.id,
                destinationTaskListRemoteId = destinationTaskList?.remoteId,
            )
        }
    }

    suspend fun recordTaskDeletion(task: TaskEntity, date: Instant) {
        task.recordChange(Type.DeleteTask, date)
    }

    /** Records the creation of what only exists locally without being tracked, such as data prior to pending changes. */
    suspend fun recordMissingCreations(accountId: Long) {
        val pendingCreations = pendingChangeDao.getAll(accountId)
        val pendingTaskListIds = pendingCreations.filter { it.type == Type.CreateTaskList }.map { it.taskListLocalId }.toSet()
        val pendingTaskIds = pendingCreations.filter { it.type == Type.CreateTask }.map { it.taskLocalId }.toSet()

        taskListDao.getLocalOnlyTaskLists(accountId)
            .filterNot { it.id in pendingTaskListIds }
            .forEach { recordTaskListCreation(it, it.lastUpdateDate) }

        val missingTasks = taskListDao.getAll(accountId)
            .flatMap { taskDao.getLocalOnlyTasks(it.id) }
            .filterNot { it.id in pendingTaskIds }
        val missingTaskIds = missingTasks.map(TaskEntity::id).toSet()
        val tasksByParent = missingTasks.groupBy { task -> task.parentTaskLocalId?.takeIf(missingTaskIds::contains) }

        suspend fun recordCreations(parentTaskId: Long?) {
            // each created task is put first
            tasksByParent[parentTaskId].orEmpty().sortedByDescending(TaskEntity::position).forEach { task ->
                recordTaskCreation(task, task.lastUpdateDate)
                recordCreations(task.id)
            }
        }
        recordCreations(parentTaskId = null)

        // once all are created, a subtask created under a completed task would be completed
        missingTasks.filter(TaskEntity::isCompleted).forEach { task ->
            recordTaskCompletion(task, isCompleted = true, task.completionDate ?: task.lastUpdateDate)
        }
    }

    private fun TaskListEntity.change(type: Type, date: Instant) = PendingChangeEntity(
        accountId = accountId,
        type = type,
        date = date,
        taskListLocalId = id,
        taskListRemoteId = remoteId,
    )

    /** Keeps track of nothing when the task list doesn't exist anymore, there is no way to tell Google Tasks about the task. */
    private suspend fun TaskEntity.recordChange(
        type: Type,
        date: Instant,
        complete: suspend PendingChangeEntity.() -> PendingChangeEntity = { this },
    ) {
        val taskList = taskListDao.getById(parentListLocalId) ?: return
        val change = taskList.change(type, date).copy(taskLocalId = id, taskRemoteId = remoteId)
        pendingChangeDao.insert(change.complete())
    }
}

/** Changes which don't need to be sent because the task is deleted afterward. */
internal fun List<PendingChangeEntity>.findUselessChanges(): List<PendingChangeEntity> {
    val deletedTaskIds = filter { it.type == Type.DeleteTask }.mapNotNull(PendingChangeEntity::taskLocalId).toSet()
    val neverCreatedTaskId = firstOrNull { creation ->
        creation.type == Type.CreateTask
                && !creation.isAttempted
                && creation.taskLocalId in deletedTaskIds
                && none { it.parentTaskLocalId == creation.taskLocalId || it.previousTaskLocalId == creation.taskLocalId }
    }?.taskLocalId

    return filter { change ->
        change.taskLocalId != null && change.taskLocalId == neverCreatedTaskId
                || change.type == Type.EditTask && change.taskLocalId in deletedTaskIds
    }
}

/**
 * The first change which can be sent. Refused or failing ones are set aside, along with the ones relying on them.
 *
 * @return `null` if there is nothing to send for now.
 */
internal fun List<PendingChangeEntity>.findNextToSend(now: Instant): PendingChangeEntity? {
    val waitingTaskIds = mutableSetOf<Long>()
    // tasks not being where next changes expect them
    val misplacedTaskIds = mutableSetOf<Long>()
    val missingTaskListIds = mutableSetOf<Long>()
    val waitingTaskListIds = mutableSetOf<Long?>()
    val waitingRenamingIds = mutableSetOf<Long>()
    val waitingDestinationIds = mutableSetOf<Long>()
    // might wait for ever, until user fixes what was refused
    val refusedTaskIds = mutableSetOf<Long>()
    val refusedTaskListIds = mutableSetOf<Long>()
    var isMoveWaiting = false
    return firstOrNull { change ->
        val nextAttemptDate = change.nextAttemptDate
        val isRefused = change.isRejected && !hasNewerContent(change)
                || change.taskLocalId in refusedTaskIds
                || change.parentTaskLocalId in refusedTaskIds
                || change.taskListLocalId in refusedTaskListIds
        val isWaiting = change.isRejected && !hasNewerContent(change)
                || nextAttemptDate != null && nextAttemptDate > now
                || change.taskLocalId in waitingTaskIds
                || change.parentTaskLocalId in misplacedTaskIds
                || change.taskListLocalId in missingTaskListIds
                || change.destinationTaskListLocalId in missingTaskListIds
                || change.type == Type.DeleteTaskList && change.taskListLocalId in waitingTaskListIds
                || change.type == Type.RenameTaskList && change.taskListLocalId in waitingRenamingIds
                // it might be a subtask following its parent there
                || change.isAboutExistingTask && change.taskListLocalId in waitingDestinationIds
                // it would also apply to a subtask which should have left before
                || change.appliesToSubtasks && isMoveWaiting
        if (isWaiting) {
            change.taskLocalId?.let(waitingTaskIds::add)
            waitingTaskListIds += listOf(change.taskListLocalId, change.destinationTaskListLocalId)
            if (isRefused && change.taskRemoteId == null) {
                change.taskLocalId?.let(refusedTaskIds::add)
                if (change.type == Type.CreateTaskList) {
                    refusedTaskListIds += change.taskListLocalId
                }
            } else if (change.type == Type.MoveTask) {
                isMoveWaiting = true
                change.destinationTaskListLocalId?.let(waitingDestinationIds::add)
            }
            when (change.type) {
                Type.CreateTaskList -> missingTaskListIds += change.taskListLocalId
                Type.CreateTask, Type.MoveTask -> change.taskLocalId?.let(misplacedTaskIds::add)
                Type.RenameTaskList -> waitingRenamingIds += change.taskListLocalId
                Type.DeleteTaskList, Type.EditTask, Type.SetTaskCompletion, Type.DeleteTask -> Unit
            }
        }
        !isWaiting
    }
}

private val PendingChangeEntity.isAboutExistingTask: Boolean
    get() = when (type) {
        Type.EditTask, Type.SetTaskCompletion, Type.MoveTask, Type.DeleteTask -> true
        Type.CreateTask -> parentTaskLocalId != null
        Type.CreateTaskList, Type.RenameTaskList, Type.DeleteTaskList -> false
    }

private val PendingChangeEntity.appliesToSubtasks: Boolean
    get() = when (type) {
        Type.DeleteTaskList, Type.DeleteTask -> true
        Type.SetTaskCompletion -> isCompleted
        Type.MoveTask -> destinationTaskListLocalId != null
        Type.CreateTaskList, Type.RenameTaskList, Type.CreateTask, Type.EditTask -> false
    }

private fun List<PendingChangeEntity>.hasNewerContent(change: PendingChangeEntity) = any { other ->
    !other.isRejected && other.id > change.id && when (change.type) {
        Type.CreateTaskList, Type.RenameTaskList -> other.type == Type.RenameTaskList && other.taskListLocalId == change.taskListLocalId
        Type.CreateTask, Type.EditTask -> other.type == Type.EditTask && other.taskLocalId == change.taskLocalId
        Type.DeleteTaskList, Type.SetTaskCompletion, Type.MoveTask, Type.DeleteTask -> false
    }
}
