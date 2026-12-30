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

import io.ktor.util.network.UnresolvedAddressException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import net.opatry.google.tasks.TaskListsApi
import net.opatry.google.tasks.TasksApi
import net.opatry.google.tasks.TasksApiException
import net.opatry.google.tasks.listAll
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import net.opatry.tasks.data.entity.PendingChangeEntity
import net.opatry.tasks.data.entity.PendingChangeEntity.Type
import net.opatry.tasks.data.entity.TaskListEntity
import kotlin.time.Instant

/** Sorts tasks so that a parent task always comes before its subtasks, API doesn't guarantee any order. */
private fun List<Task>.parentsFirst(): List<Task> {
    val taskIds = map(Task::id).toSet()
    val tasksByParent = groupBy { task -> task.parent?.takeIf(taskIds::contains) }
    fun flatten(parentId: String?): List<Task> = tasksByParent[parentId].orEmpty().flatMap { listOf(it) + flatten(it.id) }
    return flatten(null)
}

/** The resource doesn't exist (anymore), or the request is invalid: trying again would give the same result. */
private val TasksApiException.isRejection: Boolean
    get() = when (errorResponse.error.code) {
        400, 404 -> true
        // other reasons are about quota or authorization, it might work later
        403 -> errorResponse.error.errors.any { it.reason == "forbidden" }
        else -> false
    }

/** Local data doesn't comply with Google Tasks limits, such as a too long title. */
private class InvalidChangeException(cause: IllegalArgumentException) : Exception(cause)

private fun <R> validate(createResource: () -> R): R = try {
    createResource()
} catch (e: IllegalArgumentException) {
    throw InvalidChangeException(e)
}

/**
 * Reconciles local data with Google Tasks.
 *
 * Local changes are sent first, in order. Remote data is only fetched once there is none left,
 * so that it can safely replace local data.
 * There is a single exchange with Google Tasks at a time, the ongoing one takes care of changes made in the meantime.
 */
