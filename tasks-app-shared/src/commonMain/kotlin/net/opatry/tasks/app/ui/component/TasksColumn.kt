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

import CheckCheck
import ChevronDown
import ChevronRight
import LucideIcons
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.ALL_TASKS_COMPLETED_EMPTY_STATE
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.COMPLETED_TASKS_TOGGLE
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.COMPLETED_TASKS_TOGGLE_LABEL
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.DATE_RANGE_STICKY_HEADER
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.DRAGGED_TASK
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.DROP_LINE
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.TASKS_COLUMN
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.data.TaskListSorting
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_list_pane_all_tasks_complete_desc
import net.opatry.tasks.resources.task_list_pane_all_tasks_complete_title
import net.opatry.tasks.resources.task_list_pane_completed_section_title_with_count
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@VisibleForTesting
object TasksColumnTestTag {
    const val ALL_TASKS_COMPLETED_EMPTY_STATE = "ALL_TASKS_COMPLETED_EMPTY_STATE"
    const val TASKS_COLUMN = "TASKS_COLUMN"
    const val DATE_RANGE_STICKY_HEADER = "DATE_RANGE_STICKY_HEADER_"
    const val COMPLETED_TASKS_TOGGLE = "COMPLETED_TASKS_TOGGLE"
    const val COMPLETED_TASKS_TOGGLE_LABEL = "COMPLETED_TASKS_TOGGLE_LABEL"
    const val DRAGGED_TASK = "DRAGGED_TASK"
    const val DROP_LINE = "DROP_LINE"
}

