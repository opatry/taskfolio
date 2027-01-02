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

package net.opatry.tasks.app.ui.component

import ArrowRight
import CalendarDays
import CalendarX2
import Check
import ChevronRight
import CopyPlus
import ListPlus
import LucideIcons
import Sun
import Sunrise
import Target
import Trash2
import X
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.ADD_SUBTASK
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.DELETE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.DUE_TODAY
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.DUE_TOMORROW
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.INDENT
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_LIST
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_MENU
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_NEW_LIST
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_TOP
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.PICK_DEADLINE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.PICK_DUE_DATE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.RESET_DEADLINE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.RESET_DUE_DATE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.TASK_MENU
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.UNINDENT
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_deadline_reset
import net.opatry.tasks.resources.task_deadline_set
import net.opatry.tasks.resources.task_due_date_label_today
import net.opatry.tasks.resources.task_due_date_label_tomorrow
import net.opatry.tasks.resources.task_due_date_reset
import net.opatry.tasks.resources.task_due_date_set
import net.opatry.tasks.resources.task_menu_add_subtask
import net.opatry.tasks.resources.task_menu_delete
import net.opatry.tasks.resources.task_menu_indent
import net.opatry.tasks.resources.task_menu_move_to
import net.opatry.tasks.resources.task_menu_move_to_top
import net.opatry.tasks.resources.task_menu_new_list
import net.opatry.tasks.resources.task_menu_unindent
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider

@VisibleForTesting
object TaskMenuTestTag {
    const val TASK_MENU = "TASK_MENU"
    const val DUE_TODAY = "TASK_MENU_DUE_TODAY"
    const val DUE_TOMORROW = "TASK_MENU_DUE_TOMORROW"
    const val PICK_DUE_DATE = "TASK_MENU_PICK_DUE_DATE"
    const val RESET_DUE_DATE = "TASK_MENU_RESET_DUE_DATE"
    const val PICK_DEADLINE = "TASK_MENU_PICK_DEADLINE"
    const val RESET_DEADLINE = "TASK_MENU_RESET_DEADLINE"
    const val ADD_SUBTASK = "TASK_MENU_ADD_SUBTASK"
    const val MOVE_TO_TOP = "TASK_MENU_MOVE_TO_TOP"
    const val UNINDENT = "TASK_MENU_UNINDENT"
    const val INDENT = "TASK_MENU_INDENT"
    const val MOVE_TO = "TASK_MENU_MOVE_TO"
    const val MOVE_TO_MENU = "TASK_MENU_MOVE_TO_MENU"
    const val MOVE_TO_LIST = "TASK_MENU_MOVE_TO_LIST"
    const val MOVE_TO_NEW_LIST = "TASK_MENU_MOVE_TO_NEW_LIST"
    const val DELETE = "TASK_MENU_DELETE"
}

enum class DueDateUpdate {
    Pick,
    Reset,
    Today,
    Tomorrow,
}

sealed interface TaskAction {
    data class ToggleCompletion(val task: TaskUIModel) : TaskAction
    data class Edit(val task: TaskUIModel) : TaskAction
    data class UpdateDueDate(val task: TaskUIModel, val update: DueDateUpdate) : TaskAction
    data class PickDeadline(val task: TaskUIModel) : TaskAction
    data class ResetDeadline(val task: TaskUIModel) : TaskAction
    data class AddSubTask(val task: TaskUIModel.Todo) : TaskAction
    data class MoveToTop(val task: TaskUIModel.Todo) : TaskAction
    data class MoveAfter(
        val task: TaskUIModel.Todo,
        val previousTask: TaskUIModel.Todo?,
        val parentTask: TaskUIModel.Todo?,
    ) : TaskAction
    data class Unindent(val task: TaskUIModel.Todo) : TaskAction
    data class Indent(val task: TaskUIModel.Todo) : TaskAction
    data class MoveToList(val task: TaskUIModel.Todo, val targetParentList: TaskListUIModel) : TaskAction
    data class MoveToNewList(val task: TaskUIModel.Todo) : TaskAction
    data class Delete(val task: TaskUIModel) : TaskAction
}

