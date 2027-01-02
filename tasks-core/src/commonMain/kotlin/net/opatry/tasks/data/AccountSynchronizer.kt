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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import net.opatry.google.tasks.TasksApiException
import net.opatry.google.tasks.listAll
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.data.entity.PendingChangeEntity
import net.opatry.tasks.data.entity.PendingChangeEntity.Type
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.time.measureTime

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

/** The resource changed since it was read. */
private val TasksApiException.isOutdated: Boolean
    get() = errorResponse.error.code == 412

private val QuotaReasons = setOf("rateLimitExceeded", "userRateLimitExceeded", "quotaExceeded", "dailyLimitExceeded")

private val TasksApiException.isQuotaExceeded: Boolean
    get() = when (errorResponse.error.code) {
        429 -> true
        403 -> errorResponse.error.errors.any { it.reason in QuotaReasons }
        else -> false
    }

/** Local data doesn't comply with Google Tasks limits, such as a too long title. */
private class InvalidChangeException(cause: IllegalArgumentException) : Exception(cause)

private fun <R> validate(createResource: () -> R): R = try {
    createResource()
} catch (e: IllegalArgumentException) {
    throw InvalidChangeException(e)
}

/** What a change is about doesn't exist for the current account: deleted, or belonging to another account. */
private class MissingResourceException(cause: TasksApiException) : Exception(cause)

private const val MAX_CONSECUTIVE_FAILURES = 3

/** How many times in a row a task is read then updated, when it keeps changing remotely in between. */
private const val MAX_UPDATE_ATTEMPTS = 3

private val AttemptPeriods = listOf(1.minutes, 2.minutes, 5.minutes, 10.minutes)

/** @param failureCount number of failures in a row, starting from 1. */
private fun attemptPeriod(failureCount: Int) = AttemptPeriods[(failureCount - 1).coerceAtMost(AttemptPeriods.lastIndex)]

/** Google Tasks doesn't document how many requests it accepts at once, too many would suspend all exchanges for a while. */
private const val MAX_PARALLEL_FETCHES = 4

/** Task lists to fetch even if they don't seem to have changed. */
internal data class FetchRequest(
    val shouldFetchAll: Boolean = false,
    val taskListIds: Set<Long> = emptySet(),
) {
    operator fun plus(other: FetchRequest) = FetchRequest(
        shouldFetchAll = shouldFetchAll || other.shouldFetchAll,
        taskListIds = taskListIds + other.taskListIds,
    )
}

/**
 * Reconciles local data of an account with Google Tasks.
 *
 * Local changes are sent first, in order. Remote data is only fetched once there is none left to send,
 * so that it can safely replace local data.
 * Changes refused by Google Tasks, or failing too many times, are set aside to not block others. Data they are about
 * isn't replaced by remote one.
 * Nothing is exchanged for a while when Google Tasks receives too many requests.
 * There is a single exchange with Google Tasks at a time, the ongoing one takes care of changes made in the meantime.
 */