/** @param bottomPadding what covers the end of the list: the last task can be scrolled above it. */
@Composable
fun TasksColumn(
    taskLists: List<TaskListUIModel>,
    selectedTaskList: TaskListUIModel,
    onDeleteList: () -> Unit = {},
    onRepairList: () -> Unit = {},
    onTaskAction: (TaskAction) -> Unit = {},
    showCompletedDefaultValue: Boolean = false,
    scrollToTaskId: TaskId? = null,
    onScrolledToTask: () -> Unit = {},
    bottomPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onCleanUp: () -> Unit = {},
    onSnoozeCleanUp: () -> Unit = {},
) {
    var showCompleted by remember(selectedTaskList.id) { mutableStateOf(showCompletedDefaultValue) }
    // drag gestures outlive recompositions, they must read the latest values
    val currentTaskList by rememberUpdatedState(selectedTaskList)
    val currentOnTaskAction by rememberUpdatedState(onTaskAction)
    val reorder = remember(selectedTaskList.id) { TaskReorderState(listState) { currentTaskList } }
    val isManuallySorted = selectedTaskList.sorting == TaskListSorting.Manual
    val hapticFeedback = LocalHapticFeedback.current

    SideEffect {
        reorder.keepScrollPositionAfterDrop()
    }

    val autoScrollMaxSpeed = with(LocalDensity.current) { AutoScrollMaxSpeed.toPx() }
    LaunchedEffect(reorder, reorder.isAutoScrolling, autoScrollMaxSpeed) {
        reorder.autoScroll(autoScrollMaxSpeed)
    }

    LaunchedEffect(scrollToTaskId, selectedTaskList) {
        val taskId = scrollToTaskId ?: return@LaunchedEffect
        val index = selectedTaskList.indexOfRemainingTask(taskId)
        // the task is not in the list yet while the list is loading, keep asking until it is
        if (index != null) {
            listState.animateScrollToItem(index)
            onScrolledToTask()
        }
    }

    val isCleanUpOffered = selectedTaskList.staleTaskIds.isNotEmpty()
    LaunchedEffect(selectedTaskList.id, isCleanUpOffered) {
        // inserted above the first item, it would otherwise be left out of sight
        if (isCleanUpOffered && listState.firstVisibleItemIndex <= 1 && listState.firstVisibleItemScrollOffset == 0) {
            listState.scrollToItem(0)
        }
    }

    val state = when {
        selectedTaskList.isEmpty -> TasksColumnState.NoTasks
        selectedTaskList.hasBrokenIndentation() -> TasksColumnState.BrokenIndentation
        else -> TasksColumnState.Content
    }

    AppAnimatedContent(targetState = state) { currentState ->
        when (currentState) {
            TasksColumnState.NoTasks -> NoTasksEmptyState()
            TasksColumnState.BrokenIndentation -> BrokenListIndentationEmptyState(
                onDeleteList = onDeleteList,
                onRepairList = onRepairList,
            )

            TasksColumnState.Content -> {
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(TASKS_COLUMN)
                            .then(
                                when {
                                    isManuallySorted -> Modifier.reorderTasksOnLongPress(
                                        state = reorder,
                                        onPickUp = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                                        onDrop = { currentOnTaskAction(it) },
                                    )

                                    else -> Modifier
                                }
                            ),
                        userScrollEnabled = !reorder.isDragging,
                        contentPadding = PaddingValues(
                            start = RowHorizontalMargin,
                            top = 8.dp,
                            end = RowHorizontalMargin,
                            bottom = 8.dp + bottomPadding,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isCleanUpOffered) {
                            item(key = "cleanup") {
                                TaskCleanupCard(
                                    taskCount = selectedTaskList.staleTaskIds.size,
                                    onCleanUp = onCleanUp,
                                    onSnooze = onSnoozeCleanUp,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }

                        if (selectedTaskList.isEmptyRemainingTasksVisible) {
                            item(key = "all_tasks_complete") {
                                EmptyState(
                                    icon = LucideIcons.CheckCheck,
                                    title = stringResource(Res.string.task_list_pane_all_tasks_complete_title),
                                    description = stringResource(Res.string.task_list_pane_all_tasks_complete_desc),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp)
                                        .testTag(ALL_TASKS_COMPLETED_EMPTY_STATE)
                                        .animateItem(),
                                )
                            }
                        }

                        selectedTaskList.remainingTasks.forEach { (dateRange, tasks) ->
                            if (dateRange != null) {
                                stickyHeader(key = dateRange.key) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.background)
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = when (selectedTaskList.sorting) {
                                                TaskListSorting.Deadline -> dateRange.toDeadlineLabel(sectionLabel = true)
                                                TaskListSorting.Manual,
                                                TaskListSorting.DueDate,
                                                TaskListSorting.Title -> dateRange.toLabel(sectionLabel = true)
                                            },
                                            modifier = Modifier.testTag(DATE_RANGE_STICKY_HEADER + dateRange.key),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = dateRange.toColor(),
                                        )
                                    }
                                }
                            }
                            items(tasks, key = { it.id.value }) { task ->
                                SwipeToIndentBox(
                                    canIndent = isManuallySorted && task.canIndent && !reorder.isDragging,
                                    canUnindent = isManuallySorted && task.canUnindent && !reorder.isDragging,
                                    onIndent = { onTaskAction(TaskAction.Indent(task)) },
                                    onUnindent = { onTaskAction(TaskAction.Unindent(task)) },
                                    modifier = Modifier
                                        .animateItem()
                                        .alpha(if (task.id in reorder.draggedTaskIds) 0.3f else 1f),
                                ) {
                                    RemainingTaskRow(
                                        taskLists,
                                        task,
                                        // TODO could come from the UI mapper/UI state
                                        showDate = when (selectedTaskList.sorting) {
                                            TaskListSorting.Manual,
                                            TaskListSorting.Deadline,
                                            TaskListSorting.Title -> true
                                            TaskListSorting.DueDate -> dateRange is DateRange.Overdue
                                        },
                                        showDeadline = when (selectedTaskList.sorting) {
                                            TaskListSorting.Manual,
                                            TaskListSorting.DueDate,
                                            TaskListSorting.Title -> true
                                            TaskListSorting.Deadline -> dateRange is DateRange.Overdue
                                        },
                                        onAction = onTaskAction,
                                    )
                                }
                            }
                        }

                        if (selectedTaskList.hasCompletedTasks) {
                            stickyHeader(key = "completed") {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.background)
                                        .clickableRow { showCompleted = !showCompleted }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag(COMPLETED_TASKS_TOGGLE)
                                ) {
                                    RowWithIcon(
                                        icon = {
                                            when {
                                                showCompleted -> Icon(LucideIcons.ChevronDown, null)
                                                else -> Icon(LucideIcons.ChevronRight, null)
                                            }
                                        }
                                    ) {
                                        Text(
                                            stringResource(
                                                Res.string.task_list_pane_completed_section_title_with_count,
                                                selectedTaskList.completedTasks.size
                                            ),
                                            modifier = Modifier.testTag(COMPLETED_TASKS_TOGGLE_LABEL),
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                }
                            }
                        }

                        if (showCompleted) {
                            items(selectedTaskList.completedTasks, key = { it.id.value }) { task ->
                                CompletedTaskRow(
                                    task,
                                    onAction = onTaskAction,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }

                    TaskReorderOverlay(
                        reorder = reorder,
                        taskLists = taskLists,
                        modifier = Modifier
                            .matchParentSize()
                            .padding(horizontal = RowHorizontalMargin),
                    )
                }
            }
        }
    }
}

