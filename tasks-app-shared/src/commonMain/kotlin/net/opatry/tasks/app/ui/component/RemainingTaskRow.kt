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

import CalendarDays
import Circle
import EllipsisVertical
import LucideIcons
import Target
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.currentDay
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.MENU_ICON
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.NOTES
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.ROW
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.TOGGLE_ICON
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_deadline_label
import net.opatry.tasks.resources.task_deadline_label_no_deadline
import net.opatry.tasks.resources.task_due_date_label_days_ago
import net.opatry.tasks.resources.task_due_date_label_no_date
import net.opatry.tasks.resources.task_due_date_label_past
import net.opatry.tasks.resources.task_due_date_label_today
import net.opatry.tasks.resources.task_due_date_label_tomorrow
import net.opatry.tasks.resources.task_due_date_label_weeks_ago
import net.opatry.tasks.resources.task_due_date_label_yesterday
import net.opatry.tasks.resources.task_list_pane_task_options_icon_content_desc
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

@VisibleForTesting
object RemainingTaskRowTestTag {
    const val ROW = "REMAINING_TASK_ROW"
    const val TOGGLE_ICON = "REMAINING_TASK_TOGGLE_ICON"
    const val MENU_ICON = "REMAINING_TASK_MENU_ICON"
    const val NOTES = "REMAINING_TASK_NOTES"
    const val DUE_DATE_CHIP = "REMAINING_TASK_DUE_DATE_CHIP"
    const val DEADLINE_CHIP = "REMAINING_TASK_DEADLINE_CHIP"
}

@VisibleForTesting
@Composable
internal fun DateRange?.toColor(): Color = when (this) {
    is DateRange.Overdue -> MaterialTheme.colorScheme.error
    is DateRange.Today -> MaterialTheme.colorScheme.primary
    is DateRange.Later,
    DateRange.None,
    null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
}

@VisibleForTesting
@Composable
internal fun DateRange.toLabel(sectionLabel: Boolean = false): String = when (this) {
    is DateRange.Overdue -> {
        val numberOfDays = abs(numberOfDays)
        when {
            sectionLabel -> stringResource(Res.string.task_due_date_label_past)
            numberOfDays == 1 -> stringResource(Res.string.task_due_date_label_yesterday)
            numberOfDays < 7 -> pluralStringResource(Res.plurals.task_due_date_label_days_ago, numberOfDays, numberOfDays)
            else -> (numberOfDays / 7).let { numberOfWeeks ->
                pluralStringResource(Res.plurals.task_due_date_label_weeks_ago, numberOfWeeks, numberOfWeeks)
            }
        }
    }

    is DateRange.Today -> stringResource(Res.string.task_due_date_label_today)
    is DateRange.Later -> when {
        numberOfDays == 1 -> stringResource(Res.string.task_due_date_label_tomorrow)
        else -> date.toLabel()
    }

    DateRange.None -> when {
        sectionLabel -> stringResource(Res.string.task_due_date_label_no_date)
        else -> ""
    }
}

/** Same as [toLabel], told apart from the due date of the task. */
@VisibleForTesting
@Composable
internal fun DateRange.toDeadlineLabel(sectionLabel: Boolean = false): String {
    val label = toLabel(sectionLabel)
    return when {
        this is DateRange.None -> if (sectionLabel) stringResource(Res.string.task_deadline_label_no_deadline) else ""
        sectionLabel -> label
        // "today" in the middle of a sentence, contrary to the name of a day or of a month
        this is DateRange.Later && numberOfDays != 1 -> stringResource(Res.string.task_deadline_label, label)
        else -> stringResource(Res.string.task_deadline_label, label.replaceFirstChar(Char::lowercase))
    }
}

internal val TaskIndentWidth = 36.dp