@Composable
fun TaskMenu(
    taskLists: List<TaskListUIModel>,
    task: TaskUIModel.Todo,
    expanded: Boolean,
    onAction: (TaskAction?) -> Unit
) {
    AppDropdownMenu(
        expanded = expanded,
        onDismissRequest = { onAction(null) },
        modifier = Modifier.testTag(TASK_MENU)
    ) {
        DueDateMenuItems(task) { update -> onAction(TaskAction.UpdateDueDate(task, update)) }
        DeadlineMenuItems(task, onAction)

        HorizontalDivider()

        if (task.canMoveToTop) {
            DropdownMenuItem(
                text = {
                    RowWithIcon(stringResource(Res.string.task_menu_move_to_top))
                },
                onClick = { onAction(TaskAction.MoveToTop(task)) },
                modifier = Modifier.testTag(MOVE_TO_TOP),
            )
        }

        if (task.canCreateSubTask) {
            DropdownMenuItem(
                text = {
                    RowWithIcon(stringResource(Res.string.task_menu_add_subtask), LucideIcons.CopyPlus)
                },
                onClick = { onAction(TaskAction.AddSubTask(task)) },
                modifier = Modifier.testTag(ADD_SUBTASK),
            )
        }

        if (task.canIndent) {
            DropdownMenuItem(
                text = {
                    RowWithIcon(stringResource(Res.string.task_menu_indent))
                },
                onClick = { onAction(TaskAction.Indent(task)) },
                modifier = Modifier.testTag(INDENT),
            )
        }

        if (task.canUnindent) {
            DropdownMenuItem(
                text = {
                    RowWithIcon(stringResource(Res.string.task_menu_unindent))
                },
                onClick = { onAction(TaskAction.Unindent(task)) },
                modifier = Modifier.testTag(UNINDENT),
            )
        }

        MoveToMenuItem(taskLists, task, isMenuExpanded = expanded, onAction)

        HorizontalDivider()

        DropdownMenuItem(
            text = {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.error) {
                    RowWithIcon(stringResource(Res.string.task_menu_delete), LucideIcons.Trash2)
                }
            },
            modifier = Modifier.testTag(DELETE),
            onClick = { onAction(TaskAction.Delete(task)) }
        )
    }
}

/** Opens the lists the task can go to in their own menu, as there can be many. */
@Composable
private fun MoveToMenuItem(
    taskLists: List<TaskListUIModel>,
    task: TaskUIModel.Todo,
    isMenuExpanded: Boolean,
    onAction: (TaskAction) -> Unit,
) {
    val currentTaskList = taskLists.firstOrNull { it.containsTask(task) }
    var showTaskLists by remember { mutableStateOf(false) }

    Box {
        DropdownMenuItem(
            text = {
                RowWithIcon(stringResource(Res.string.task_menu_move_to), LucideIcons.ArrowRight)
            },
            onClick = { showTaskLists = true },
            modifier = Modifier.testTag(MOVE_TO),
            trailingIcon = { Icon(LucideIcons.ChevronRight, null) },
        )

        AppDropdownSubmenu(
            // both menus close together
            expanded = showTaskLists && isMenuExpanded,
            onDismissRequest = { showTaskLists = false },
            modifier = Modifier.testTag(MOVE_TO_MENU),
        ) {
            DropdownMenuItem(
                text = {
                    RowWithIcon(stringResource(Res.string.task_menu_new_list), LucideIcons.ListPlus)
                },
                onClick = { onAction(TaskAction.MoveToNewList(task)) },
                modifier = Modifier.testTag(MOVE_TO_NEW_LIST),
            )

            taskLists.forEach { taskList ->
                val isCurrentList = taskList.id == currentTaskList?.id
                DropdownMenuItem(
                    text = {
                        RowWithIcon(
                            icon = LucideIcons.Check.takeIf { isCurrentList },
                            text = taskList.title,
                        )
                    },
                    modifier = Modifier.testTag(MOVE_TO_LIST),
                    enabled = !isCurrentList,
                    onClick = { onAction(TaskAction.MoveToList(task, taskList)) }
                )
            }
        }
    }
}

