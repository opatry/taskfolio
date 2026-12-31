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

import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel

/** What a widget shows: the tasks of a list, or the lists to choose from. */
internal data class TaskWidgetState(
    val taskLists: List<TaskListUIModel>,
    val shownTaskList: TaskListUIModel?,
    val isChoosingTaskList: Boolean,
)

/** Until a list is chosen, or once the chosen one is deleted, the default list is shown. */
internal fun taskWidgetState(
    taskLists: List<TaskListUIModel>,
    chosenTaskListId: TaskListId?,
    isChoosingTaskList: Boolean,
): TaskWidgetState {
    val shownTaskList = taskLists.find { it.id == chosenTaskListId }
        ?: taskLists.defaultTaskList()
    return TaskWidgetState(
        taskLists = taskLists,
        shownTaskList = shownTaskList,
        isChoosingTaskList = isChoosingTaskList && taskLists.isNotEmpty(),
    )
}

/** The first list when there is no default one, null when there is no list at all. */
internal fun List<TaskListUIModel>.defaultTaskList(): TaskListUIModel? =
    // only the default list can't be deleted
    find { !it.canDelete } ?: firstOrNull()
