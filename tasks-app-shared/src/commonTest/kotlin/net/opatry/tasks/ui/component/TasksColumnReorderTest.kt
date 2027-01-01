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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.ui.component.CompletedTaskRowTestTag.COMPLETED_TASK_ROW
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.ROW
import net.opatry.tasks.app.ui.component.TaskAction
import net.opatry.tasks.app.ui.component.TasksColumn
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.COMPLETED_TASKS_TOGGLE
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.DRAGGED_TASK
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

    private fun ComposeUiTest.setTasksColumn(taskList: TaskListUIModel, height: Dp = 500.dp) = setContent {
        Box(Modifier.height(height)) {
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

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(a, b, parentTask = null)), actions)
    }

    @Test
    fun when_subtask_is_dropped_below_another_one_then_it_should_move_after_it() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        val (a1, a2, a3) = listOf("A1", "A2", "A3").map { createTask(it).copy(indent = 1) }
        setTasksColumn(taskListOf(a, a1, a2, a3, b))

        pickUp("A1")
        dragTo((centerOf("A2").y + centerOf("A3").y) / 2)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(a1, a2, parentTask = a)), actions)
    }

    @Test
    fun when_subtask_is_dropped_above_its_siblings_then_it_should_move_first_under_its_parent() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        val (b1, b2) = listOf("B1", "B2").map { createTask(it).copy(indent = 1) }
        setTasksColumn(taskListOf(a, b, b1, b2))

        pickUp("B2")
        dragTo((centerOf("B").y + centerOf("B1").y) / 2)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(b2, null, parentTask = b)), actions)
    }

    /** Drops A1 of a list made of A (A1, A2), B (B1) and C. */
    private fun checkSubtaskDrop(
        dropY: ComposeUiTest.() -> Float,
        expectedPrevious: String?,
        expectedParent: String?,
    ) = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        val (a1, a2, b1) = listOf("A1", "A2", "B1").map { createTask(it).copy(indent = 1) }
        val tasks = listOf(a, a1, a2, b, b1, c)
        // high enough not to scroll
        setTasksColumn(taskListOf(*tasks.toTypedArray()), height = 720.dp)

        val y = dropY()
        pickUp("A1")
        dragTo(y)
        drop()

        val expectedAction = TaskAction.MoveAfter(
            task = a1,
            previousTask = tasks.find { it.title == expectedPrevious },
            parentTask = tasks.find { it.title == expectedParent },
        )
        assertEquals(listOf<TaskAction>(expectedAction), actions)
    }

    private fun ComposeUiTest.rowBounds(title: String): Rect =
        onNode(hasTestTag(ROW) and hasAnyDescendant(hasText(title)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun when_subtask_is_dropped_on_the_top_of_a_task_then_it_should_become_the_top_level_task_before_it() =
        checkSubtaskDrop({ rowBounds("B").top + 5f }, expectedPrevious = "A", expectedParent = null)

    @Test
    fun when_subtask_is_dropped_on_the_bottom_of_the_last_subtask_then_it_should_be_under_the_same_parent() =
        checkSubtaskDrop({ rowBounds("B1").bottom - 5f }, expectedPrevious = "B1", expectedParent = "B")

    @Test
    fun when_subtask_is_dropped_between_a_task_and_its_subtasks_then_it_should_move_first_under_it() =
        checkSubtaskDrop({ rowBounds("B").bottom - 5f }, expectedPrevious = null, expectedParent = "B")

    @Test
    fun when_subtask_is_dropped_on_the_bottom_of_a_task_without_subtasks_then_it_should_become_the_top_level_task_after_it() =
        checkSubtaskDrop({ rowBounds("C").bottom - 5f }, expectedPrevious = "C", expectedParent = null)

    @Test
    fun when_subtask_is_dropped_above_all_tasks_then_it_should_become_the_first_top_level_task() =
        checkSubtaskDrop({ 1f }, expectedPrevious = null, expectedParent = null)

    @Test
    fun when_last_subtask_is_dropped_below_the_list_then_it_should_become_a_top_level_task() = runComposeUiTest {
        val a = createTask("A")
        val a1 = createTask("A1").copy(indent = 1)
        setTasksColumn(taskListOf(a, a1))

        val listBottom = rowBounds("A1").bottom
        pickUp("A1")
        dragTo(listBottom + 20f)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(a1, a, parentTask = null)), actions)
    }

    @Test
    fun when_only_subtask_is_dropped_right_below_its_parent_then_nothing_should_happen() = runComposeUiTest {
        val a = createTask("A")
        val a1 = createTask("A1").copy(indent = 1)
        setTasksColumn(taskListOf(a, a1))

        pickUp("A1")
        dragTo(rowBounds("A").bottom - 5f)
        drop()

        assertEquals(emptyList(), actions)
    }

    @Test
    fun when_task_is_dropped_above_all_others_then_it_should_move_first() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        setTasksColumn(taskListOf(a, b, c))

        pickUp("C")
        dragTo(1f)
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(c, null, parentTask = null)), actions)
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
    fun when_dragging_then_drop_line_should_be_displayed_even_where_the_task_was() = runComposeUiTest {
        val (a, b, c) = listOf("A", "B", "C").map { createTask(it) }
        setTasksColumn(taskListOf(a, b, c))

        pickUp("A")
        waitForIdle()
        onNodeWithTag(DROP_LINE).assertIsDisplayed()

        dragTo((centerOf("B").y + centerOf("C").y) / 2)
        onNodeWithTag(DROP_LINE).assertIsDisplayed()

        drop()
        onNodeWithTag(DROP_LINE).assertDoesNotExist()
    }

    @Test
    fun when_dragging_below_a_short_list_then_dragged_task_should_not_be_cut() = runComposeUiTest {
        val (a, b) = listOf("A", "B").map { createTask(it) }
        setTasksColumn(taskListOf(a, b))

        pickUp("B")
        listOf(centerOf("B").y + 60f, 5_000f, -5_000f).forEach { y ->
            dragTo(y)

            val draggedTask = onNodeWithTag(DRAGGED_TASK).fetchSemanticsNode()
            assertEquals(draggedTask.size.height.toFloat(), draggedTask.boundsInRoot.height, "dragged to $y")
        }
    }

    @Test
    fun when_holding_the_task_at_the_bottom_edge_then_list_should_scroll_to_reach_the_last_task() = runComposeUiTest {
        val tasks = List(30) { createTask("T$it") }
        setTasksColumn(taskListOf(*tasks.toTypedArray()))

        pickUp("T0")
        dragTo(onNodeWithTag(TASKS_COLUMN).fetchSemanticsNode().size.height - 1f)
        onNodeWithText("T29").assertIsDisplayed()
        drop()

        assertEquals(listOf<TaskAction>(TaskAction.MoveAfter(tasks.first(), tasks.last(), parentTask = null)), actions)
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

    @Test
    fun rows_should_keep_away_from_the_edges_even_when_dragged() = runComposeUiTest {
        val a = TaskUIModel.Todo(id = TaskId(1), title = "A")
        setTasksColumn(taskListOf(a).copy(completedTasks = listOf(createCompletedTask("Done"))))
        val column = onNodeWithTag(TASKS_COLUMN).getUnclippedBoundsInRoot()

        pickUp("A")
        waitForIdle()

        listOf(ROW, COMPLETED_TASK_ROW, COMPLETED_TASKS_TOGGLE, DRAGGED_TASK).forEach { tag ->
            val row = onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertEquals(column.left + 8.dp, row.left, "start of $tag")
            assertEquals(column.right - 8.dp, row.right, "end of $tag")
        }
        drop()
    }
}
