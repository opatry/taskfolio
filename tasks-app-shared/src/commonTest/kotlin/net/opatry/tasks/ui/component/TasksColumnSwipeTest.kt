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

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.ROW
import net.opatry.tasks.app.ui.component.SwipeToIndentTestTag.INDENT_ICON
import net.opatry.tasks.app.ui.component.TaskAction
import net.opatry.tasks.app.ui.component.TasksColumn
import net.opatry.tasks.data.TaskListSorting
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TasksColumnSwipeTest {

    private val actions = mutableListOf<TaskAction>()

    private fun ComposeUiTest.setTask(
        task: TaskUIModel.Todo,
        sorting: TaskListSorting = TaskListSorting.Manual,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        val taskList = createTaskList().copy(remainingTasks = mapOf(null to listOf(task)), sorting = sorting)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                TasksColumn(listOf(taskList), taskList, onTaskAction = actions::add)
            }
        }
    }

    private fun ComposeUiTest.swipe(distanceDp: Int) {
        onNodeWithTag(ROW).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(distanceDp.dp.toPx() / 10, 0f)) }
            up()
        }
        waitForIdle()
    }

    @Test
    fun when_swiping_toward_the_end_then_task_should_be_indented() = runComposeUiTest {
        val task = createTask(canIndent = true)
        setTask(task)
        swipe(120)
        assertEquals(listOf<TaskAction>(TaskAction.Indent(task)), actions)
    }

    @Test
    fun when_swiping_toward_the_start_then_task_should_be_unindented() = runComposeUiTest {
        val task = createTask(canUnindent = true)
        setTask(task)
        swipe(-120)
        assertEquals(listOf<TaskAction>(TaskAction.Unindent(task)), actions)
    }

    @Test
    fun when_layout_is_right_to_left_then_swipe_should_be_mirrored() = runComposeUiTest {
        val task = createTask(canIndent = true)
        setTask(task, layoutDirection = LayoutDirection.Rtl)
        swipe(-120)
        assertEquals(listOf<TaskAction>(TaskAction.Indent(task)), actions)
    }

    @Test
    fun when_swipe_is_too_short_then_nothing_should_happen() = runComposeUiTest {
        setTask(createTask(canIndent = true))
        swipe(40)
        assertEquals(emptyList(), actions)
    }

    @Test
    fun when_task_can_not_be_indented_then_swipe_should_not_indent() = runComposeUiTest {
        setTask(createTask(canIndent = false, canUnindent = true))
        swipe(120)
        assertEquals(emptyList(), actions.filterIsInstance<TaskAction.Indent>())
    }

    @Test
    fun when_list_is_not_manually_sorted_then_swipe_should_not_indent() = runComposeUiTest {
        setTask(createTask(canIndent = true), sorting = TaskListSorting.Title)
        swipe(120)
        assertEquals(emptyList(), actions.filterIsInstance<TaskAction.Indent>())
    }

    @Test
    fun when_swiping_then_icon_should_reveal_the_action() = runComposeUiTest {
        setTask(createTask(canIndent = true))
        onNodeWithTag(INDENT_ICON).assertDoesNotExist()
        onNodeWithTag(ROW).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(12.dp.toPx(), 0f)) }
        }
        onNodeWithTag(INDENT_ICON).assertIsDisplayed()
        onNodeWithTag(ROW).performTouchInput { up() }
        waitForIdle()
        onNodeWithTag(INDENT_ICON).assertDoesNotExist()
    }
}
