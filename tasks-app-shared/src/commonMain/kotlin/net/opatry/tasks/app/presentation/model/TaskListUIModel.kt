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

package net.opatry.tasks.app.presentation.model

import net.opatry.tasks.data.TaskListSorting
import kotlin.jvm.JvmInline


@JvmInline
value class TaskListId(val value: Long)

data class TaskListUIModel(
    val id: TaskListId,
    val title: String,
    val remainingTasks: Map<DateRange?, List<TaskUIModel.Todo>> = emptyMap(),
    val completedTasks: List<TaskUIModel.Done> = emptyList(),
    val sorting: TaskListSorting = TaskListSorting.Manual,
    val canDelete: Boolean = false,
    val isSelected: Boolean = false,
    /** Old tasks the user can be offered to mark as completed, none when there is nothing to offer. */
    val staleTaskIds: List<TaskId> = emptyList(),
) {
    fun containsTask(task: TaskUIModel, includeCompleted: Boolean = false): Boolean {
        return allRemainingTasks.contains(task)
                || (includeCompleted && completedTasks.contains(task))
    }

    fun hasBrokenIndentation() = allRemainingTasks.any { it.indent > 1 }

    val allRemainingTasks: List<TaskUIModel.Todo>
        get() = remainingTasks.values.flatten()
    val isEmpty: Boolean = allRemainingTasks.isEmpty() && completedTasks.isEmpty()
    val hasCompletedTasks: Boolean = completedTasks.isNotEmpty()
    val isEmptyRemainingTasksVisible: Boolean = allRemainingTasks.isEmpty() && hasCompletedTasks
}
