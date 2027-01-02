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

package net.opatry.tasks.app.presentation

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import net.opatry.logging.Logger
import net.opatry.tasks.DoneTaskPosition
import net.opatry.tasks.TodoTaskPosition
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.SuccessfulAction
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.compareTo
import net.opatry.tasks.app.ui.TaskEvent
import net.opatry.tasks.data.SyncIssue
import net.opatry.tasks.data.TaskListSorting
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.model.TaskDataModel
import net.opatry.tasks.data.model.TaskListDataModel
import net.opatry.tasks.data.model.staleTaskIds
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private inline fun <reified T1, reified T2> List<*>.partitionByType(): Pair<List<T1>, List<T2>> {
    val first = mutableListOf<T1>()
    val second = mutableListOf<T2>()
    for (item in this) {
        when (item) {
            is T1 -> first.add(item)
            is T2 -> second.add(item)
        }
    }
    return first.toList() to second.toList()
}

private fun List<TaskUIModel.Todo>.groupByRange(rangeOf: (TaskUIModel) -> DateRange): Map<DateRange?, List<TaskUIModel.Todo>> =
    sortedWith { o1, o2 -> rangeOf(o1).compareTo(rangeOf(o2)) }
        .groupBy { task ->
            when (val range = rangeOf(task)) {
                // merge all overdue tasks to the same range
                is DateRange.Overdue -> DateRange.Overdue(LocalDate.fromEpochDays(0), -1)
                else -> range
            }
        }

fun TaskListDataModel.asTaskListUIModel(isSelected: Boolean = false, staleTaskIds: List<TaskId> = emptyList()): TaskListUIModel {
    // last completed first, their position can't be used, it's only based on completion date once hidden by Google Tasks
    val (completed, remaining) = tasks.partition(TaskDataModel::isCompleted)
    val tasksUIModels = (remaining + completed.sortedByDescending(TaskDataModel::completionDate)).map(TaskDataModel::asTaskUIModel)
    val (completedTasks, remainingTasks) = tasksUIModels.partitionByType<TaskUIModel.Done, TaskUIModel.Todo>()

    val taskGroups = when (sorting) {
        // no grouping
        TaskListSorting.Manual -> mapOf(null to remainingTasks)
        TaskListSorting.DueDate -> remainingTasks.groupByRange(TaskUIModel::dateRange)
        TaskListSorting.Deadline -> remainingTasks.groupByRange(TaskUIModel::deadlineRange)
        TaskListSorting.Title -> mapOf(null to remainingTasks)
    }

    return TaskListUIModel(
        id = TaskListId(id),
        title = title,
        remainingTasks = taskGroups.toMap(),
        completedTasks = completedTasks,
        sorting = sorting,
        canDelete = !isDefault,
        isSelected = isSelected,
        staleTaskIds = staleTaskIds,
    )
}

/** Hides [taskId] along with its subtasks, which are deleted alongside their parent. */
private fun TaskListDataModel.withoutTask(taskId: TaskId?): TaskListDataModel {
    if (taskId == null) return this
    val visibleTasks = mutableListOf<TaskDataModel>()
    // indent of the hidden task while its subtasks, always following it, are skipped
    var hiddenIndent: Int? = null
    for (task in tasks) {
        val indentOfHidden = hiddenIndent
        if (indentOfHidden != null && task.indent > indentOfHidden) continue
        hiddenIndent = null
        if (task.id == taskId.value) {
            hiddenIndent = task.indent
        } else {
            visibleTasks += task
        }
    }
    return copy(tasks = visibleTasks)
}

