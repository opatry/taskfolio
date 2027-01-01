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

import LucideIcons
import Plus
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.ui.component.TaskListScaffoldTestTag.ADD_TASK_FAB
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.data.TaskListSorting
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter

@VisibleForTesting
object TaskListScaffoldTestTag {
    const val ADD_TASK_FAB = "TASK_LIST_SCAFFOLD_ADD_TASK_FAB"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskListScaffold(
    taskLists: List<TaskListUIModel>,
    selectedTaskList: TaskListUIModel,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onDeleteList: () -> Unit = {},
    onRepairList: () -> Unit = {},
    onSortList: (TaskListSorting) -> Unit = {},
    onEditList: (TaskListEditMenuAction) -> Unit = {},
    onNewTask: () -> Unit = {},
    onTaskAction: (TaskAction) -> Unit = {},
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    isFetchingUnknownTasks: Boolean = false,
    scrollToTaskId: TaskId? = null,
    onScrolledToTask: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TaskListTopAppBar(selectedTaskList, onSortList, onEditList)
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
        // FIXME should be driven by the NavigationRail
        floatingActionButton = {
            val canAddTask = !selectedTaskList.hasBrokenIndentation()
            // FIXME hides bottom of screen
            FloatingActionButton(
                onClick = onNewTask,
                modifier = Modifier
                    .animateFloatingActionButton(
                        visible = canAddTask,
                        alignment = Alignment.Center,
                    )
                    .then(
                        if (canAddTask) {
                            Modifier.testTag(ADD_TASK_FAB)
                        } else {
                            // stays composed once hidden, must not be reachable by keyboard nor accessibility services
                            Modifier
                                .focusProperties { canFocus = false }
                                .clearAndSetSemantics {}
                        }
                    )
            ) {
                Icon(LucideIcons.Plus, null)
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(isRefreshing, onRefresh, Modifier.padding(innerPadding)) {
            TasksColumn(
                taskLists = taskLists,
                selectedTaskList = selectedTaskList,
                onDeleteList = onDeleteList,
                onRepairList = onRepairList,
                onTaskAction = onTaskAction,
                isFetchingUnknownTasks = isFetchingUnknownTasks,
                scrollToTaskId = scrollToTaskId,
                onScrolledToTask = onScrolledToTask,
            )
        }
    }
}

@Preview
@Composable
private fun TaskListScaffoldPreview(
    @PreviewParameter(TaskListPreviewParameterProvider::class)
    taskList: TaskListUIModel,
) {
    TaskfolioThemedPreview {
        TaskListScaffold(
            taskLists = emptyList(),
            selectedTaskList = taskList,
        )
    }
}
