/*
 * Copyright (c) 2024 Olivier Patry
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

package net.opatry.tasks.app.widget

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.components.SquareIconButton
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import net.opatry.tasks.app.MainActivity
import net.opatry.tasks.app.R
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import kotlin.math.ceil

/** Below this height, the texts of an empty state need the room of its icon. */
private val MinHeightForEmptyStateIcon = 180.dp

private val SubTaskIndent = 24.dp
private val TaskRowStartPadding = 4.dp
private val TaskRowEndPadding = 16.dp

/** Set by [CircleIconButton]. */
private val CompleteButtonSize = 48.dp

private val DateFontSize = 13.sp
private val DateIconSize = 14.dp
private val DateIconSpacing = 4.dp
private val DateSpacing = 12.dp

private val NewTaskButtonSize = 56.dp
private val NewTaskButtonMargin = 12.dp

/** The title area covers the gap above and below the title, so its ripple reaches the top and bottom edges. */
private val HeaderTitleHeight = 60.dp

@Composable
internal fun TaskWidgetContent(state: TaskWidgetState) {
    val context = LocalContext.current
    Scaffold(
        titleBar = { Header(state) },
        backgroundColor = GlanceTheme.colors.surface,
        horizontalPadding = 0.dp,
    ) {
        val taskList = state.shownTaskList
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
            when {
                taskList == null -> EmptyState(
                    icon = R.drawable.ic_widget_list_todo,
                    title = context.getString(R.string.widget_no_task_list_title),
                    description = context.getString(R.string.widget_no_task_list_description),
                )

                state.isChoosingTaskList -> TaskLists(state.taskLists, taskList)

                taskList.isEmpty -> EmptyState(
                    icon = R.drawable.ic_widget_list_todo,
                    title = context.getString(R.string.widget_no_task_title),
                    description = context.getString(R.string.widget_no_task_description),
                )

                taskList.isEmptyRemainingTasksVisible -> EmptyState(
                    icon = R.drawable.ic_widget_check_check,
                    title = context.getString(R.string.widget_all_tasks_complete_title),
                    description = context.getString(R.string.widget_all_tasks_complete_description),
                )

                else -> RemainingTasks(taskList.id, taskList.allRemainingTasks)
            }
            if (taskList != null && !state.isChoosingTaskList) {
                NewTaskButton(taskList)
            }
        }
    }
}

/** Same look as the floating action button of the app. */
@Composable
private fun NewTaskButton(taskList: TaskListUIModel) {
    val context = LocalContext.current
    Box(GlanceModifier.padding(NewTaskButtonMargin)) {
        SquareIconButton(
            imageProvider = ImageProvider(R.drawable.ic_widget_plus),
            contentDescription = context.getString(R.string.widget_new_task),
            onClick = actionStartActivity(NewTaskActivity.intent(context, taskList.id)),
            modifier = GlanceModifier.size(NewTaskButtonSize),
            backgroundColor = GlanceTheme.colors.primaryContainer,
            contentColor = GlanceTheme.colors.onPrimaryContainer,
        )
    }
}