@VisibleForTesting
internal fun TaskDataModel.asTaskUIModel(): TaskUIModel {
    val dueDate = dueDate?.toLocalDateTime(TimeZone.UTC)?.date
    return if (isCompleted) {
        TaskUIModel.Done(
            id = TaskId(id),
            title = title,
            notes = notes,
            dueDate = dueDate,
            deadline = deadline,
            completionDate = requireNotNull(completionDate).toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date,
            position = DoneTaskPosition.fromPosition(position),
        )
    } else {
        val isFirstTask = position.toIntOrNull() == 0
        TaskUIModel.Todo(
            id = TaskId(id),
            title = title,
            notes = notes,
            dueDate = dueDate,
            deadline = deadline,
            position = TodoTaskPosition.fromPosition(position),
            indent = indent,
            canMoveToTop = indent == 0 && !isFirstTask,
            canUnindent = indent > 0,
            canIndent = indent == 0 && !isParentTask && !isFirstTask,
            canCreateSubTask = indent == 0,
        )
    }
}

/** How long the cleanup of a task list isn't offered anymore once the user asked for later. */
private val CleanupSnoozePeriod = DatePeriod(days = 30)

/** Everything isn't fetched again when coming back to the app before. */
private val FullRefreshMinPeriod = 1.minutes

/** Avoids a flickering progress indicator. */
private val RefreshMinDuration = 500.milliseconds

