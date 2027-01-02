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

package net.opatry.tasks.app.ui.screen

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlinx.serialization.builtins.nullable
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.currentDay
import net.opatry.tasks.app.ui.component.AppAnimatedContent
import net.opatry.tasks.app.ui.component.DueDateUpdate.Pick
import net.opatry.tasks.app.ui.component.DueDateUpdate.Reset
import net.opatry.tasks.app.ui.component.DueDateUpdate.Today
import net.opatry.tasks.app.ui.component.DueDateUpdate.Tomorrow
import net.opatry.tasks.app.ui.component.LoadingPane
import net.opatry.tasks.app.ui.component.NoTaskListSelectedEmptyState
import net.opatry.tasks.app.ui.component.TaskAction
import net.opatry.tasks.app.ui.component.TaskListEditMenuAction
import net.opatry.tasks.app.ui.component.TaskListScaffold
import net.opatry.tasks.app.ui.component.TaskListScrollStates
import net.opatry.tasks.app.ui.component.rememberTaskListScrollStates
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_list_pane_cleanup_done_snackbar
import net.opatry.tasks.resources.task_list_pane_task_deleted_snackbar
import net.opatry.tasks.resources.task_list_pane_task_deleted_undo_snackbar
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * @param isPaneVisible `false` once the pane is leaving the screen: it then keeps showing what it was showing,
 *   despite the selection being already cleared.
 * @param onBack `null` when there is nothing to go back to, beside the task lists.
 */
@Composable
fun TaskListDetailPane(
    viewModel: TaskListsViewModel,
    taskLists: List<TaskListUIModel>?,
    selectedTaskList: TaskListUIModel?,
    isPaneVisible: Boolean,
    onBack: (() -> Unit)?,
    scrollStates: TaskListScrollStates = rememberTaskListScrollStates(),
) {
    val state = when {
        taskLists == null -> DetailPaneState.Loading
        selectedTaskList == null -> DetailPaneState.NoSelection
        else -> DetailPaneState.Selected(taskLists, selectedTaskList)
    }
    var shownState by remember { mutableStateOf(state) }
    if (isPaneVisible) {
        shownState = state
    }
    AppAnimatedContent(targetState = shownState, contentKey = { it::class }) { currentState ->
        when (currentState) {
            DetailPaneState.Loading -> LoadingPane()
            DetailPaneState.NoSelection -> NoTaskListSelectedEmptyState()
            is DetailPaneState.Selected -> TaskListDetail(
                viewModel = viewModel,
                taskLists = currentState.taskLists,
                selectedTaskList = currentState.selectedTaskList,
                onBack = onBack,
                listState = scrollStates[currentState.selectedTaskList.id.value],
            )
        }
    }
}

