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

package net.opatry.tasks.data.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

private val StaleAge = DatePeriod(days = 30)

/**
 * The uncompleted tasks due more than 30 days before [today], which can be offered to be cleaned up.
 * A task whose deadline is still ahead is left out, whatever its due date.
 * A task having a subtask which isn't that old is left out, completing it would complete the subtask too.
 */
fun TaskListDataModel.staleTaskIds(today: LocalDate): List<Long> {
    val oldestRecentDate = today - StaleAge
    val subtasks = tasks.groupBy(TaskDataModel::parentTaskId)

    fun TaskDataModel.isOld(): Boolean {
        // due dates are days, stored at midnight UTC
        val dueDay = dueDate?.toLocalDateTime(TimeZone.UTC)?.date
        val deadline = deadline
        return dueDay != null && dueDay < oldestRecentDate && (deadline == null || deadline < today)
    }

    fun TaskDataModel.hasRecentSubtask(): Boolean =
        subtasks[id].orEmpty().any { (!it.isCompleted && !it.isOld()) || it.hasRecentSubtask() }

    return tasks
        .filter { !it.isCompleted && it.isOld() && !it.hasRecentSubtask() }
        .map(TaskDataModel::id)
}