private sealed interface TasksColumnState {
    data object NoTasks : TasksColumnState
    data object BrokenIndentation : TasksColumnState
    data object Content : TasksColumnState
}

private val DateRange.key: String
    get() = when (this) {
        is DateRange.Overdue -> "overdue${numberOfDays}"
        is DateRange.Today -> "today"
        is DateRange.Later -> "later${numberOfDays}"
        DateRange.None -> "none"
    }

/**
 * Index of a remaining task among the items of the list, which also counts the section headers
 * the cleanup offer and the "all tasks complete" item, or null when the task is not a remaining one.
 */
private fun TaskListUIModel.indexOfRemainingTask(taskId: TaskId): Int? {
    var index = if (isEmptyRemainingTasksVisible) 1 else 0
    if (staleTaskIds.isNotEmpty()) index++
    remainingTasks.forEach { (dateRange, tasks) ->
        if (dateRange != null) index++
        val position = tasks.indexOfFirst { it.id == taskId }
        if (position >= 0) return index + position
        index += tasks.size
    }
    return null
}

/** The dragged task under the pointer, and a line where it would be dropped. */
@Composable
private fun TaskReorderOverlay(
    reorder: TaskReorderState,
    taskLists: List<TaskListUIModel>,
    modifier: Modifier = Modifier,
) {
    val dropTarget = reorder.dropTarget
    // the line fades out where it was
    var lastDropTarget by remember { mutableStateOf<TaskDropTarget?>(null) }
    SideEffect {
        dropTarget?.let { lastDropTarget = it }
    }

    Box(modifier) {
        reorder.draggedTask?.let { task ->
            Surface(
                modifier = Modifier
                    .offset { IntOffset(0, reorder.draggedRowY.roundToInt()) }
                    .clearAndSetSemantics { testTag = DRAGGED_TASK },
                shape = MaterialTheme.shapes.large,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
            ) {
                RemainingTaskRow(taskLists, task.copy(indent = dropTarget?.indent ?: task.indent), onAction = {})
            }
        }

        // above the dragged task, which would hide it
        AnimatedVisibility(
            visible = dropTarget != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val target = dropTarget ?: lastDropTarget ?: return@AnimatedVisibility
            val lineY by animateFloatAsState(target.lineY)
            val indentPadding by animateDpAsState(TaskIndentWidth * target.indent)
            Box(
                Modifier
                    .offset { IntOffset(0, (lineY - (DropLineThickness / 2).toPx()).roundToInt()) }
                    .padding(start = 12.dp + indentPadding, end = 12.dp)
                    .fillMaxWidth()
                    .height(DropLineThickness)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .testTag(DROP_LINE)
            )
        }
    }
}

private val DropLineThickness = 2.dp

/** Keeps the rounded shape of the rows away from the edges. */
private val RowHorizontalMargin = 8.dp

@Preview
@Composable
private fun TasksColumnPreview(
    @PreviewParameter(TaskListPreviewParameterProvider::class)
    taskList: TaskListUIModel,
) {
    TaskfolioThemedPreview {
        TasksColumn(
            taskLists = listOf(taskList),
            selectedTaskList = taskList,
            showCompletedDefaultValue = true
        )
    }
}