/** The dates the task doesn't already have, and a way to remove its own. */
@Composable
private fun DueDateMenuItems(task: TaskUIModel.Todo, onUpdate: (DueDateUpdate) -> Unit) {
    val dateRange = task.dateRange

    DropdownMenuItem(
        text = {
            RowWithIcon(stringResource(Res.string.task_due_date_set), LucideIcons.CalendarDays)
        },
        onClick = { onUpdate(DueDateUpdate.Pick) },
        modifier = Modifier.testTag(PICK_DUE_DATE),
    )

    if (dateRange !is DateRange.Today) {
        DropdownMenuItem(
            text = {
                RowWithIcon(stringResource(Res.string.task_due_date_label_today), LucideIcons.Sun)
            },
            onClick = { onUpdate(DueDateUpdate.Today) },
            modifier = Modifier.testTag(DUE_TODAY),
        )
    }

    if (dateRange !is DateRange.Later || dateRange.numberOfDays != 1) {
        DropdownMenuItem(
            text = {
                RowWithIcon(stringResource(Res.string.task_due_date_label_tomorrow), LucideIcons.Sunrise)
            },
            onClick = { onUpdate(DueDateUpdate.Tomorrow) },
            modifier = Modifier.testTag(DUE_TOMORROW),
        )
    }

    if (task.dueDate != null) {
        DropdownMenuItem(
            text = {
                RowWithIcon(stringResource(Res.string.task_due_date_reset), LucideIcons.CalendarX2)
            },
            onClick = { onUpdate(DueDateUpdate.Reset) },
            modifier = Modifier.testTag(RESET_DUE_DATE),
        )
    }
}

@Composable
private fun DeadlineMenuItems(task: TaskUIModel.Todo, onAction: (TaskAction) -> Unit) {
    DropdownMenuItem(
        text = {
            RowWithIcon(stringResource(Res.string.task_deadline_set), LucideIcons.Target)
        },
        onClick = { onAction(TaskAction.PickDeadline(task)) },
        modifier = Modifier.testTag(PICK_DEADLINE),
    )

    if (task.deadline != null) {
        DropdownMenuItem(
            text = {
                RowWithIcon(stringResource(Res.string.task_deadline_reset), LucideIcons.X)
            },
            onClick = { onAction(TaskAction.ResetDeadline(task)) },
            modifier = Modifier.testTag(RESET_DEADLINE),
        )
    }
}

private class TaskPreviewParameterProvider :
    PreviewParameterProvider<TaskUIModel.Todo> {
    override val values = sequenceOf(
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "My task",
            canIndent = true,
            canUnindent = false,
            canMoveToTop = true,
            canCreateSubTask = true,
        ),
        TaskUIModel.Todo(
            id = TaskId(1),
            title = "My sub task",
            canIndent = false,
            canUnindent = true,
            canMoveToTop = true,
            canCreateSubTask = false,
        ),
        TaskUIModel.Todo(
            id = TaskId(2),
            title = "My top task",
            canIndent = false,
            canUnindent = false,
            canMoveToTop = false,
            canCreateSubTask = true,
        ),
    )
}

@Preview
@Composable
private fun TaskMenuPreview(
    @PreviewParameter(TaskPreviewParameterProvider::class) task: TaskUIModel.Todo,
) {
    val taskLists = List(3) { index ->
        TaskListUIModel(
            id = TaskListId(index.toLong()),
            title = "My task list ${index + 1}",
        )
    }

    TaskfolioThemedPreview(
        Modifier
            .padding(24.dp)
            .size(width = 200.dp, height = 500.dp)
    ) {
        TaskMenu(
            taskLists = taskLists,
            task = task,
            expanded = true,
            onAction = {},
        )
    }
}
