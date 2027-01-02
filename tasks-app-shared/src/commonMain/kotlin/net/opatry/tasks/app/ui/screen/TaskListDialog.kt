/*
 * Copyright (c) 2027 Olivier Patry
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

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.serialization.Serializable
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.ui.component.EditTextDialog
import net.opatry.tasks.app.ui.component.TaskDatePickerDialog
import net.opatry.tasks.app.ui.component.TaskEditMode
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheet
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.dialog_cancel
import net.opatry.tasks.resources.task_deadline_reset
import net.opatry.tasks.resources.task_due_date_reset
import net.opatry.tasks.resources.task_list_pane_clear_completed_confirm_dialog_confirm
import net.opatry.tasks.resources.task_list_pane_clear_completed_confirm_dialog_message
import net.opatry.tasks.resources.task_list_pane_clear_completed_confirm_dialog_title
import net.opatry.tasks.resources.task_list_pane_delete_list_confirm_dialog_confirm
import net.opatry.tasks.resources.task_list_pane_delete_list_confirm_dialog_message
import net.opatry.tasks.resources.task_list_pane_delete_list_confirm_dialog_title
import net.opatry.tasks.resources.task_list_pane_rename_dialog_cta
import net.opatry.tasks.resources.task_list_pane_rename_dialog_title
import net.opatry.tasks.resources.task_menu_move_to_new_list_create_task_list_dialog_confirm
import net.opatry.tasks.resources.task_menu_move_to_new_list_create_task_list_dialog_title
import org.jetbrains.compose.resources.stringResource

/** What is open above a task list, one at a time. Tasks are known by their id, to be saved with the screen. */
@Serializable
internal sealed interface TaskListDialog {
    /** The task it is about, if any. */
    val taskId: Long? get() = null

    @Serializable
    data object RenameTaskList : TaskListDialog

    @Serializable
    data object ClearCompletedTasks : TaskListDialog

    @Serializable
    data object DeleteTaskList : TaskListDialog

    @Serializable
    data object NewTask : TaskListDialog

    /** @property taskId the parent task. */
    @Serializable
    data class NewSubTask(override val taskId: Long) : TaskListDialog

    @Serializable
    data class EditTask(override val taskId: Long) : TaskListDialog

    @Serializable
    data class PickDueDate(override val taskId: Long) : TaskListDialog

    @Serializable
    data class PickDeadline(override val taskId: Long) : TaskListDialog

    @Serializable
    data class MoveToNewList(override val taskId: Long) : TaskListDialog
}

/** @property taskListId the list it was opened from, another one may be open once the screen is restored. */
@Serializable
internal data class OpenTaskListDialog(val taskListId: Long, val dialog: TaskListDialog)

/** @param task the one of [dialog], `null` only when it isn't about a task. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskListDialogContent(
    dialog: TaskListDialog,
    task: TaskUIModel?,
    taskLists: List<TaskListUIModel>,
    selectedTaskList: TaskListUIModel,
    viewModel: TaskListsViewModel,
    onClose: () -> Unit,
) {
    when (dialog) {
        TaskListDialog.RenameTaskList -> EditTextDialog(
            onDismissRequest = onClose,
            onValidate = { newTitle ->
                onClose()
                viewModel.renameTaskList(selectedTaskList.id, newTitle)
            },
            validateLabel = stringResource(Res.string.task_list_pane_rename_dialog_cta),
            dialogTitle = stringResource(Res.string.task_list_pane_rename_dialog_title),
            initialText = selectedTaskList.title,
            allowBlank = false,
        )

        TaskListDialog.ClearCompletedTasks -> ConfirmationDialog(
            title = stringResource(Res.string.task_list_pane_clear_completed_confirm_dialog_title),
            message = stringResource(Res.string.task_list_pane_clear_completed_confirm_dialog_message),
            confirmLabel = stringResource(Res.string.task_list_pane_clear_completed_confirm_dialog_confirm),
            onDismissRequest = onClose,
            onConfirm = {
                onClose()
                viewModel.clearTaskListCompletedTasks(selectedTaskList.id)
            },
        )

        TaskListDialog.DeleteTaskList -> ConfirmationDialog(
            title = stringResource(Res.string.task_list_pane_delete_list_confirm_dialog_title),
            message = stringResource(Res.string.task_list_pane_delete_list_confirm_dialog_message),
            confirmLabel = stringResource(Res.string.task_list_pane_delete_list_confirm_dialog_confirm),
            onDismissRequest = onClose,
            onConfirm = {
                onClose()
                viewModel.deleteTaskList(selectedTaskList.id)
            },
        )

        TaskListDialog.NewTask -> TaskEditorBottomSheet(
            editMode = TaskEditMode.NewTask,
            task = null,
            allTaskLists = taskLists,
            selectedTaskList = selectedTaskList,
            onDismiss = onClose,
            onValidate = { edition ->
                onClose()
                viewModel.createTask(edition.taskList.id, edition.title, edition.notes, edition.dueDate, edition.deadline)
            },
        )

        is TaskListDialog.NewSubTask -> TaskEditorBottomSheet(
            editMode = TaskEditMode.NewSubTask,
            task = null,
            allTaskLists = taskLists,
            selectedTaskList = selectedTaskList,
            onDismiss = onClose,
            onValidate = { edition ->
                onClose()
                viewModel.createSubTask(
                    edition.taskList.id,
                    requireNotNull(task).id,
                    edition.title,
                    edition.notes,
                    edition.dueDate,
                    edition.deadline,
                )
            },
        )

        is TaskListDialog.EditTask -> TaskEditorBottomSheet(
            editMode = TaskEditMode.Edit,
            task = task,
            allTaskLists = taskLists,
            selectedTaskList = selectedTaskList,
            onDismiss = onClose,
            onValidate = { edition ->
                onClose()
                viewModel.updateTask(requireNotNull(task).id, edition.title, edition.notes, edition.dueDate, edition.deadline)
            },
        )

        is TaskListDialog.PickDueDate -> TaskDatePickerDialog(
            initialDate = task?.dueDate,
            resetLabel = stringResource(Res.string.task_due_date_reset),
            onDismissRequest = onClose,
            onDateChange = { dueDate ->
                onClose()
                viewModel.updateTaskDueDate(requireNotNull(task).id, dueDate)
            },
        )

        is TaskListDialog.PickDeadline -> TaskDatePickerDialog(
            initialDate = task?.deadline,
            resetLabel = stringResource(Res.string.task_deadline_reset),
            onDismissRequest = onClose,
            onDateChange = { deadline ->
                onClose()
                viewModel.updateTaskDeadline(requireNotNull(task).id, deadline)
            },
        )

        is TaskListDialog.MoveToNewList -> EditTextDialog(
            onDismissRequest = onClose,
            validateLabel = stringResource(Res.string.task_menu_move_to_new_list_create_task_list_dialog_confirm),
            onValidate = { title ->
                onClose()
                viewModel.moveToNewList(requireNotNull(task).id, title)
                // TODO should navigate to the newly created list maybe? How?
            },
            dialogTitle = stringResource(Res.string.task_menu_move_to_new_list_create_task_list_dialog_title),
            allowBlank = false,
        )
    }
}

@Composable
private fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title) },
        text = { Text(message) },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
    )
}