class TaskListsViewModel(
    private val logger: Logger,
    private val taskRepository: TaskRepository,
    private val cleanupSnoozeStorage: TaskCleanupSnoozeStorage,
    private val autoRefreshPeriod: Duration = 30.seconds,
    private val clock: Clock = Clock.System,
    private val undoTaskDeletionDelay: Duration = 5.seconds,
) : ViewModel() {
    private val _selectedTaskListId = MutableStateFlow<TaskListId?>(null)
    val selectedTaskListId = _selectedTaskListId.asStateFlow()

    /**
     * Deleted from the UI, but only sent to the repository once confirmed: until then it can be restored.
     * Only one deletion is pending at a time, a new one confirms the previous one.
     */
    private val _pendingTaskDeletion = MutableStateFlow<TaskId?>(null)
    val pendingTaskDeletion = _pendingTaskDeletion.asStateFlow()
    private var pendingTaskDeletionJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val taskLists: Flow<List<TaskListUIModel>> = combine(
        selectedTaskListId,
        taskRepository.getTaskLists(),
        pendingTaskDeletion,
        cleanupSnoozeStorage.snoozeDates,
    ) { selectedId, taskLists, pendingDeletion, snoozeDates ->
        val today = today()
        taskLists.map { taskList ->
            val visibleTaskList = taskList.withoutTask(pendingDeletion)
            val snoozeDate = snoozeDates[taskList.id]
            val isSnoozed = snoozeDate != null && today < snoozeDate + CleanupSnoozePeriod
            visibleTaskList.asTaskListUIModel(
                isSelected = taskList.id == selectedId?.value,
                staleTaskIds = if (isSnoozed) emptyList() else visibleTaskList.staleTaskIds(today).map(::TaskId),
            )
        }
    }.shareIn(viewModelScope, started = SharingStarted.Lazily, replay = 1)

    private val _cleanedUpTaskIds = MutableStateFlow<List<TaskId>>(emptyList())

    /** The tasks completed by the last cleanup, as long as it can be undone. */
    val cleanedUpTaskIds = _cleanedUpTaskIds.asStateFlow()

    private val _eventFlow = MutableSharedFlow<TaskEvent>()
    val eventFlow = _eventFlow.asSharedFlow()

    private val _successfulActions = MutableSharedFlow<SuccessfulAction>()
    val successfulActions = _successfulActions.asSharedFlow()

    private val autoRefreshIsEnabled = MutableStateFlow(false)
    private var autoRefreshJob: Job? = null

    @Volatile
    private var lastFullRefreshDate: Instant? = null

    @Volatile
    private var lastFullRefreshAccountId: Long? = null

    private val _isRefreshing = MutableStateFlow(false)

    /**
     * A refresh was explicitly asked by the user, or tasks are fetched for the first time since the app started.
     * It ends once no task list is missing its tasks, outdated ones are then updated silently.
     */
    val isRefreshing = _isRefreshing.asStateFlow()

    init {
        viewModelScope.launch {
            taskRepository.syncIssues.collect { issue ->
                _eventFlow.emit(
                    when (issue) {
                        SyncIssue.ChangeRejected -> TaskEvent.Error.Sync.ChangeRejected
                        SyncIssue.DeadlineRejected -> TaskEvent.Error.Sync.DeadlineRejected
                        SyncIssue.ChangeDelayed -> TaskEvent.Error.Sync.ChangeDelayed
                    }
                )
            }
        }
        viewModelScope.launch {
            taskRepository.activeAccountId.drop(1).collect { closeMissingTaskList() }
        }
    }

    /** The open task list belongs to the previous account, unless it was made without account and joined the first one. */
    private suspend fun closeMissingTaskList() {
        val selectedId = _selectedTaskListId.value ?: return
        if (taskRepository.getTaskLists().first().none { it.id == selectedId.value }) {
            _selectedTaskListId.compareAndSet(expect = selectedId, update = null)
            _scrollToTaskId.value = null
        }
    }

    fun enableAutoRefresh(enabled: Boolean) {
        autoRefreshIsEnabled.value = enabled
        if (enabled && autoRefreshJob == null) {
            autoRefreshJob = viewModelScope.launch(Dispatchers.Default) { autoRefresh() }
        }
    }

    /**
     * Single loop paused when auto refresh is disabled, syncs must never run in parallel.
     * An ongoing sync isn't interrupted, it could lose the response of a request already applied remotely.
     */
    private suspend fun autoRefresh() {
        while (true) {
            val isBack = !autoRefreshIsEnabled.value
            autoRefreshIsEnabled.first { isEnabled -> isEnabled }
            val openTaskListId = _selectedTaskListId.value
            val accountId = taskRepository.activeAccountId.first()
            val isAccountChanged = accountId != lastFullRefreshAccountId
            try {
                val lastFullRefreshDate = lastFullRefreshDate
                if (lastFullRefreshDate == null || isAccountChanged || (isBack && clock.now() - lastFullRefreshDate >= FullRefreshMinPeriod)) {
                    syncAll()
                } else if (isBack) {
                    // might be another account
                    showFirstFetch { onTasksAvailable -> taskRepository.syncChanges(openTaskListId?.value, onTasksAvailable) }
                } else {
                    taskRepository.syncChanges(openTaskListId?.value)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // most likely no network
                logger.logError("Error while syncing", e)
                // For now, do not notify user, it might flood the UI if network is unreachable
                // see #114 + #115
            }
            withTimeoutOrNull(autoRefreshPeriod) {
                val isPaused = autoRefreshIsEnabled.filter { isEnabled -> !isEnabled }
                val isTaskListOpened = _selectedTaskListId.filter { it != null && it != openTaskListId }
                val isAccountSwitched = taskRepository.activeAccountId.filter { it != accountId }
                merge(isPaused, isTaskListOpened, isAccountSwitched).first()
            }
        }
    }

    private suspend fun syncAll(onTasksAvailable: () -> Unit = {}) {
        lastFullRefreshDate = clock.now()
        lastFullRefreshAccountId = taskRepository.activeAccountId.first()
        showFirstFetch { onFirstTasksAvailable ->
            taskRepository.sync {
                onFirstTasksAvailable()
                onTasksAvailable()
            }
        }
    }

    private suspend fun showFirstFetch(sync: suspend (onTasksAvailable: () -> Unit) -> Unit) {
        // left to the refresh asked by the user if any
        val isShownHere = !taskRepository.hasFetchedAllTasks.first() && _isRefreshing.compareAndSet(expect = false, update = true)
        // only once, another refresh might be shown since then
        val isShown = MutableStateFlow(isShownHere)
        fun hide() {
            if (isShown.compareAndSet(expect = true, update = false)) {
                _isRefreshing.value = false
            }
        }
        try {
            sync(::hide)
        } finally {
            hide()
        }
    }

    /** Refreshes everything, does nothing when signed out. */
    fun refresh() {
        if (!_isRefreshing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch(Dispatchers.Default) {
            val areTasksAvailable = CompletableDeferred<Unit>()
            launch {
                try {
                    delay(RefreshMinDuration)
                    areTasksAvailable.await()
                } finally {
                    _isRefreshing.value = false
                }
            }
            try {
                if (autoRefreshIsEnabled.value) {
                    syncAll(onTasksAvailable = { areTasksAvailable.complete(Unit) })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // most likely no network, there is already a banner about it
                logger.logError("Error while refreshing", e)
            } finally {
                areTasksAvailable.complete(Unit)
            }
        }
    }

    fun selectTaskList(taskListId: TaskListId?) {
        viewModelScope.launch {
            _selectedTaskListId.value = taskListId
        }
    }

    private val _scrollToTaskId = MutableStateFlow<TaskId?>(null)

    /** The task the task list should scroll to, once it is shown. */
    val scrollToTaskId = _scrollToTaskId.asStateFlow()

    /** Opens the task list of a task, and asks for the task to be scrolled to. */
    fun openTask(taskListId: TaskListId, taskId: TaskId) {
        viewModelScope.launch {
            _selectedTaskListId.value = taskListId
            _scrollToTaskId.value = taskId
        }
    }

    fun onScrolledToTask() {
        _scrollToTaskId.value = null
    }

    fun createTaskList(title: String) {
        viewModelScope.launch {
            try {
                val taskListId = taskRepository.createTaskList(title)
                _selectedTaskListId.value = TaskListId(taskListId)
                _successfulActions.emit(SuccessfulAction.TaskListCreated)
            } catch (e: Exception) {
                logger.logError("Error while creating task list", e)
                _eventFlow.emit(TaskEvent.Error.TaskList.Create)
            }
        }
    }

    fun deleteTaskList(taskListId: TaskListId) {
        viewModelScope.launch {
            try {
                // TODO select the previous or next one if any
                if (_selectedTaskListId.value == taskListId) {
                    _selectedTaskListId.value = null
                }
                taskRepository.deleteTaskList(taskListId.value)
            } catch (e: Exception) {
                logger.logError("Error while deleting task list (${taskListId})", e)
                _eventFlow.emit(TaskEvent.Error.TaskList.Delete)
            }
        }
    }

    fun repairTaskList(taskListId: TaskListId) {
        viewModelScope.launch {
            try {
                taskRepository.repairTaskList(taskListId.value)
            } catch (e: Exception) {
                logger.logError("Error while repairing task list ($taskListId)", e)
                _eventFlow.emit(TaskEvent.Error.TaskList.Repair)
            }
        }
    }

    fun renameTaskList(taskListId: TaskListId, newTitle: String) {
        viewModelScope.launch {
            try {
                taskRepository.renameTaskList(taskListId.value, newTitle.trim())
            } catch (e: Exception) {
                logger.logError("Error while renaming task list ($taskListId)", e)
                _eventFlow.emit(TaskEvent.Error.TaskList.Rename)
            }
        }
    }

    fun clearTaskListCompletedTasks(taskListId: TaskListId) {
        viewModelScope.launch {
            try {
                taskRepository.clearTaskListCompletedTasks(taskListId.value)
            } catch (e: Exception) {
                logger.logError("Error while clearing completed tasks ($taskListId)", e)
                _eventFlow.emit(TaskEvent.Error.TaskList.ClearCompletedTasks)
            }
        }
    }

    fun sortBy(taskListId: TaskListId, sorting: TaskListSorting) {
        viewModelScope.launch {
            try {
                taskRepository.sortTasksBy(taskListId.value, sorting)
            } catch (e: Exception) {
                logger.logError("Error while sorting task list ($taskListId) by $sorting", e)
                _eventFlow.emit(TaskEvent.Error.TaskList.Sort)
            }
        }
    }

    fun createTask(
        taskListId: TaskListId,
        title: String,
        notes: String = "",
        dueDate: LocalDate? = null,
        deadline: LocalDate? = null,
    ) {
        viewModelScope.launch {
            try {
                _selectedTaskListId.value = taskListId
                taskRepository.createTask(taskListId.value, null, title, notes, dueDate?.atStartOfDayIn(TimeZone.UTC), deadline)
                _successfulActions.emit(SuccessfulAction.TaskCreated)
            } catch (e: Exception) {
                logger.logError("Error while creating task ($taskListId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Create)
            }
        }
    }

    fun createSubTask(
        taskListId: TaskListId,
        parentTaskId: TaskId,
        title: String,
        notes: String = "",
        dueDate: LocalDate? = null,
        deadline: LocalDate? = null,
    ) {
        viewModelScope.launch {
            try {
                taskRepository.createTask(
                    taskListId.value,
                    parentTaskId.value,
                    title,
                    notes,
                    dueDate?.atStartOfDayIn(TimeZone.UTC),
                    deadline,
                )
                _successfulActions.emit(SuccessfulAction.TaskCreated)
            } catch (e: Exception) {
                logger.logError("Error while creating sub task ($taskListId > ${parentTaskId})", e)
                _eventFlow.emit(TaskEvent.Error.Task.CreateChild)
            }
        }
    }

    /**
     * Hides the task until [confirmTaskDeletion] or [restoreTask]. Confirmed automatically after [undoTaskDeletionDelay]
     * in case the UI never does (e.g. left before the undo snackbar is dismissed).
     */
    fun deleteTask(taskId: TaskId) {
        confirmPendingTaskDeletion()
        _pendingTaskDeletion.update { taskId }
        pendingTaskDeletionJob = viewModelScope.launch {
            delay(undoTaskDeletionDelay)
            confirmTaskDeletion(taskId)
        }
    }

    /** To call when the deletion can't be undone anymore, if there is any. */
    fun confirmPendingTaskDeletion() {
        _pendingTaskDeletion.value?.let(::confirmTaskDeletion)
    }

    /** Sends the deletion to the repository, does nothing if [taskId] is no longer pending. */
    fun confirmTaskDeletion(taskId: TaskId) {
        if (!_pendingTaskDeletion.compareAndSet(expect = taskId, update = null)) return
        pendingTaskDeletionJob?.cancel()
        viewModelScope.launch {
            try {
                taskRepository.deleteTask(taskId.value)
            } catch (e: Exception) {
                logger.logError("Error while deleting task ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Delete)
            }
        }
    }

    /** Brings back a task pending deletion, nothing is sent to the repository. */
    fun restoreTask(taskId: TaskId) {
        if (!_pendingTaskDeletion.compareAndSet(expect = taskId, update = null)) return
        pendingTaskDeletionJob?.cancel()
    }

    fun toggleTaskCompletionState(taskId: TaskId) {
        viewModelScope.launch {
            try {
                val isCompleted = taskRepository.toggleTaskCompletionState(taskId.value)
                if (isCompleted) {
                    _successfulActions.emit(SuccessfulAction.TaskCompleted)
                }
            } catch (e: Exception) {
                logger.logError("Error while toggling task completion state ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.ToggleCompletionState)
            }
        }
    }

    private fun today(): LocalDate = clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

    /** Marks old tasks as completed, which can be undone with [undoTaskCleanup]. */
    fun cleanUpTasks(taskIds: List<TaskId>) {
        viewModelScope.launch {
            try {
                _cleanedUpTaskIds.value = taskRepository.completeTasks(taskIds.map(TaskId::value)).map(::TaskId)
            } catch (e: Exception) {
                logger.logError("Error while cleaning up tasks ($taskIds)", e)
                _eventFlow.emit(TaskEvent.Error.Task.ToggleCompletionState)
            }
        }
    }

    fun undoTaskCleanup() {
        val taskIds = _cleanedUpTaskIds.value
        dismissTaskCleanupUndo()
        viewModelScope.launch {
            try {
                taskRepository.reopenTasks(taskIds.map(TaskId::value))
            } catch (e: Exception) {
                logger.logError("Error while undoing the cleanup of tasks ($taskIds)", e)
                _eventFlow.emit(TaskEvent.Error.Task.ToggleCompletionState)
            }
        }
    }

    fun dismissTaskCleanupUndo() {
        _cleanedUpTaskIds.value = emptyList()
    }

    fun snoozeTaskCleanup(taskListId: TaskListId) {
        viewModelScope.launch {
            try {
                cleanupSnoozeStorage.snooze(taskListId.value, today())
            } catch (e: Exception) {
                logger.logError("Error while snoozing the cleanup of task list ($taskListId)", e)
            }
        }
    }

    fun updateTask(taskId: TaskId, title: String, notes: String, dueDate: LocalDate?, deadline: LocalDate?) {
        viewModelScope.launch {
            try {
                taskRepository.updateTask(
                    taskId.value,
                    title.trim(),
                    notes.trim(),
                    dueDate?.atStartOfDayIn(TimeZone.UTC),
                    deadline,
                )
            } catch (e: Exception) {
                logger.logError("Error while updating task ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Update)
            }
        }
    }

    fun updateTaskTitle(taskId: TaskId, title: String) {
        viewModelScope.launch {
            try {
                taskRepository.updateTaskTitle(taskId.value, title.trim())
            } catch (e: Exception) {
                logger.logError("Error while updating task title ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Update)
            }
        }
    }

    fun updateTaskNotes(taskId: TaskId, notes: String) {
        viewModelScope.launch {
            try {
                taskRepository.updateTaskNotes(taskId.value, notes.trim())
            } catch (e: Exception) {
                logger.logError("Error while updating task notes ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Update)
            }
        }
    }

    fun updateTaskDueDate(taskId: TaskId, dueDate: LocalDate?) {
        viewModelScope.launch {
            try {
                taskRepository.updateTaskDueDate(taskId.value, dueDate?.atStartOfDayIn(TimeZone.UTC))
            } catch (e: Exception) {
                logger.logError("Error while updating task due date ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Update)
            }
        }
    }

    fun updateTaskDeadline(taskId: TaskId, deadline: LocalDate?) {
        viewModelScope.launch {
            try {
                taskRepository.updateTaskDeadline(taskId.value, deadline)
            } catch (e: Exception) {
                logger.logError("Error while updating task deadline ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Update)
            }
        }
    }

    fun unindentTask(taskId: TaskId) {
        viewModelScope.launch {
            try {
                taskRepository.unindentTask(taskId.value)
            } catch (e: Exception) {
                logger.logError("Error while unindenting task ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Unindent)
            }
        }
    }

    fun indentTask(taskId: TaskId) {
        viewModelScope.launch {
            try {
                taskRepository.indentTask(taskId.value)
            } catch (e: Exception) {
                logger.logError("Error while indenting task ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Indent)
            }
        }
    }

    fun moveToTop(taskId: TaskId) {
        viewModelScope.launch {
            try {
                taskRepository.moveToTop(taskId.value)
            } catch (e: Exception) {
                logger.logError("Error while moving task to top ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Move)
            }
        }
    }

    fun moveTaskAfter(taskId: TaskId, previousTaskId: TaskId?, parentTaskId: TaskId?) {
        viewModelScope.launch {
            try {
                taskRepository.moveTaskAfter(taskId.value, previousTaskId?.value, parentTaskId?.value)
            } catch (e: Exception) {
                logger.logError("Error while moving task ($taskId) after ($previousTaskId) under ($parentTaskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Move)
            }
        }
    }

    fun moveToList(taskId: TaskId, targetTaskListId: TaskListId) {
        viewModelScope.launch {
            try {
                taskRepository.moveToList(taskId.value, targetTaskListId.value)
            } catch (e: Exception) {
                logger.logError("Error while moving task to list ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Move)
            }
        }
    }

    fun moveToNewList(taskId: TaskId, targetTaskListTitle: String) {
        viewModelScope.launch {
            try {
                taskRepository.moveToNewList(taskId.value, targetTaskListTitle.trim())
            } catch (e: Exception) {
                logger.logError("Error while moving task to new list ($taskId)", e)
                _eventFlow.emit(TaskEvent.Error.Task.Move)
            }
        }
    }
}
