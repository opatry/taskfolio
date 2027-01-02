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

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.hasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.currentDay
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
class TaskWidgetContentTest {
    private val today = currentDay()
    private val milk = TaskUIModel.Todo(TaskId(10), "Buy milk", dueDate = today, notes = "2 bottles")
    private val bread = TaskUIModel.Done(TaskId(11), "Buy bread", completionDate = today)
    private val groceries = TaskListUIModel(
        id = TaskListId(1),
        title = "Groceries",
        remainingTasks = mapOf(null to listOf(milk)),
        completedTasks = listOf(bread),
    )
    private val work = TaskListUIModel(TaskListId(2), "Work")

    private fun widget(
        vararg taskLists: TaskListUIModel,
        isChoosingTaskList: Boolean = false,
        size: DpSize = DpSize(300.dp, 300.dp),
        test: GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest(timeout = 1.minutes) {
        setContext(RuntimeEnvironment.getApplication())
        setAppWidgetSize(size)
        provideComposable {
            GlanceTheme(TaskWidgetColors) {
                TaskWidgetContent(taskWidgetState(taskLists.toList(), taskLists.firstOrNull()?.id, isChoosingTaskList))
            }
        }
        test()
    }

    @Test
    fun `given remaining tasks then their title, notes and due date are shown, without completed tasks`() =
        widget(groceries, work) {
            onNode(hasText("Groceries")).assertExists()
            onNode(hasText("Buy milk")).assertExists()
            onNode(hasText("2 bottles")).assertExists()
            onNode(hasText("Today")).assertExists()
            onNode(hasText("Buy bread")).assertDoesNotExist()
        }

    @Test
    fun `given a remaining task then its button completes it`() = widget(groceries) {
        onNode(hasContentDescription("Complete “Buy milk”")).assertExists()
        onNode(
            hasRunCallbackClickAction<CompleteTaskAction>(actionParametersOf(CompleteTaskAction.TaskIdKey to milk.id.value))
        ).assertExists()
    }

    @Test
    fun `given a list then a task can be added, even when nothing remains`() {
        widget(groceries) { onNode(hasContentDescription("Add task")).assertExists() }
        widget(groceries.copy(remainingTasks = emptyMap())) { onNode(hasContentDescription("Add task")).assertExists() }
        widget(work) { onNode(hasContentDescription("Add task")).assertExists() }
    }

    @Test
    fun `given unfolded lists then each one can be chosen, instead of the tasks`() =
        widget(groceries, work, isChoosingTaskList = true) {
            onNode(hasText("Buy milk")).assertDoesNotExist()
            onNode(hasContentDescription("Add task")).assertDoesNotExist()
            onNode(
                hasRunCallbackClickAction<ChooseTaskListAction>(
                    actionParametersOf(ChooseTaskListAction.TaskListIdKey to work.id.value)
                )
            ).assertExists()
        }

    @Test
    fun `given only completed tasks then the work done is praised`() =
        widget(groceries.copy(remainingTasks = emptyMap())) {
            onNode(hasText("All tasks complete")).assertExists()
            onNode(hasText("Nice work!")).assertExists()
        }

    @Test
    fun `given a list without any task then it invites to plan`() = widget(work) {
        onNode(hasText("No tasks yet")).assertExists()
    }

    @Test
    fun `given no list then it invites to open the app`() = widget {
        onNode(hasText("Open the app to get started")).assertExists()
        onNode(hasContentDescription("Add task")).assertDoesNotExist()
    }

    private fun label(dueDate: LocalDate) =
        RuntimeEnvironment.getApplication().dueDateLabel(milk.copy(dueDate = dueDate).dateRange)

    @Test
    fun `due dates close to today are relative`() {
        assertEquals("2 weeks ago", label(today.minus(DatePeriod(days = 15))))
        assertEquals("Last week", label(today.minus(DatePeriod(days = 7))))
        assertEquals("6 days ago", label(today.minus(DatePeriod(days = 6))))
        assertEquals("Yesterday", label(today.minus(DatePeriod(days = 1))))
        assertEquals("Today", label(today))
        assertEquals("Tomorrow", label(today.plus(DatePeriod(days = 1))))
    }

    @Test
    @Config(qualifiers = "fr")
    fun `given a device in French then a distant due date is in French`() {
        val dateRange = DateRange.Later(LocalDate(2100, 2, 3), numberOfDays = 1000)

        assertEquals("3 févr. 2100", RuntimeEnvironment.getApplication().dueDateLabel(dateRange))
    }

    @Test
    fun `given a deadline then it is shown along with the due date, whatever the room`() {
        val task = milk.copy(title = "x", deadline = today.plus(DatePeriod(days = 1)))
        val taskList = groceries.copy(remainingTasks = mapOf(null to listOf(task)))

        listOf(DpSize(400.dp, 300.dp), DpSize(150.dp, 300.dp)).forEach { size ->
            widget(taskList, size = size) {
                onNode(hasText("Due tomorrow")).assertExists()
                onNode(hasText("Today")).assertExists()
            }
        }
    }

    @Test
    @Config(qualifiers = "fr")
    fun `given a device in French then deadlines are in French`() {
        val context = RuntimeEnvironment.getApplication()

        assertEquals("Limite : 3 févr. 2100", context.deadlineLabel(DateRange.Later(LocalDate(2100, 2, 3), numberOfDays = 1000)))
        assertEquals("Limite : aujourd’hui", context.deadlineLabel(DateRange.Today(today)))
        assertEquals(null, context.deadlineLabel(DateRange.None))
    }
}
