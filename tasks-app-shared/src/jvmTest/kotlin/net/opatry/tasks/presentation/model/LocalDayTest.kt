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

package net.opatry.tasks.presentation.model

import net.opatry.tasks.app.presentation.asTaskUIModel
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.data.model.TaskDataModel
import kotlinx.datetime.toKotlinLocalDate
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock

/** The current day is the one of the user, in a time zone where it isn't the same as in UTC. */
class LocalDayTest {
    private val initialTimeZone = TimeZone.getDefault()

    @BeforeTest
    fun setUp() {
        // one of them is always on another day than UTC
        val isLate = LocalTime.now(ZoneOffset.UTC) >= LocalTime.NOON
        TimeZone.setDefault(TimeZone.getTimeZone(if (isLate) "Etc/GMT-14" else "Etc/GMT+12"))
    }

    @AfterTest
    fun tearDown() {
        TimeZone.setDefault(initialTimeZone)
    }

    @Test
    fun `a task planned for the day of the user is for today`() {
        val task = TaskUIModel.Todo(TaskId(1), "Task", dueDate = LocalDate.now().toKotlinLocalDate())

        assertIs<DateRange.Today>(task.dateRange)
    }

    @Test
    fun `a task completed now is completed on the day of the user`() {
        val now = Clock.System.now()
        val task = TaskDataModel(
            id = 1,
            title = "Task",
            isCompleted = true,
            completionDate = now,
            lastUpdateDate = now,
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        ).asTaskUIModel()

        assertIs<TaskUIModel.Done>(task)
        assertEquals(LocalDate.now().toKotlinLocalDate(), task.completionDate)
    }
}