class TaskSynchronizer(
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val pendingChangeDao: PendingChangeDao,
    private val pendingChangeRecorder: PendingChangeRecorder,
    private val transactionRunner: TransactionRunner,
    private val taskListsApi: TaskListsApi,
    private val tasksApi: TasksApi,
) {
    private val mutex = Mutex()
    private val isSendRequested = MutableStateFlow(false)
    private val isFetchRequested = MutableStateFlow(false)

    suspend fun sync() {
        isFetchRequested.value = true
        var failure: Exception? = null
        processRequests { failure = it }
        failure?.let { throw it }
    }

    /** Sends local changes if possible, remaining ones are sent at next call or next [sync]. */
    suspend fun sendPendingChanges() {
        // fetch might happen on behalf of an interleaved sync, its failure is unrelated to local changes
        processRequests(onFetchFailure = {})
    }

    private suspend fun processRequests(onFetchFailure: (Exception) -> Unit) {
        isSendRequested.value = true
        // requests are checked again once unlocked, one could have been made right before
        while (isSendRequested.value && mutex.tryLock()) {
            try {
                isSendRequested.value = false
                val shouldFetch = isFetchRequested.getAndUpdate { false }
                if (shouldFetch) {
                    transactionRunner.runInTransaction(pendingChangeRecorder::recordMissingCreations)
                }
                if (sendAll() && shouldFetch && !fetchAll(onFetchFailure)) {
                    isFetchRequested.value = true
                    isSendRequested.value = true
                }
            } finally {
                mutex.unlock()
            }
        }
    }

    // region Send local changes

    /** @return `false` if some changes can't be sent for now. */
    private suspend fun sendAll(): Boolean {
        while (true) {
            val changes = pendingChangeDao.getAll()
            val uselessChanges = changes.findUselessChanges()
            if (uselessChanges.isNotEmpty()) {
                pendingChangeDao.delete(uselessChanges.map(PendingChangeEntity::id))
                continue
            }

            val change = changes.firstOrNull() ?: return true
            try {
                withContext(Dispatchers.IO) {
                    send(change, changes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TasksApiException) {
                if (e.errorResponse.error.code < 500) {
                    clearAttempt(change)
                }
                if (!e.isRejection) return false
                pendingChangeDao.delete(listOf(change.id))
            } catch (_: InvalidChangeException) {
                pendingChangeDao.delete(listOf(change.id))
            } catch (_: UnresolvedAddressException) {
                // no network
                clearAttempt(change)
                return false
            } catch (_: Exception) {
                // most likely no network
                return false
            }
        }
    }

    /**
     * The last attempt to send a creation didn't reach Google Tasks for sure.
     *
     * @param change The change prior to the attempt, there could already be an unknown outcome from a previous one.
     */
    private suspend fun clearAttempt(change: PendingChangeEntity) {
        if (!change.isAttempted) {
            pendingChangeDao.clearAttempt(change.id)
        }
    }

    private suspend fun send(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        when (change.type) {
            Type.CreateTaskList -> sendTaskListCreation(change, changes)
            Type.RenameTaskList -> sendTaskListRenaming(change, changes)
            Type.DeleteTaskList -> {
                change.taskListRemoteId?.let { taskListsApi.delete(it) }
                pendingChangeDao.delete(listOf(change.id))
            }

            Type.CreateTask -> sendTaskCreation(change, changes)
            Type.EditTask -> sendTaskEdition(change, changes)
            Type.SetTaskCompletion -> sendTaskCompletion(change)
            Type.MoveTask -> sendTaskMove(change)
            Type.DeleteTask -> {
                val taskListRemoteId = change.taskListRemoteId
                val taskRemoteId = change.taskRemoteId
                if (taskListRemoteId != null && taskRemoteId != null) {
                    tasksApi.delete(taskListRemoteId, taskRemoteId)
                }
                pendingChangeDao.delete(listOf(change.id))
            }
        }
    }

    private suspend fun sendTaskListCreation(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        val taskList = validate { TaskList(change.title) }
        val createdTaskList = if (change.isAttempted) findCreatedTaskList(change, changes) else null
        val remoteTaskList = createdTaskList ?: run {
            pendingChangeDao.update(change.copy(isAttempted = true))
            taskListsApi.insert(taskList)
        }
        onTaskListSent(listOf(change), remoteTaskList)
    }

    private suspend fun sendTaskListRenaming(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        val renamings = changes.filter { it.type == Type.RenameTaskList && it.taskListLocalId == change.taskListLocalId }
        val taskListRemoteId = change.taskListRemoteId ?: return pendingChangeDao.delete(renamings.map(PendingChangeEntity::id))

        val lastRenaming = renamings.last()
        val remoteTaskList = taskListsApi.get(taskListRemoteId)
        val isRenamedRemotely = remoteTaskList.title != change.baseTitle
        val updatedTaskList = when {
            remoteTaskList.title == lastRenaming.title -> remoteTaskList
            isRenamedRemotely && remoteTaskList.updatedDate > lastRenaming.date -> remoteTaskList
            else -> taskListsApi.update(taskListRemoteId, remoteTaskList.copy(title = lastRenaming.title))
        }
        onTaskListSent(renamings, updatedTaskList)
    }

    /** Ids can't be chosen, a task list unknown so far with the same title is the one already sent. */
    private suspend fun findCreatedTaskList(change: PendingChangeEntity, changes: List<PendingChangeEntity>): TaskList? =
        taskListsApi.listAll()
            .filter { it.title.trim() == change.title.trim() && taskListDao.getByRemoteId(it.id) == null }
            .firstOrNull { taskList -> changes.none { it.taskListRemoteId == taskList.id } }

    private suspend fun sendTaskCreation(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        val taskListRemoteId = change.taskListRemoteId ?: return pendingChangeDao.delete(listOf(change.id))

        if (change.isAttempted) {
            // following changes, if any, weren't part of what was sent
            val (createdTask, createdTaskListRemoteId) = withDefaultTaskListFallback(taskListRemoteId) {
                findCreatedTask(it, change, changes)
            }
            if (createdTask != null) {
                return onTaskSent(listOf(change), createdTask, createdTaskListRemoteId)
            }
            val uselessChanges = changes
                .map { if (it.id == change.id) it.copy(isAttempted = false) else it }
                .findUselessChanges()
            if (uselessChanges.any { it.id == change.id }) {
                return pendingChangeDao.delete(uselessChanges.map(PendingChangeEntity::id))
            }
        }

        val editions = changes.filter { it.type == Type.EditTask && it.taskLocalId == change.taskLocalId }
        val content = editions.lastOrNull() ?: change
        val task = validate { Task(title = content.title, notes = content.notes, dueDate = content.dueDate) }
        // keep what is sent, it's needed to recognize it later
        transactionRunner.runInTransaction {
            pendingChangeDao.update(
                change.copy(
                    title = content.title,
                    notes = content.notes,
                    dueDate = content.dueDate,
                    isAttempted = true,
                )
            )
            pendingChangeDao.delete(editions.map(PendingChangeEntity::id))
        }

        val (remoteTask, finalTaskListRemoteId) = withDefaultTaskListFallback(taskListRemoteId) {
            insertTopLevelOnRejection(it, task, change.parentTaskRemoteId)
        }
        onTaskSent(listOf(change), remoteTask, finalTaskListRemoteId)
    }

    /** When a task list was deleted remotely, its new tasks go to the default one to not lose them. */
    private suspend fun <R> withDefaultTaskListFallback(taskListRemoteId: String, request: suspend (String) -> R): Pair<R, String> = try {
        request(taskListRemoteId) to taskListRemoteId
    } catch (e: TasksApiException) {
        if (e.errorResponse.error.code != 404) throw e
        val defaultTaskListRemoteId = taskListsApi.default().id
        request(defaultTaskListRemoteId) to defaultTaskListRemoteId
    }

    /** Ids can't be chosen, a task unknown so far with the same content is the one already sent. */
    private suspend fun findCreatedTask(
        taskListRemoteId: String,
        change: PendingChangeEntity,
        changes: List<PendingChangeEntity>,
    ): Task? {
        val remoteTasks = tasksApi.listAll(taskListRemoteId, showHidden = true, showCompleted = true)
            .filter { it.isCreatedBy(change) && taskDao.getByRemoteId(it.id) == null }
            .filterNot { task -> changes.any { it.taskRemoteId == task.id } }
        // the parent task might have been deleted remotely, the task is then created as a top level one
        return remoteTasks.firstOrNull { it.parent == change.parentTaskRemoteId }
            ?: remoteTasks.firstOrNull { it.parent == null }
    }

    private fun Task.isCreatedBy(change: PendingChangeEntity) = title.trim() == change.title.trim()
            && notes.orEmpty().trim() == change.notes.trim()
            && dueDate == change.dueDate

    private suspend fun insertTopLevelOnRejection(taskListRemoteId: String, task: Task, parentTaskRemoteId: String?): Task = try {
        tasksApi.insert(taskListRemoteId, task, parentTaskRemoteId)
    } catch (e: TasksApiException) {
        if (parentTaskRemoteId == null || !e.isRejection) throw e
        tasksApi.insert(taskListRemoteId, task)
    }

    private suspend fun sendTaskEdition(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        val editions = changes.filter { it.type == Type.EditTask && it.taskLocalId == change.taskLocalId }
        updateRemoteTask(editions) { remoteTask ->
            val lastEdition = editions.last()
            fun hasContent(title: String, notes: String, dueDate: Instant?) =
                remoteTask.title == title && remoteTask.notes.orEmpty() == notes && remoteTask.dueDate == dueDate

            val isEditedRemotely = !hasContent(change.baseTitle, change.baseNotes, change.baseDueDate)
            when {
                hasContent(lastEdition.title, lastEdition.notes, lastEdition.dueDate) -> null
                isEditedRemotely && remoteTask.updatedDate > lastEdition.date -> null
                else -> remoteTask.copy(title = lastEdition.title, notes = lastEdition.notes, dueDate = lastEdition.dueDate)
            }
        }
    }

    private suspend fun sendTaskCompletion(change: PendingChangeEntity) {
        updateRemoteTask(listOf(change)) { remoteTask ->
            when (change.isCompleted) {
                remoteTask.isCompleted -> null
                true -> remoteTask.copy(status = Task.Status.Completed, completedDate = change.date)
                false -> remoteTask.copy(status = Task.Status.NeedsAction, completedDate = null)
            }
        }
    }

    /**
     * Updating a task replaces all its fields, use the remote ones as a basis to only modify those impacted by the change.
     *
     * @param update gives the task to send, or `null` if there is nothing to change.
     */
    private suspend fun updateRemoteTask(changes: List<PendingChangeEntity>, update: (Task) -> Task?) {
        val taskListRemoteId = changes.first().taskListRemoteId
        val taskRemoteId = changes.first().taskRemoteId
        val remoteTask = if (taskListRemoteId != null && taskRemoteId != null) tasksApi.get(taskListRemoteId, taskRemoteId) else null
        // updating a deleted task would restore it
        if (taskListRemoteId == null || taskRemoteId == null || remoteTask == null || remoteTask.isDeleted) {
            pendingChangeDao.delete(changes.map(PendingChangeEntity::id))
            return
        }
        val updatedTask = update(remoteTask)?.let { tasksApi.update(taskListRemoteId, taskRemoteId, it) } ?: remoteTask
        onTaskSent(changes, updatedTask, taskListRemoteId)
    }

    private suspend fun sendTaskMove(change: PendingChangeEntity) {
        val taskListRemoteId = change.taskListRemoteId
        val taskRemoteId = change.taskRemoteId
        val isDestinationMissing = change.destinationTaskListLocalId != null && change.destinationTaskListRemoteId == null
        if (taskListRemoteId == null || taskRemoteId == null || isDestinationMissing) {
            pendingChangeDao.delete(listOf(change.id))
            return
        }

        suspend fun move(parentTaskRemoteId: String?, previousTaskRemoteId: String?) = tasksApi.move(
            taskListId = taskListRemoteId,
            taskId = taskRemoteId,
            parentTaskId = parentTaskRemoteId,
            previousTaskId = previousTaskRemoteId,
            destinationTaskListId = change.destinationTaskListRemoteId,
        )

        // parent or previous task might have been deleted or moved remotely
        val placements = listOf(
            change.parentTaskRemoteId to change.previousTaskRemoteId,
            change.parentTaskRemoteId to null,
            null to null,
        ).distinct()
        placements.forEachIndexed { index, (parentTaskRemoteId, previousTaskRemoteId) ->
            try {
                val remoteTask = move(parentTaskRemoteId, previousTaskRemoteId)
                onTaskSent(listOf(change), remoteTask, change.destinationTaskListRemoteId ?: taskListRemoteId)
                return
            } catch (e: TasksApiException) {
                if (!e.isRejection || index == placements.lastIndex) throw e
            }
        }
    }

    private suspend fun onTaskListSent(sentChanges: List<PendingChangeEntity>, remoteTaskList: TaskList) {
        transactionRunner.runInTransaction {
            pendingChangeDao.delete(sentChanges.map(PendingChangeEntity::id))

            val taskListId = sentChanges.first().taskListLocalId
            updatePendingChanges { change ->
                change.copy(
                    taskListRemoteId = if (change.taskListLocalId == taskListId) {
                        remoteTaskList.id
                    } else {
                        change.taskListRemoteId
                    },
                    destinationTaskListRemoteId = if (change.destinationTaskListLocalId == taskListId) {
                        remoteTaskList.id
                    } else {
                        change.destinationTaskListRemoteId
                    },
                )
            }

            val taskListEntity = taskListDao.getById(taskListId) ?: return@runInTransaction
            taskListDao.upsert(
                if (pendingChangeDao.hasAny()) {
                    taskListEntity.copy(remoteId = remoteTaskList.id, etag = remoteTaskList.etag)
                } else {
                    remoteTaskList.asTaskListEntity(taskListId, taskListEntity.sorting)
                }
            )
        }
    }

    private suspend fun onTaskSent(sentChanges: List<PendingChangeEntity>, remoteTask: Task, taskListRemoteId: String) {
        transactionRunner.runInTransaction {
            pendingChangeDao.delete(sentChanges.map(PendingChangeEntity::id))

            val sentChange = sentChanges.first()
            val taskId = requireNotNull(sentChange.taskLocalId) { "Task change without any task" }
            val taskListId = taskListDao.getByRemoteId(taskListRemoteId)?.id
            // next changes expect the task to be in the initial task list, until it's moved
            var isRelocated = taskListRemoteId != (sentChange.destinationTaskListRemoteId ?: sentChange.taskListRemoteId)
            updatePendingChanges { change ->
                val isTaskChange = change.taskLocalId == taskId
                val shouldRelocate = isTaskChange && isRelocated
                if (isTaskChange && change.type == Type.MoveTask) {
                    isRelocated = false
                }
                change.copy(
                    taskListLocalId = if (shouldRelocate) taskListId ?: change.taskListLocalId else change.taskListLocalId,
                    taskListRemoteId = if (shouldRelocate) taskListRemoteId else change.taskListRemoteId,
                    taskRemoteId = if (isTaskChange) remoteTask.id else change.taskRemoteId,
                    parentTaskRemoteId = if (change.parentTaskLocalId == taskId) remoteTask.id else change.parentTaskRemoteId,
                    previousTaskRemoteId = if (change.previousTaskLocalId == taskId) remoteTask.id else change.previousTaskRemoteId,
                )
            }

            val taskEntity = taskDao.getById(taskId) ?: return@runInTransaction
            taskDao.upsert(
                if (pendingChangeDao.hasAny()) {
                    // keep what remaining changes are about
                    taskEntity.copy(remoteId = remoteTask.id, etag = remoteTask.etag)
                } else {
                    val parentTaskEntity = remoteTask.parent?.let { taskDao.getByRemoteId(it) }
                    remoteTask.asTaskEntity(taskListId ?: taskEntity.parentListLocalId, taskId, parentTaskEntity?.id)
                }
            )
        }
    }

    private suspend fun updatePendingChanges(update: (PendingChangeEntity) -> PendingChangeEntity) {
        val updatedChanges = pendingChangeDao.getAll().mapNotNull { change -> update(change).takeIf { it != change } }
        pendingChangeDao.updateAll(updatedChanges)
    }

    // endregion

    // region Fetch remote data

    /** @return `false` if interrupted by a local change, which would have been replaced by outdated remote data. */
    private suspend fun fetchAll(onFailure: (Exception) -> Unit): Boolean {
        val remoteTaskLists = try {
            withContext(Dispatchers.IO) {
                taskListsApi.listAll()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // most likely no internet, can't fetch data, nothing to sync
            return true
        }

        val taskListIds = mutableMapOf<Long, String>()
        val areTaskListsApplied = applyUnlessLocallyChanged {
            // FIXME suboptimal
            //  - check no update, and ignore/filter
            remoteTaskLists.forEach { remoteTaskList ->
                val existingEntity = taskListDao.getByRemoteId(remoteTaskList.id)
                val updatedEntity = remoteTaskList.asTaskListEntity(existingEntity?.id, existingEntity?.sorting ?: TaskListEntity.Sorting.UserDefined)
                val finalLocalId = taskListDao.upsert(updatedEntity)
                taskListIds[finalLocalId] = remoteTaskList.id
            }
            taskListDao.deleteStaleTaskLists(remoteTaskLists.map(TaskList::id))
        }
        if (!areTaskListsApplied) return false

        taskListIds.forEach { (localListId, remoteListId) ->
            // TODO deal with showDeleted, showHidden, etc.
            // TODO updatedMin could be used to filter out unchanged tasks since last sync
            //  /!\ this would impact the deleteStaleTasks logic
            val remoteTasks = try {
                withContext(Dispatchers.IO) {
                    tasksApi.listAll(remoteListId, showHidden = true, showCompleted = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // don't prevent other lists from being synced
                onFailure(e)
                return@forEach
            }
            val areTasksApplied = applyUnlessLocallyChanged {
                remoteTasks.parentsFirst().forEach { remoteTask ->
                    val existingEntity = taskDao.getByRemoteId(remoteTask.id)
                    val parentTaskEntity = remoteTask.parent?.let { taskDao.getByRemoteId(it) }
                    taskDao.upsert(remoteTask.asTaskEntity(localListId, existingEntity?.id, parentTaskEntity?.id))
                }
                taskDao.deleteStaleTasks(localListId, remoteTasks.map(Task::id))
            }
            if (!areTasksApplied) return false
        }
        return true
    }

    private suspend fun applyUnlessLocallyChanged(block: suspend () -> Unit): Boolean = transactionRunner.runInTransaction {
        val canApply = !pendingChangeDao.hasAny()
        if (canApply) {
            block()
        }
        canApply
    }

    // endregion
}
