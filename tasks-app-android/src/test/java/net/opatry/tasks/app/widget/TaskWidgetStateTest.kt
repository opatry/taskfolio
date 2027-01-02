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

import kotlinx.datetime.TimeZone
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class TaskWidgetStateTest {
    private val groceries = TaskListUIModel(TaskListId(1), "Groceries", canDelete = true)
    private val default = TaskListUIModel(TaskListId(2), "My tasks", canDelete = false)
    private val work = TaskListUIModel(TaskListId(3), "Work", canDelete = true)

    private fun shown(taskLists: List<TaskListUIModel>, chosen: TaskListId?) =
        taskWidgetState(taskLists, chosen, isChoosingTaskList = false).shownTaskList

    @Test
    fun `given a chosen list then it is shown`() {
        assertEquals(work, shown(listOf(groceries, default, work), work.id))
    }

    @Test
    fun `given no chosen list then the default list is shown`() {
        assertEquals(default, shown(listOf(groceries, default, work), chosen = null))
    }

    @Test
    fun `given a chosen list, when it is deleted, then the default list is shown`() {
        assertEquals(default, shown(listOf(groceries, default), work.id))
    }

    @Test
    fun `given no default list then the first list is shown`() {
        assertEquals(groceries, shown(listOf(groceries, work), chosen = null))
    }

    @Test
    fun `given no list then there is nothing to choose from`() {
        val state = taskWidgetState(emptyList(), work.id, isChoosingTaskList = true)

        assertNull(state.shownTaskList)
        assertFalse(state.isChoosingTaskList)
    }

    @Test
    fun `the widget is redrawn right after midnight for the user`() {
        assertEquals(2.hours + 1.minutes, delayUntilNextDay(Instant.parse("2026-12-31T22:00:00Z"), TimeZone.UTC))
        assertEquals(24.hours + 1.minutes, delayUntilNextDay(Instant.parse("2027-01-01T00:00:00Z"), TimeZone.UTC))
        // midnight is an hour earlier in UTC
        assertEquals(1.hours + 1.minutes, delayUntilNextDay(Instant.parse("2026-12-31T22:00:00Z"), TimeZone.of("Europe/Paris")))
    }
}