internal class AccountSynchronizer(
    private val accountId: Long,
    private val logger: Logger,
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val pendingChangeDao: PendingChangeDao,
    private val pendingChangeRecorder: PendingChangeRecorder,
    private val transactionRunner: TransactionRunner,
    private val accountConnector: AccountConnector,
    private val nowProvider: NowProvider,
    private val onIssue: (SyncIssue) -> Unit,
) {
    private val taskListsApi by lazy { accountConnector.getTaskListsApi(accountId) }
    private val tasksApi by lazy { accountConnector.getTasksApi(accountId) }

    private val mutex = Mutex()
    private val isSendRequested = MutableStateFlow(false)
    private val fetchRequest = MutableStateFlow<FetchRequest?>(null)

    /**
     * ETag of task lists when their tasks were last fetched, by local id. Tasks have to be fetched when it's missing.
     * It changes along with tasks, except when only their title, notes or dates are edited.
     */
    private val fetchedETags = mutableMapOf<Long, String>()

    private val _hasFetchedAllTasks = MutableStateFlow(false)

    /** Whether a fetch got the tasks of every task list since the account was set, before that local tasks may be missing. */
    val hasFetchedAllTasks = _hasFetchedAllTasks.asStateFlow()

    // all are only modified by the ongoing exchange
    private var quotaFailureCount = 0
    private val nextExchangeDate = MutableStateFlow<Instant?>(null)

    /**
     * Sends local changes, then fetches what is requested.
     *
     * @param onTasksAvailable see [TaskSynchronizer.sync].
     */
    suspend fun sync(request: FetchRequest, onTasksAvailable: () -> Unit = {}) {
        requestFetch(request)
        var failure: Exception? = null
        processRequests(
            onFetchFailure = {
                // only the last one is thrown
                failure?.let { e -> logger.logError("Can't fetch tasks", e) }
                failure = it
            },
            onTasksAvailable = onTasksAvailable,
        )
        failure?.let { throw it }
    }

    private fun requestFetch(request: FetchRequest) = fetchRequest.update { it?.plus(request) ?: request }

    /** Sends local changes if possible, remaining ones are sent at next call or next [sync]. */
    suspend fun sendPendingChanges() {
        // fetch might happen on behalf of an interleaved sync, its failure is unrelated to local changes
        processRequests(onFetchFailure = { logger.logError("Can't fetch tasks", it) })
    }

    /** Runs [block] while nothing is being exchanged for this account, then considers that nothing was fetched yet. */
    suspend fun <R> reset(block: suspend () -> R): R = mutex.withLock {
        block().also {
            fetchedETags.clear()
            _hasFetchedAllTasks.value = false
        }
    }

    private suspend fun processRequests(
        onFetchFailure: (Exception) -> Unit,
        onTasksAvailable: () -> Unit = {},
    ) {
        isSendRequested.value = true
        // requests are checked again once unlocked, one could have been made right before
        while (isSendRequested.value && canExchange() && mutex.tryLock()) {
            try {
                isSendRequested.value = false
                // signed out, or Google doesn't accept its credentials anymore
                if (!accountConnector.isConnected(accountId)) continue
                nextExchangeDate.value = null
                val request = fetchRequest.getAndUpdate { null }
                if (request != null) {
                    if (request.shouldFetchAll) {
                        fetchedETags.clear()
                    }
                    fetchedETags -= request.taskListIds
                    transactionRunner.runInTransaction { pendingChangeRecorder.recordMissingCreations(accountId) }
                }
                if (sendAll() && request != null && !fetchAll(onFetchFailure, onTasksAvailable)) {
                    // what remains to be fetched is known
                    requestFetch(FetchRequest())
                    isSendRequested.value = true
                }
                if (nextExchangeDate.value == null) {
                    quotaFailureCount = 0
                }
            } finally {
                mutex.unlock()
            }
        }
    }

    private fun canExchange(): Boolean = nextExchangeDate.value?.let { it <= nowProvider.now() } ?: true

    private fun onQuotaExceeded() {
        quotaFailureCount++
        nextExchangeDate.value = nowProvider.now() + attemptPeriod(quotaFailureCount)
    }

    // region Send local changes

    /** @return `false` if Google Tasks can't be reached for now, `true` if there is nothing left to send except changes set aside. */
    private suspend fun sendAll(): Boolean {
        while (true) {
            val changes = pendingChangeDao.getAll(accountId)
            val uselessChanges = changes.findUselessChanges()
            if (uselessChanges.isNotEmpty()) {
                pendingChangeDao.delete(uselessChanges.map(PendingChangeEntity::id))
                continue
            }

            val change = changes.findNextToSend(nowProvider.now()) ?: return true
            // local data might have to be restored if it's refused
            fetchedETags -= setOfNotNull(change.taskListLocalId, change.destinationTaskListLocalId)
            try {
                withContext(Dispatchers.IO) {
                    sendOrRelocate(change, changes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TasksApiException) {
                logger.logError("Can't send ${change.type}", e)
                if (e.errorResponse.error.code < 500) {
                    clearAttempt(change)
                }
                when {
                    e.isRejection -> reject(change, changes, isMissing = e.errorResponse.error.code == 404)
                    e.isQuotaExceeded -> {
                        onQuotaExceeded()
                        return false
                    }

                    e.errorResponse.error.code >= 500 -> if (!setAsideOnFailure(change, changes)) return false
                    else -> return false
                }
            } catch (_: MissingResourceException) {
                logger.logInfo("Can't send ${change.type}, it's about something missing remotely")
                reject(change, changes, isMissing = true)
            } catch (e: InvalidChangeException) {
                logger.logError("Can't send ${change.type}, it's invalid", e)
                reject(change, changes, isMissing = false)
            } catch (e: SerializationException) {
                logger.logError("Can't read the response to ${change.type}", e)
                // unreadable response, most likely an error page
                if (!setAsideOnFailure(change, changes)) return false
            } catch (e: UnresolvedAddressException) {
                logger.logError("Can't send ${change.type}", e)
                // no network
                clearAttempt(change)
                return false
            } catch (e: Exception) {
                logger.logError("Can't send ${change.type}", e)
                // most likely no network
                return false
            }
        }
    }

    /** @param isMissing what the change is about doesn't exist remotely anymore. */
    private suspend fun reject(change: PendingChangeEntity, changes: List<PendingChangeEntity>, isMissing: Boolean) {
        val editions = changes.filter { it.type == change.type && it.taskLocalId == change.taskLocalId && it.taskListLocalId == change.taskListLocalId }
        // content is kept, user can then fix it
        when (change.type) {
            Type.CreateTaskList, Type.CreateTask -> pendingChangeDao.reject(listOf(change.id))
            Type.RenameTaskList, Type.EditTask -> if (isMissing) {
                // deletion wins
                pendingChangeDao.delete(editions.map(PendingChangeEntity::id))
            } else {
                pendingChangeDao.reject(editions.map(PendingChangeEntity::id))
            }

            Type.DeleteTaskList, Type.SetTaskCompletion, Type.MoveTask, Type.DeleteTask -> pendingChangeDao.delete(listOf(change.id))
        }
        if (!isMissing) {
            onIssue(SyncIssue.ChangeRejected)
        }
    }

    /** @return `false` if the change should be sent again first, it might be a temporary failure. */
    private suspend fun setAsideOnFailure(change: PendingChangeEntity, changes: List<PendingChangeEntity>): Boolean {
        val failureCount = change.failureCount + 1
        val extraFailures = failureCount - MAX_CONSECUTIVE_FAILURES
        val nextAttemptDate = if (extraFailures >= 0) {
            nowProvider.now() + attemptPeriod(extraFailures + 1)
        } else {
            null
        }
        pendingChangeDao.setFailure(change.id, failureCount, nextAttemptDate)
        if (extraFailures == 0 && changes.none { it.nextAttemptDate != null }) {
            onIssue(SyncIssue.ChangeDelayed)
        }
        return nextAttemptDate != null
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

    /** A task might be in another task list than expected: moved remotely, or along with its parent. */
    private suspend fun sendOrRelocate(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        try {
            send(change, changes)
        } catch (e: TasksApiException) {
            // the error isn't always a 404 when it belongs to another account
            if (!e.isRejection) throw e
            val taskRemoteId = change.taskRemoteId
            if (taskRemoteId == null) {
                val isAboutTaskList = change.type == Type.RenameTaskList || change.type == Type.DeleteTaskList
                if (isAboutTaskList && change.taskListRemoteId?.let { isTaskListMissing(it) } == true) {
                    throw MissingResourceException(e)
                }
                throw e
            }
            val taskListRemoteId = findTaskListOf(taskRemoteId, change.taskListRemoteId, changes)
            when (taskListRemoteId) {
                null -> throw MissingResourceException(e)
                change.taskListRemoteId -> throw e
                // already moved, the response was lost
                change.destinationTaskListRemoteId -> onTaskSent(
                    listOf(change),
                    tasksApi.get(taskListRemoteId, taskRemoteId),
                    taskListRemoteId,
                )
                // will be sent again right away
                else -> pendingChangeDao.update(change.copy(taskListRemoteId = taskListRemoteId))
            }
        }
    }

    private suspend fun isTaskListMissing(taskListRemoteId: String): Boolean = try {
        taskListsApi.get(taskListRemoteId)
        false
    } catch (e: TasksApiException) {
        if (!e.isRejection) throw e
        true
    }

    private suspend fun findTaskListOf(
        taskRemoteId: String,
        expectedTaskListRemoteId: String?,
        changes: List<PendingChangeEntity>,
    ): String? {
        val taskListRemoteIds = listOf(expectedTaskListRemoteId) +
                taskListDao.getAll(accountId).map(TaskListEntity::remoteId) +
                changes.map(PendingChangeEntity::destinationTaskListRemoteId)
        return taskListRemoteIds.filterNotNull().distinct().firstOrNull { taskListRemoteId ->
            try {
                tasksApi.get(taskListRemoteId, taskRemoteId)
                true
            } catch (e: TasksApiException) {
                if (!e.isRejection) throw e
                false
            }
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
        val createdTaskList = if (change.isAttempted) findCreatedTaskList(change, changes) else null
        val remoteTaskList = createdTaskList ?: run {
            val renamings = changes.filter { it.type == Type.RenameTaskList && it.taskListLocalId == change.taskListLocalId }
            val title = (renamings.lastOrNull() ?: change).title
            val taskList = validate { TaskList(title) }
            // keep what is sent, it's needed to recognize it later
            transactionRunner.runInTransaction {
                pendingChangeDao.update(change.copy(title = title, isAttempted = true, isRejected = false))
                pendingChangeDao.delete(renamings.map(PendingChangeEntity::id))
            }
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
            .filter { it.isCreatedBy(change) && taskListDao.getByRemoteId(accountId, it.id) == null }
            .firstOrNull { taskList -> changes.none { it.taskListRemoteId == taskList.id } }

    private suspend fun sendTaskCreation(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        val initialTaskListRemoteId = change.taskListRemoteId ?: return pendingChangeDao.delete(listOf(change.id))
        // the parent might have been moved since a previous failure
        val taskListRemoteId = change.parentTaskRemoteId
            ?.takeIf { change.failureCount > 0 || change.isAttempted }
            ?.let { findTaskListOf(it, initialTaskListRemoteId, changes) }
            ?: initialTaskListRemoteId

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
        val task = validate {
            Task(
                title = content.title,
                notes = content.notes,
                dueDate = content.dueDate,
                deadline = content.deadline.toDeadline(),
            )
        }
        // keep what is sent, it's needed to recognize it later
        transactionRunner.runInTransaction {
            pendingChangeDao.update(
                change.copy(
                    title = content.title,
                    notes = content.notes,
                    dueDate = content.dueDate,
                    deadline = content.deadline,
                    isAttempted = true,
                    isRejected = false,
                )
            )
            pendingChangeDao.delete(editions.map(PendingChangeEntity::id))
        }

        val (remoteTask, finalTaskListRemoteId) = withDefaultTaskListFallback(taskListRemoteId) {
            insertTopLevelOnRejection(it, task, change.parentTaskRemoteId)
        }
        onTaskSent(listOf(change), remoteTask, finalTaskListRemoteId)
    }

    /** When a task list was deleted remotely, or belongs to another account, its new tasks go to the default one to not lose them. */
    private suspend fun <R> withDefaultTaskListFallback(taskListRemoteId: String, request: suspend (String) -> R): Pair<R, String> = try {
        request(taskListRemoteId) to taskListRemoteId
    } catch (e: TasksApiException) {
        if (!e.isRejection || !isTaskListMissing(taskListRemoteId)) throw e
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
            .filter { it.isCreatedBy(change) && taskDao.getByRemoteId(accountId, it.id) == null }
            .filterNot { task -> changes.any { it.taskRemoteId == task.id } }
        // the parent task might have been deleted remotely, the task is then created as a top level one
        return remoteTasks.firstOrNull { it.parent == change.parentTaskRemoteId }
            ?: remoteTasks.firstOrNull { it.parent == null }
    }

    private fun TaskList.isCreatedBy(change: PendingChangeEntity) = title.trim() == change.title.trim()

    private fun Task.isCreatedBy(change: PendingChangeEntity) = title.trim() == change.title.trim()
            && notes.orEmpty().trim() == change.notes.trim()
            && dueDate == change.dueDate
            && deadline.toLocalDate() == change.deadline

    private suspend fun insertTopLevelOnRejection(taskListRemoteId: String, task: Task, parentTaskRemoteId: String?): Task = try {
        tasksApi.insert(taskListRemoteId, task, parentTaskRemoteId)
    } catch (e: TasksApiException) {
        if (parentTaskRemoteId == null || !e.isRejection) throw e
        tasksApi.insert(taskListRemoteId, task)
    }

    private suspend fun sendTaskEdition(change: PendingChangeEntity, changes: List<PendingChangeEntity>) {
        val editions = changes.filter { it.type == Type.EditTask && it.taskLocalId == change.taskLocalId }
        val lastEdition = editions.last()
        // otherwise, the remote one is kept: it's unknown to changes made before deadlines were supported
        val isDeadlineEdited = lastEdition.deadline != change.baseDeadline

        fun edit(remoteTask: Task): Task? {
            fun hasContent(title: String, notes: String, dueDate: Instant?, deadline: LocalDate?) = remoteTask.title == title
                    && remoteTask.notes.orEmpty() == notes
                    && remoteTask.dueDate == dueDate
                    && (!isDeadlineEdited || remoteTask.deadline.toLocalDate() == deadline)

            val isEditedRemotely = !hasContent(change.baseTitle, change.baseNotes, change.baseDueDate, change.baseDeadline)
            return when {
                hasContent(lastEdition.title, lastEdition.notes, lastEdition.dueDate, lastEdition.deadline) -> null
                isEditedRemotely && remoteTask.updatedDate > lastEdition.date -> null
                else -> remoteTask.copy(
                    title = lastEdition.title,
                    notes = lastEdition.notes,
                    dueDate = lastEdition.dueDate,
                    deadline = if (isDeadlineEdited) lastEdition.deadline.toDeadline() else remoteTask.deadline,
                )
            }
        }

        try {
            updateRemoteTask(editions, ::edit)
        } catch (e: TasksApiException) {
            val mightBeDeadline = e.isRejection && e.errorResponse.error.code != 404 && isDeadlineEdited && lastEdition.deadline != null
            if (!mightBeDeadline) throw e
            // recurring tasks can't have any, and nothing tells which ones are: if all the rest is accepted, that was it
            updateRemoteTask(editions) { remoteTask ->
                edit(remoteTask)
                    ?.copy(deadline = remoteTask.deadline)
                    ?.takeIf {
                        it.title != remoteTask.title || it.notes.orEmpty() != remoteTask.notes.orEmpty() || it.dueDate != remoteTask.dueDate
                    }
            }
            dropDeadline(lastEdition, change.baseDeadline)
            onIssue(SyncIssue.DeadlineRejected)
        }
    }

    /** The local task isn't replaced by the remote one as long as there are other changes to send. */
    private suspend fun dropDeadline(edition: PendingChangeEntity, initialDeadline: LocalDate?) {
        transactionRunner.runInTransaction {
            val taskEntity = edition.taskLocalId?.let { taskDao.getById(it) }
            if (taskEntity != null && taskEntity.deadline == edition.deadline) {
                taskDao.upsert(taskEntity.copy(deadline = initialDeadline))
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
     * If the task is changed or deleted remotely in the meantime, the update is refused: start again from its new state.
     *
     * @param update gives the task to send, or `null` if there is nothing to change.
     */
    private suspend fun updateRemoteTask(changes: List<PendingChangeEntity>, update: (Task) -> Task?) {
        repeat(MAX_UPDATE_ATTEMPTS - 1) {
            try {
                return tryUpdateRemoteTask(changes, update)
            } catch (e: TasksApiException) {
                if (!e.isOutdated) throw e
            }
        }
        // if it's still outdated, the change is kept for the next sync
        tryUpdateRemoteTask(changes, update)
    }

    private suspend fun tryUpdateRemoteTask(changes: List<PendingChangeEntity>, update: (Task) -> Task?) {
        val taskListRemoteId = changes.first().taskListRemoteId
        val taskRemoteId = changes.first().taskRemoteId
        val remoteTask = if (taskListRemoteId != null && taskRemoteId != null) tasksApi.get(taskListRemoteId, taskRemoteId) else null
        // updating a deleted task would restore it
        if (taskListRemoteId == null || taskRemoteId == null || remoteTask == null || remoteTask.isDeleted) {
            pendingChangeDao.delete(changes.map(PendingChangeEntity::id))
            return
        }
        val updatedTask = update(remoteTask)
            ?.let { tasksApi.update(taskListRemoteId, taskRemoteId, it, ifMatch = remoteTask.etag.ifEmpty { null }) }
            ?: remoteTask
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
                if (pendingChangeDao.hasAny(accountId)) {
                    taskListEntity.copy(remoteId = remoteTaskList.id, etag = remoteTaskList.etag)
                } else {
                    remoteTaskList.asTaskListEntity(accountId, taskListId, taskListEntity.sorting)
                }
            )
        }
    }

    private suspend fun onTaskSent(sentChanges: List<PendingChangeEntity>, remoteTask: Task, taskListRemoteId: String) {
        transactionRunner.runInTransaction {
            pendingChangeDao.delete(sentChanges.map(PendingChangeEntity::id))

            val sentChange = sentChanges.first()
            val taskId = requireNotNull(sentChange.taskLocalId) { "Task change without any task" }
            val taskListId = taskListDao.getByRemoteId(accountId, taskListRemoteId)?.id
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
                if (pendingChangeDao.hasAny(accountId)) {
                    // keep what remaining changes are about
                    taskEntity.copy(remoteId = remoteTask.id, etag = remoteTask.etag)
                } else {
                    val parentTaskEntity = remoteTask.parent?.let { taskDao.getByRemoteId(accountId, it) }
                    remoteTask.asTaskEntity(taskListId ?: taskEntity.parentListLocalId, taskId, parentTaskEntity?.id)
                }
            )
        }
    }

    private suspend fun updatePendingChanges(update: (PendingChangeEntity) -> PendingChangeEntity) {
        val updatedChanges = pendingChangeDao.getAll(accountId).mapNotNull { change -> update(change).takeIf { it != change } }
        pendingChangeDao.updateAll(updatedChanges)
    }

    // endregion

    // region Fetch remote data

    /**
     * Fetches task lists, and tasks of the ones which changed since last time.
     *
     * @return `false` if interrupted by a local change, which would have been replaced by outdated remote data.
     */
    private suspend fun fetchAll(onFailure: (Exception) -> Unit, onTasksAvailable: () -> Unit): Boolean {
        val start = TimeSource.Monotonic.markNow()
        val changesSetAside = pendingChangeDao.getAll(accountId).map(PendingChangeEntity::id).toSet()
        val remoteTaskLists = try {
            withContext(Dispatchers.IO) {
                taskListsApi.listAll()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.logError("Can't fetch task lists", e)
            if (e is TasksApiException && e.isQuotaExceeded) {
                onQuotaExceeded()
            }
            // otherwise, most likely no internet, can't fetch data, nothing to sync
            return true
        }

        val taskListIds = mutableMapOf<Long, String>()
        val areTaskListsApplied = applyUnlessLocallyChanged(changesSetAside) {
            val pendingChanges = pendingChangeDao.getAll(accountId)
            val deletedRemoteIds = pendingChanges.filter { it.type == Type.DeleteTaskList }.map { it.taskListRemoteId }
            val renamedIds = pendingChanges.filter { it.type == Type.RenameTaskList }.map { it.taskListLocalId }
            // FIXME suboptimal
            //  - check no update, and ignore/filter
            remoteTaskLists.forEach { remoteTaskList ->
                if (remoteTaskList.id in deletedRemoteIds) return@forEach
                val existingEntity = taskListDao.getByRemoteId(accountId, remoteTaskList.id)
                if (existingEntity != null && existingEntity.id in renamedIds) {
                    taskListIds[existingEntity.id] = remoteTaskList.id
                    return@forEach
                }
                if (existingEntity == null && pendingChanges.any { it.isAttempted && it.type == Type.CreateTaskList && remoteTaskList.isCreatedBy(it) }) {
                    return@forEach
                }
                val updatedEntity = remoteTaskList.asTaskListEntity(accountId, existingEntity?.id, existingEntity?.sorting ?: TaskListEntity.Sorting.UserDefined)
                val finalLocalId = taskListDao.upsert(updatedEntity)
                taskListIds[finalLocalId] = remoteTaskList.id
            }
            taskListDao.deleteStaleTaskLists(accountId, remoteTaskLists.map(TaskList::id))
        }
        if (!areTaskListsApplied) return false

        val taskListsDuration = start.elapsedNow()

        val remoteTaskIds = mutableMapOf<Long, List<String>>()
        val etags = remoteTaskLists.associate { it.id to it.etag }
        val changedTaskLists = taskListIds.filter { (localListId, remoteListId) ->
            fetchedETags[localListId] != etags.getValue(remoteListId)
        }
        // tasks of these ones are still unknown, they come first to not be shown as empty for long
        val (unknownTaskLists, knownTaskLists) = changedTaskLists.entries
            .map { (localListId, remoteListId) -> localListId to remoteListId }
            .partition { (localListId, _) -> taskDao.getTasks(localListId).isEmpty() }
        if (unknownTaskLists.isEmpty()) {
            onTasksAvailable()
        }
        var areAllTaskListsFetched = true
        var processedCount = 0
        var storageDuration = Duration.ZERO
        val outcome = fetchTasks(unknownTaskLists + knownTaskLists) { localListId, result ->
            result.onSuccess { remoteTasks ->
                var areTasksApplied = false
                storageDuration += measureTime {
                    areTasksApplied = applyUnlessLocallyChanged(changesSetAside) {
                        applyRemoteTasks(localListId, remoteTasks)
                    }
                }
                if (!areTasksApplied) return@fetchTasks FetchOutcome.LocallyChanged
                remoteTaskIds[localListId] = remoteTasks.map(Task::id)
            }.onFailure { e ->
                onFailure(e as Exception)
                if (e is TasksApiException && e.isQuotaExceeded) {
                    onQuotaExceeded()
                    return@fetchTasks FetchOutcome.QuotaExceeded
                }
                // don't prevent other lists from being synced
                areAllTaskListsFetched = false
            }
            processedCount++
            if (processedCount == unknownTaskLists.size) {
                onTasksAvailable()
            }
            FetchOutcome.Completed
        }
        if (changedTaskLists.isNotEmpty()) {
            logger.logInfo(
                "Fetched tasks of ${remoteTaskIds.size}/${taskListIds.size} task lists in ${start.elapsedNow()}" +
                        " (task lists: $taskListsDuration, storage of tasks: $storageDuration)"
            )
        }
        when (outcome) {
            FetchOutcome.Completed -> Unit
            FetchOutcome.LocallyChanged -> return false
            FetchOutcome.QuotaExceeded -> return true
        }

        // once all lists are known, a task missing from its list might have been moved to another one
        return applyUnlessLocallyChanged(changesSetAside) {
            val changedTaskRemoteIds = getChangedTasks(pendingChangeDao.getAll(accountId)).mapNotNull(TaskEntity::remoteId)
            remoteTaskIds.forEach { (localListId, remoteIds) ->
                taskDao.deleteStaleTasks(localListId, remoteIds + changedTaskRemoteIds)
            }
            taskDao.deleteTasksWithoutTaskList(accountId, changedTaskRemoteIds)

            remoteTaskIds.keys.forEach { localListId ->
                fetchedETags[localListId] = etags.getValue(taskListIds.getValue(localListId))
            }
            if (areAllTaskListsFetched) {
                _hasFetchedAllTasks.value = true
            }
        }
    }

    private enum class FetchOutcome {
        Completed,
        LocallyChanged,
        QuotaExceeded,
    }

    /**
     * Downloads tasks of several [taskLists] at once, given as local id to remote id.
     *
     * @param process called for one task list at a time, in order. Remaining ones are given up unless it returns
     * [FetchOutcome.Completed].
     */
    private suspend fun fetchTasks(
        taskLists: List<Pair<Long, String>>,
        process: suspend (localListId: Long, result: Result<List<Task>>) -> FetchOutcome,
    ): FetchOutcome = coroutineScope {
        val semaphore = Semaphore(MAX_PARALLEL_FETCHES)
        val quotaFailure = MutableStateFlow<TasksApiException?>(null)
        val downloads = taskLists.map { (localListId, remoteListId) ->
            localListId to async(Dispatchers.IO) {
                semaphore.withPermit {
                    // insisting would only make it last longer
                    quotaFailure.value?.let { return@async Result.failure(it) }
                    // TODO deal with showDeleted, showHidden, etc.
                    // TODO updatedMin could be used to filter out unchanged tasks since last sync
                    //  /!\ this would impact the deleteStaleTasks logic
                    try {
                        Result.success(tasksApi.listAll(remoteListId, showHidden = true, showCompleted = true))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is TasksApiException && e.isQuotaExceeded) {
                            quotaFailure.value = e
                        }
                        Result.failure(e)
                    }
                }
            }
        }
        downloads.forEach { (localListId, download) ->
            val outcome = process(localListId, download.await())
            if (outcome != FetchOutcome.Completed) {
                coroutineContext.cancelChildren()
                return@coroutineScope outcome
            }
        }
        FetchOutcome.Completed
    }

    /** Tasks [pendingChanges] are about. */
    private suspend fun getChangedTasks(pendingChanges: List<PendingChangeEntity>): List<TaskEntity> =
        pendingChanges.flatMap { change ->
            val task = change.taskLocalId?.let { taskDao.getById(it) }
            when (change.type) {
                // also apply to subtasks
                Type.SetTaskCompletion, Type.MoveTask -> listOfNotNull(task) + task?.let { getDescendants(it.id) }.orEmpty()
                else -> listOfNotNull(task)
            }
        }

    /** Replaces local tasks by remote ones, except what changes set aside are about. Deleted tasks are left as is. */
    private suspend fun applyRemoteTasks(taskListId: Long, remoteTasks: List<Task>) {
        val pendingChanges = pendingChangeDao.getAll(accountId)
        val changedTaskIds = getChangedTasks(pendingChanges).map(TaskEntity::id).toSet()
        val ignoredRemoteIds = pendingChanges.filter { it.type == Type.DeleteTask }.mapNotNull { it.taskRemoteId }.toMutableSet()

        remoteTasks.parentsFirst().forEach { remoteTask ->
            if (remoteTask.id in ignoredRemoteIds || remoteTask.parent in ignoredRemoteIds) {
                ignoredRemoteIds += remoteTask.id
                return@forEach
            }
            val existingEntity = taskDao.getByRemoteId(accountId, remoteTask.id)
            if (existingEntity != null && existingEntity.id in changedTaskIds) return@forEach
            if (existingEntity == null && pendingChanges.any { it.isAttempted && it.type == Type.CreateTask && remoteTask.isCreatedBy(it) }) {
                return@forEach
            }
            val parentTaskEntity = remoteTask.parent?.let { taskDao.getByRemoteId(accountId, it) }
            taskDao.upsert(remoteTask.asTaskEntity(taskListId, existingEntity?.id, parentTaskEntity?.id))
        }
    }

    private suspend fun getDescendants(taskId: Long): List<TaskEntity> =
        taskDao.getSubTasks(taskId).flatMap { listOf(it) + getDescendants(it.id) }

    /** @param changesSetAside ids of changes [block] deals with. */
    private suspend fun applyUnlessLocallyChanged(
        changesSetAside: Set<Long>,
        block: suspend () -> Unit,
    ): Boolean = transactionRunner.runInTransaction {
        val canApply = pendingChangeDao.getAll(accountId).all { it.id in changesSetAside }
        if (canApply) {
            block()
        }
        canApply
    }

    // endregion
}
