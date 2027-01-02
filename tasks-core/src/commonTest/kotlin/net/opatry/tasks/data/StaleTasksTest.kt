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

package net.opatry.tasks.data

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import net.opatry.tasks.data.model.TaskDataModel
import net.opatry.tasks.data.model.TaskListDataModel
import net.opatry.tasks.data.model.staleTaskIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

private val today = LocalDate(2027, 3, 1)

private fun task(id: Long, dueDaysAgo: Int?, isCompleted: Boolean = false, parentTaskId: Long? = null, deadline: LocalDate? = null) = TaskDataModel(
    id = id,
    title = "task$id",
    isCompleted = isCompleted,
    dueDate = dueDaysAgo?.let { today.minus(DatePeriod(days = it)).atStartOfDayIn(TimeZone.UTC) },
    deadline = deadline,
    lastUpdateDate = Instant.fromEpochMilliseconds(0),
    position = "00000000000000000000",
    indent = 0,
    isParentTask = false,
    parentTaskId = parentTaskId,
)

private fun staleTaskIds(vararg tasks: TaskDataModel) =
    TaskListDataModel(id = 1, title = "list", lastUpdate = Instant.fromEpochMilliseconds(0), tasks = tasks.toList(), sorting = TaskListSorting.Manual, isDefault = true)
        .staleTaskIds(today)

class StaleTasksTest {
    @Test
    fun `only uncompleted tasks due more than 30 days ago are stale`() {
        val ids = staleTaskIds(
            task(1, dueDaysAgo = 31),
            task(2, dueDaysAgo = 30),
            task(3, dueDaysAgo = null),
            task(4, dueDaysAgo = 90, isCompleted = true),
        )

        assertEquals(listOf(1L), ids)
    }

    @Test
    fun `an old task with a recent or undated subtask is left out`() {
        val ids = staleTaskIds(
            task(1, dueDaysAgo = 40),
            task(2, dueDaysAgo = 1, parentTaskId = 1),
            task(3, dueDaysAgo = 40),
            task(4, dueDaysAgo = null, parentTaskId = 3),
            task(5, dueDaysAgo = 40),
            task(6, dueDaysAgo = 40, parentTaskId = 5),
            task(7, dueDaysAgo = 40, parentTaskId = 1),
        )

        assertEquals(listOf(5L, 6L, 7L), ids)
    }

    @Test
    fun `an old task is left out until its deadline is over`() {
        val ids = staleTaskIds(
            task(1, dueDaysAgo = 40, deadline = LocalDate(2027, 2, 28)),
            task(2, dueDaysAgo = 40, deadline = today),
            task(3, dueDaysAgo = 40, deadline = LocalDate(2027, 4, 1)),
        )

        assertEquals(listOf(1L), ids)
    }
}