private sealed interface DetailPaneState {
    data object Loading : DetailPaneState
    data object NoSelection : DetailPaneState
    data class Selected(
        val taskLists: List<TaskListUIModel>,
        val selectedTaskList: TaskListUIModel,
    ) : DetailPaneState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskListDetail(
    viewModel: TaskListsViewModel,
    taskLists: List<TaskListUIModel>,
    selectedTaskList: TaskListUIModel,
    onBack: (() -> Unit)?,
    listState: LazyListState = rememberLazyListState(),
) {
    val scrollToTaskId by viewModel.scrollToTaskId.collectAsStateWithLifecycle()

    var openDialog by rememberSerializable(stateSerializer = OpenTaskListDialog.serializer().nullable) {
        mutableStateOf<OpenTaskListDialog?>(null)
    }
    fun open(dialog: TaskListDialog) {
        openDialog = OpenTaskListDialog(selectedTaskList.id.value, dialog)
    }

    val pendingTaskDeletion by viewModel.pendingTaskDeletion.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    pendingTaskDeletion?.let { pendingId ->
        val taskDeletedMessage = stringResource(Res.string.task_list_pane_task_deleted_snackbar)
        val taskDeletedUndo = stringResource(Res.string.task_list_pane_task_deleted_undo_snackbar)
        // keyed on the task, a new deletion shows a new snackbar
        LaunchedEffect(pendingId) {
            val result = snackbarHostState.showSnackbar(
                message = taskDeletedMessage,
                actionLabel = taskDeletedUndo,
                duration = SnackbarDuration.Short
            )
            when (result) {
                SnackbarResult.Dismissed -> viewModel.confirmTaskDeletion(pendingId)
                SnackbarResult.ActionPerformed -> viewModel.restoreTask(pendingId)
            }
        }
    }

    val cleanedUpTaskIds by viewModel.cleanedUpTaskIds.collectAsStateWithLifecycle()
    if (cleanedUpTaskIds.isNotEmpty()) {
        val cleanedUpMessage = pluralStringResource(
            Res.plurals.task_list_pane_cleanup_done_snackbar,
            cleanedUpTaskIds.size,
            cleanedUpTaskIds.size,
        )
        val cleanUpUndo = stringResource(Res.string.task_list_pane_task_deleted_undo_snackbar)
        LaunchedEffect(cleanedUpTaskIds) {
            val result = snackbarHostState.showSnackbar(
                message = cleanedUpMessage,
                actionLabel = cleanUpUndo,
                duration = SnackbarDuration.Long,
            )
            when (result) {
                SnackbarResult.Dismissed -> viewModel.dismissTaskCleanupUndo()
                SnackbarResult.ActionPerformed -> viewModel.undoTaskCleanup()
            }
        }
    }

    TaskListScaffold(
        taskLists = taskLists,
        selectedTaskList = selectedTaskList,
        snackbarHostState = snackbarHostState,
        listState = listState,
        onDeleteList = { open(TaskListDialog.DeleteTaskList) },
        onRepairList = { viewModel.repairTaskList(selectedTaskList.id) },
        onSortList = { sorting ->
            viewModel.sortBy(selectedTaskList.id, sorting)
        },
        onEditList = { action ->
            when (action) {
                TaskListEditMenuAction.Rename -> open(TaskListDialog.RenameTaskList)
                TaskListEditMenuAction.ClearCompletedTasks -> open(TaskListDialog.ClearCompletedTasks)
                TaskListEditMenuAction.Delete -> open(TaskListDialog.DeleteTaskList)
            }
        },
        scrollToTaskId = scrollToTaskId,
        onScrolledToTask = viewModel::onScrolledToTask,
        onBack = onBack,
        onNewTask = { open(TaskListDialog.NewTask) },
        onCleanUp = { viewModel.cleanUpTasks(selectedTaskList.staleTaskIds) },
        onSnoozeCleanUp = { viewModel.snoozeTaskCleanup(selectedTaskList.id) },
        onTaskAction = { action ->
            when (action) {
                is TaskAction.ToggleCompletion -> {
                    viewModel.toggleTaskCompletionState(action.task.id)
                }

                is TaskAction.Edit -> open(TaskListDialog.EditTask(action.task.id.value))

                is TaskAction.UpdateDueDate -> {
                    when (action.update) {
                        Pick -> open(TaskListDialog.PickDueDate(action.task.id.value))

                        Reset -> viewModel.updateTaskDueDate(action.task.id, null)
                        Today -> viewModel.updateTaskDueDate(action.task.id, currentDay())
                        Tomorrow -> viewModel.updateTaskDueDate(action.task.id, currentDay().plus(1, DateTimeUnit.DAY))
                    }
                }

                is TaskAction.PickDeadline -> open(TaskListDialog.PickDeadline(action.task.id.value))

                is TaskAction.ResetDeadline -> viewModel.updateTaskDeadline(action.task.id, null)

                is TaskAction.AddSubTask -> open(TaskListDialog.NewSubTask(action.task.id.value))

                is TaskAction.Unindent -> {
                    viewModel.unindentTask(action.task.id)
                }

                is TaskAction.Indent -> {
                    viewModel.indentTask(action.task.id)
                }

                is TaskAction.MoveToTop -> {
                    viewModel.moveToTop(action.task.id)
                }

                is TaskAction.MoveAfter -> {
                    viewModel.moveTaskAfter(action.task.id, action.previousTask?.id, action.parentTask?.id)
                }

                is TaskAction.MoveToList -> {
                    viewModel.moveToList(action.task.id, action.targetParentList.id)
                }

                is TaskAction.MoveToNewList -> open(TaskListDialog.MoveToNewList(action.task.id.value))

                is TaskAction.Delete -> {
                    viewModel.deleteTask(action.task.id)
                }
            }
        },
    )

    openDialog?.let { (taskListId, dialog) ->
        val task = dialog.taskId?.let { id -> selectedTaskList.findTask(TaskId(id)) }
        if (taskListId == selectedTaskList.id.value && (dialog.taskId == null || task != null)) {
            TaskListDialogContent(
                dialog = dialog,
                task = task,
                taskLists = taskLists,
                selectedTaskList = selectedTaskList,
                viewModel = viewModel,
                onClose = { openDialog = null },
            )
        } else {
            // restored while another list is open, or the task was deleted or moved elsewhere in the meantime
            SideEffect { openDialog = null }
        }
    }
}

private fun TaskListUIModel.findTask(id: TaskId): TaskUIModel? =
    allRemainingTasks.find { it.id == id } ?: completedTasks.find { it.id == id }