@Composable
private fun Header(state: TaskWidgetState) {
    val context = LocalContext.current
    val taskList = state.shownTaskList
    Row(
        GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val titleStyle = TextStyle(
            color = GlanceTheme.colors.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
        if (taskList == null) {
            Text(
                context.getString(R.string.app_name),
                GlanceModifier.defaultWeight().clickable(actionStartActivity(context.appIntent())),
                titleStyle,
                maxLines = 1,
            )
        } else {
            val foldLabel = context.getString(
                if (state.isChoosingTaskList) R.string.widget_hide_task_lists else R.string.widget_choose_task_list,
                taskList.title,
            )
            Row(
                GlanceModifier
                    .defaultWeight()
                    .height(HeaderTitleHeight)
                    .clickable(actionRunCallback<ToggleTaskListsAction>())
                    .semantics { contentDescription = foldLabel },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // insets are spacers, not padding, so the ripple covers the whole header edge to edge
                Spacer(GlanceModifier.width(16.dp))
                Text(taskList.title, style = titleStyle, maxLines = 1)
                Icon(
                    if (state.isChoosingTaskList) R.drawable.ic_widget_chevron_up else R.drawable.ic_widget_chevron_down,
                    GlanceModifier.padding(start = 4.dp).size(24.dp),
                )
                Spacer(GlanceModifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun TaskLists(taskLists: List<TaskListUIModel>, shownTaskList: TaskListUIModel) {
    LazyColumn(GlanceModifier.fillMaxSize()) {
        items(taskLists, itemId = { it.id.value }) { taskList ->
            val isShown = taskList.id == shownTaskList.id
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(
                        actionRunCallback<ChooseTaskListAction>(
                            actionParametersOf(ChooseTaskListAction.TaskListIdKey to taskList.id.value)
                        )
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // insets are spacers, not padding, so the ripple covers the whole row edge to edge
                Spacer(GlanceModifier.width(16.dp))
                Text(
                    taskList.title,
                    GlanceModifier.defaultWeight(),
                    TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 16.sp,
                        fontWeight = if (isShown) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                if (isShown) {
                    Icon(R.drawable.ic_widget_check, GlanceModifier.size(24.dp))
                } else {
                    Text(
                        taskList.allRemainingTasks.size.toString(),
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                    )
                }
                Spacer(GlanceModifier.width(16.dp))
            }
        }
    }
}

@Composable
private fun RemainingTasks(taskListId: TaskListId, tasks: List<TaskUIModel.Todo>) {
    LazyColumn(GlanceModifier.fillMaxSize()) {
        items(tasks, itemId = { it.id.value }) { task -> TaskRow(taskListId, task) }
        // the last task can be scrolled above the button
        item { Spacer(GlanceModifier.height(NewTaskButtonSize + NewTaskButtonMargin * 2)) }
    }
}

@Composable
private fun TaskRow(taskListId: TaskListId, task: TaskUIModel.Todo) {
    val context = LocalContext.current
    Row(
        GlanceModifier
            .fillMaxWidth()
            .padding(start = TaskRowStartPadding, end = TaskRowEndPadding)
            .clickable(actionStartActivity(context.openTaskIntent(taskListId, task.id))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (task.indent > 0) {
            Spacer(GlanceModifier.width(SubTaskIndent))
        }
        CircleIconButton(
            imageProvider = ImageProvider(R.drawable.ic_widget_circle_dashed_check),
            contentDescription = context.getString(R.string.widget_complete_task, task.title),
            onClick = actionRunCallback<CompleteTaskAction>(
                actionParametersOf(CompleteTaskAction.TaskIdKey to task.id.value)
            ),
            backgroundColor = null,
            contentColor = GlanceTheme.colors.onSurfaceVariant,
        )
        Column(GlanceModifier.defaultWeight().padding(vertical = 10.dp)) {
            Text(
                task.title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            if (task.notes.isNotBlank()) {
                Text(
                    task.notes,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                    maxLines = 2,
                )
            }
            TaskDates(task)
        }
    }
}

/** On the same line as long as there is enough room, the deadline first. */
@Composable
private fun TaskDates(task: TaskUIModel.Todo) {
    val context = LocalContext.current
    val deadline = context.deadlineLabel(task.deadlineRange)
    val dueDate = context.dueDateLabel(task.dateRange)
    if (deadline != null && dueDate != null) {
        val indent = if (task.indent > 0) SubTaskIndent else 0.dp
        val availableWidth = LocalSize.current.width - TaskRowStartPadding - indent - CompleteButtonSize - TaskRowEndPadding
        val neededWidth = context.dateLabelWidth(deadline) + DateSpacing + context.dateLabelWidth(dueDate)
        if (neededWidth <= availableWidth) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TaskDate(R.drawable.ic_widget_target, deadline, task.deadlineRange)
                Spacer(GlanceModifier.width(DateSpacing))
                TaskDate(R.drawable.ic_widget_calendar_days, dueDate, task.dateRange)
            }
        } else {
            TaskDate(R.drawable.ic_widget_target, deadline, task.deadlineRange)
            TaskDate(R.drawable.ic_widget_calendar_days, dueDate, task.dateRange)
        }
    } else if (deadline != null) {
        TaskDate(R.drawable.ic_widget_target, deadline, task.deadlineRange)
    } else if (dueDate != null) {
        TaskDate(R.drawable.ic_widget_calendar_days, dueDate, task.dateRange)
    }
}

@Composable
private fun TaskDate(@DrawableRes icon: Int, label: String, dateRange: DateRange) {
    val color = when (dateRange) {
        is DateRange.Overdue -> GlanceTheme.colors.error
        is DateRange.Today -> GlanceTheme.colors.primary
        is DateRange.Later, DateRange.None -> GlanceTheme.colors.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, GlanceModifier.size(DateIconSize), color)
        Spacer(GlanceModifier.width(DateIconSpacing))
        Text(
            label,
            style = TextStyle(color = color, fontSize = DateFontSize, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

/** Glance can't tell whether a text fits. */
private fun Context.dateLabelWidth(label: String): Dp {
    val metrics = resources.displayMetrics
    val paint = Paint().apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, DateFontSize.value, metrics)
    }
    return DateIconSize + DateIconSpacing + ceil(paint.measureText(label) / metrics.density).dp
}

@Composable
private fun EmptyState(@DrawableRes icon: Int, title: String, description: String) {
    Column(
        GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable(actionStartActivity(LocalContext.current.appIntent())),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (LocalSize.current.height >= MinHeightForEmptyStateIcon) {
            Icon(icon, GlanceModifier.size(56.dp).padding(bottom = 8.dp), GlanceTheme.colors.primary)
        }
        Text(
            title,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
        )
        Text(
            description,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

@Composable
private fun Icon(
    @DrawableRes icon: Int,
    modifier: GlanceModifier,
    tint: ColorProvider = GlanceTheme.colors.onSurfaceVariant,
) {
    Image(
        ImageProvider(icon),
        contentDescription = null,
        modifier = modifier,
        colorFilter = ColorFilter.tint(tint),
    )
}

/** Same as from the launcher, the app is brought back as it was left. */
private fun Context.appIntent(): Intent =
    packageManager.getLaunchIntentForPackage(packageName) ?: Intent(this, MainActivity::class.java)

/** Opens the app on the task list of the task, scrolled to the task. */
private fun Context.openTaskIntent(taskListId: TaskListId, taskId: TaskId): Intent =
    appIntent().apply {
        // a data URI tells the clicks apart, extras alone would share one PendingIntent between the rows
        data = Uri.parse("$OPEN_TASK_URI_SCHEME://task/${taskListId.value}/${taskId.value}")
        putExtra(OPEN_TASK_LIST_ID_EXTRA, taskListId.value)
        putExtra(OPEN_TASK_ID_EXTRA, taskId.value)
    }

/** Extras of the intent that opens a task from the widget, read back by the app. */
internal const val OPEN_TASK_LIST_ID_EXTRA = "net.opatry.tasks.app.extra.OPEN_TASK_LIST_ID"
internal const val OPEN_TASK_ID_EXTRA = "net.opatry.tasks.app.extra.OPEN_TASK_ID"
internal const val OPEN_TASK_URI_SCHEME = "taskfolio"
