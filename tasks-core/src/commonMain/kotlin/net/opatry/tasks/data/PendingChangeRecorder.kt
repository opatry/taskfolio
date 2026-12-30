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
        pendingChangeDao.insert(
            task.change(Type.CreateTask, date).copy(
                parentTaskLocalId = task.parentTaskLocalId,
                parentTaskRemoteId = task.parentTaskLocalId?.let { taskDao.getById(it) }?.remoteId,
                title = task.title,
                notes = task.notes,
                dueDate = task.dueDate,
            )
        )
    }

    suspend fun recordTaskEdition(initialTask: TaskEntity, editedTask: TaskEntity, date: Instant) {
        val isUnchanged = initialTask.title == editedTask.title
                && initialTask.notes == editedTask.notes
                && initialTask.dueDate == editedTask.dueDate
        if (isUnchanged) return
        pendingChangeDao.insert(
            initialTask.change(Type.EditTask, date).copy(
                title = editedTask.title,
                notes = editedTask.notes,
                dueDate = editedTask.dueDate,
                baseTitle = initialTask.title,
                baseNotes = initialTask.notes,
                baseDueDate = initialTask.dueDate,
            )
        )
    }

    suspend fun recordTaskCompletion(task: TaskEntity, isCompleted: Boolean, date: Instant) {
        pendingChangeDao.insert(task.change(Type.SetTaskCompletion, date).copy(isCompleted = isCompleted))
    }

    /** @param initialTask The task as it was before the move. */
    suspend fun recordTaskMove(
        initialTask: TaskEntity,
        parentTask: TaskEntity?,
        previousTask: TaskEntity?,
        destinationTaskList: TaskListEntity?,
        date: Instant,
    ) {
        pendingChangeDao.insert(
            initialTask.change(Type.MoveTask, date).copy(
                parentTaskLocalId = parentTask?.id,
                parentTaskRemoteId = parentTask?.remoteId,
                previousTaskLocalId = previousTask?.id,
                previousTaskRemoteId = previousTask?.remoteId,
                destinationTaskListLocalId = destinationTaskList?.id,
                destinationTaskListRemoteId = destinationTaskList?.remoteId,
            )
        )
    }

    suspend fun recordTaskDeletion(task: TaskEntity, date: Instant) {
        pendingChangeDao.insert(task.change(Type.DeleteTask, date))
    }

    /** Records the creation of what only exists locally without being tracked, such as data prior to pending changes. */
    suspend fun recordMissingCreations() {
        val pendingCreations = pendingChangeDao.getAll()
        val pendingTaskListIds = pendingCreations.filter { it.type == Type.CreateTaskList }.map { it.taskListLocalId }.toSet()
        val pendingTaskIds = pendingCreations.filter { it.type == Type.CreateTask }.map { it.taskLocalId }.toSet()

        taskListDao.getLocalOnlyTaskLists()
            .filterNot { it.id in pendingTaskListIds }
            .forEach { recordTaskListCreation(it, it.lastUpdateDate) }

        val missingTasks = taskListDao.getAll()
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
        type = type,
        date = date,
        taskListLocalId = id,
        taskListRemoteId = remoteId,
    )

    private suspend fun TaskEntity.change(type: Type, date: Instant) = PendingChangeEntity(
        type = type,
        date = date,
        taskListLocalId = parentListLocalId,
        taskListRemoteId = taskListDao.getById(parentListLocalId)?.remoteId,
        taskLocalId = id,
        taskRemoteId = remoteId,
    )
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
