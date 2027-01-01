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

package net.opatry.tasks.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.ui.component.TaskAction
import net.opatry.tasks.app.ui.component.TasksColumn
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.COMPLETED_TASKS_TOGGLE
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.DROP_LINE
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.TASKS_COLUMN
import net.opatry.tasks.data.TaskListSorting
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TasksColumnReorderTest {

    private val actions = mutableListOf<TaskAction>()

    private fun taskListOf(vararg tasks: TaskUIModel.Todo) =
        createTaskList().copy(remainingTasks = mapOf(null to tasks.toList()))

    private fun ComposeUiTest.setTasksColumn(taskList: TaskListUIModel) = setContent {
        Box(Modifier.height(500.dp)) {
            TasksColumn(listOf(taskList), taskList, onTaskAction = actions::add, showCompletedDefaultValue = true)
        }
    }

    private fun ComposeUiTest.centerOf(title: String): Offset =
        onNodeWithText(title).fetchSemanticsNode().boundsInRoot.center

    private fun ComposeUiTest.pickUp(title: String) {
        val start = centerOf(title)
        onNodeWithTag(TASKS_COLUMN).performTouchInput {
            down(start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(0f, 1f))
        }
    }

    private fun ComposeUiTest.dragTo(y: Float) {
        onNodeWithTag(TASKS_COLUMN).performTouchInput { moveTo(Offset(centerX, y)) }
        waitForIdle()
    }

    private fun ComposeUiTest.drop() {
        onNodeWithTag(TASKS_COLUMN).performTouchInput { up() }
        waitForIdle()
    }

    @Test
    fun when_task_is_dropped_below_a_subtask_then_it_should_move_after_the_parent_task() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        val b1 = createTask("B1").copy(indent = 1)
        setTasksColumn(taskListOf(a, b, b1, c))

        pickUp("A")
        dragTo((centerOf("B1").y + centerOf("C").y) / 2)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(a, b)), actions)
    }

    @Test
    fun when_subtask_is_dropped_below_another_one_then_it_should_move_after_it() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        val (a1, a2, a3) = listOf("A1", "A2", "A3").map { createTask(it).copy(indent = 1) }
        setTasksColumn(taskListOf(a, a1, a2, a3, b))

        pickUp("A1")
        dragTo((centerOf("A2").y + centerOf("A3").y) / 2)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(a1, a2)), actions)
    }

    @Test
    fun when_subtask_is_dropped_above_its_siblings_then_it_should_move_first_under_its_parent() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        val (b1, b2) = listOf("B1", "B2").map { createTask(it).copy(indent = 1) }
        setTasksColumn(taskListOf(a, b, b1, b2))

        pickUp("B2")
        dragTo((centerOf("B").y + centerOf("B1").y) / 2)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(b2, null)), actions)
    }

    @Test
    fun when_subtask_is_dropped_outside_of_its_parent_then_it_should_stay_under_it() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        val (a1, a2, b1) = listOf("A1", "A2", "B1").map { createTask(it).copy(indent = 1) }
        setTasksColumn(taskListOf(a, a1, a2, b, b1))

        pickUp("A1")
        dragTo(centerOf("B1").y + 20f)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(a1, a2)), actions)
    }

    @Test
    fun when_task_is_dropped_above_all_others_then_it_should_move_first() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        setTasksColumn(taskListOf(a, b, c))

        pickUp("C")
        dragTo(1f)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(c, null)), actions)
    }

    @Test
    fun when_task_is_dropped_where_it_was_then_nothing_should_happen() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        setTasksColumn(taskListOf(a, b, c))

        pickUp("B")
        dragTo(centerOf("B").y + 5f)
        drop()

        assertEquals(emptyList(), actions)
    }

    @Test
    fun when_dragging_then_drop_line_should_only_be_displayed_where_the_task_can_move() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        setTasksColumn(taskListOf(a, b, c))

        pickUp("A")
        waitForIdle()
        onNodeWithTag(DROP_LINE).assertDoesNotExist()

        dragTo((centerOf("B").y + centerOf("C").y) / 2)
        onNodeWithTag(DROP_LINE).assertIsDisplayed()

        drop()
        onNodeWithTag(DROP_LINE).assertDoesNotExist()
    }

    @Test
    fun when_holding_the_task_at_the_bottom_edge_then_list_should_scroll_to_reach_the_last_task() = runComposeUiTest {
        val tasks = List(30) { createTask("T$it") }
        setTasksColumn(taskListOf(*tasks.toTypedArray()))

        pickUp("T0")
        dragTo(onNodeWithTag(TASKS_COLUMN).fetchSemanticsNode().size.height - 1f)
        onNodeWithText("T29").assertIsDisplayed()
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(tasks.first(), tasks.last())), actions)
    }

    @Test
    fun when_first_visible_task_moves_then_list_should_not_scroll_along_with_it() = runComposeUiTest {
        val tasks = List(30) { createTask("T$it") }
        var taskList by mutableStateOf(taskListOf(*tasks.toTypedArray()))
        setContent {
            Box(Modifier.height(500.dp)) {
                TasksColumn(
                    listOf(taskList),
                    taskList,
                    onTaskAction = {
                        taskList = taskList.copy(remainingTasks = mapOf(null to listOf(tasks[1], tasks[2], tasks[0]) + tasks.drop(3)))
                    },
                )
            }
        }

        pickUp("T0")
        dragTo((centerOf("T2").y + centerOf("T3").y) / 2)
        drop()

        onNodeWithText("T1").assertIsDisplayed()
        onNodeWithText("T0").assertIsDisplayed()
    }

    @Test
    fun when_list_is_not_manually_sorted_then_task_should_not_be_draggable() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        setTasksColumn(taskListOf(a, b, c).copy(sorting = TaskListSorting.Title))

        pickUp("A")
        dragTo(centerOf("C").y + 20f)
        drop()

        assertEquals(emptyList(), actions.filterIsInstance<TaskAction.MoveAfter>())
    }

    @Test
    fun when_dragging_a_completed_task_then_it_should_not_move() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        setTasksColumn(taskListOf(a, b).copy(completedTasks = listOf(createCompletedTask("Done"))))
        onNodeWithTag(COMPLETED_TASKS_TOGGLE).assertIsDisplayed()

        pickUp("Done")
        dragTo(1f)
        drop()

        assertEquals(emptyList(), actions.filterIsInstance<TaskAction.MoveAfter>())
    }
}