@Composable
fun RemainingTaskRow(
    taskLists: List<TaskListUIModel>,
    task: TaskUIModel.Todo,
    showDate: Boolean = true,
    showDeadline: Boolean = true,
    modifier: Modifier = Modifier,
    onAction: (TaskAction) -> Unit,
) {
    var showContextualMenu by remember { mutableStateOf(false) }
    val hasDueDateChip = showDate && task.dueDate != null
    val hasDeadlineChip = showDeadline && task.deadline != null
    val hasChips = hasDueDateChip || hasDeadlineChip
    val indentPadding by animateDpAsState(TaskIndentWidth * task.indent)

    Row(
        modifier
            .testTag(ROW)
            .clickableRow(onClick = { onAction(TaskAction.Edit(task)) })
    ) {
        IconButton(
            onClick = { onAction(TaskAction.ToggleCompletion(task)) },
            modifier = Modifier
                .testTag(TOGGLE_ICON)
                .padding(start = indentPadding)
        ) {
            Icon(LucideIcons.Circle, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        Column(
            Modifier
                .weight(1f)
                // the title is level with the icons, and the tap area of the chips already leaves space below it
                .padding(top = 12.dp, bottom = if (hasChips) 0.dp else 12.dp)
        ) {
            Text(
                task.title,
                style = MaterialTheme.typography.titleMedium,
                overflow = TextOverflow.MiddleEllipsis,
                maxLines = 1
            )

            if (task.notes.isNotBlank()) {
                Text(
                    task.notes,
                    modifier = Modifier.testTag(NOTES),
                    style = MaterialTheme.typography.bodySmall,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2
                )
            }
            if (hasChips) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasDeadlineChip) {
                        DateChip(
                            label = task.deadlineRange.toDeadlineLabel(),
                            icon = LucideIcons.Target,
                            color = task.deadlineRange.toColor(),
                            onClick = { onAction(TaskAction.PickDeadline(task)) },
                            modifier = Modifier.testTag(DEADLINE_CHIP),
                        )
                    }
                    if (hasDueDateChip) {
                        DateChip(
                            label = task.dateRange.toLabel(),
                            icon = LucideIcons.CalendarDays,
                            color = task.dateRange.toColor(),
                            onClick = { onAction(TaskAction.UpdateDueDate(task, DueDateUpdate.Pick)) },
                            modifier = Modifier.testTag(DUE_DATE_CHIP),
                        )
                    }
                }
            }
        }
        Box {
            IconButton(onClick = { showContextualMenu = true }, Modifier.testTag(MENU_ICON)) {
                Icon(LucideIcons.EllipsisVertical, stringResource(Res.string.task_list_pane_task_options_icon_content_desc))
            }
            TaskMenu(taskLists, task, showContextualMenu) { action ->
                showContextualMenu = false
                action?.let(onAction)
            }
        }
    }
}

@Composable
private fun DateChip(
    label: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, overflow = TextOverflow.Ellipsis, maxLines = 1) },
        modifier = modifier,
        leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
        shape = MaterialTheme.shapes.large,
        colors = AssistChipDefaults.assistChipColors(
            labelColor = color,
            leadingIconContentColor = color,
        ),
    )
}

private class RemainingTaskRowPreviewDataProvider :
    PreviewParameterProvider<TaskUIModel.Todo> {
    override val values = sequenceOf(
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "Without due date",
            dueDate = null,
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date",
            dueDate = currentDay(),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With notes",
            notes = "Some notes\nthat are long enough\nto be wrapped on multiple lines",
            dueDate = currentDay(),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With very very very very very very very very long title",
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date in the past",
            dueDate = currentDay().minus(3, DateTimeUnit.MONTH),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date today",
            dueDate = currentDay(),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date yesterday",
            dueDate = currentDay().minus(1, DateTimeUnit.DAY),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date tomorrow",
            dueDate = currentDay().plus(1, DateTimeUnit.DAY),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date in distant future",
            dueDate = currentDay().plus(1, DateTimeUnit.MONTH),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With deadline",
            deadline = currentDay().plus(1, DateTimeUnit.MONTH),
        ),
        TaskUIModel.Todo(
            id = TaskId(0),
            title = "With due date and deadline",
            dueDate = currentDay(),
            deadline = currentDay().plus(1, DateTimeUnit.DAY),
        ),
    )
}

@Preview
@Composable
private fun CompletedTaskRowPreviewPreview(
    @PreviewParameter(RemainingTaskRowPreviewDataProvider::class)
    task: TaskUIModel.Todo,
) {
    TaskfolioThemedPreview {
        RemainingTaskRow(
            taskLists = emptyList(),
            task = task,
            showDate = true,
            onAction = {}
        )
    }
}
