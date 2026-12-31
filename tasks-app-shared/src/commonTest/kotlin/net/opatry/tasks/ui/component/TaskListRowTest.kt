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

package net.opatry.tasks.ui.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import net.opatry.tasks.app.ui.component.TaskListRow
import net.opatry.tasks.app.ui.component.TaskListRowTestTag.LABEL
import net.opatry.tasks.app.ui.component.TaskListRowTestTag.REMAINING_TASKS_COUNT_BADGE
import net.opatry.tasks.app.ui.component.TaskListRowTestTag.REMAINING_TASKS_COUNT_BADGE_LABEL
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TaskListRowTest {

    @Test
    fun when_task_list_with_title_then_title_should_be_displayed() = runComposeUiTest {
        val taskList = createTaskList("Hello World!")
        setContent {
            TaskListRow(taskList) {}
        }

        // FIXME why useUnmergedTree is needed?
        onNodeWithTag(LABEL, useUnmergedTree = true)
            .assertTextContains("Hello World!")
    }

    @Test
    fun when_task_list_is_clicked_then_onClick_callback_should_be_triggered() = runComposeUiTest {
        val taskList = createTaskList()
        var clicked = false
        setContent {
            TaskListRow(taskList, Modifier.testTag("ROW")) {
                clicked = true
            }
        }

        onNodeWithTag("ROW")
            .assertIsEnabled()
            .performClick()

        assertTrue(clicked, "onClick callback should have been triggered")
    }

    @Test
    fun when_task_list_has_remaining_tasks_and_is_selected_then_badge_counter_should_be_hidden() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 0, isSelected = true)
        setContent {
            TaskListRow(taskList) {}
        }

        onNodeWithTag(REMAINING_TASKS_COUNT_BADGE, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun when_task_list_has_no_remaining_tasks_then_badge_counter_should_be_hidden() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 0)
        setContent {
            TaskListRow(taskList) {}
        }

        onNodeWithTag(REMAINING_TASKS_COUNT_BADGE, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun when_task_list_has_remaining_tasks_then_badge_counter_should_be_displayed_with_count() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 14)
        setContent {
            TaskListRow(taskList) {}
        }

        onNodeWithTag(REMAINING_TASKS_COUNT_BADGE, useUnmergedTree = true)
            .assertIsDisplayed()

        // FIXME why useUnmergedTree is needed?
        onNodeWithTag(REMAINING_TASKS_COUNT_BADGE_LABEL, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains(14.toString())
    }

    @Test
    fun when_task_list_has_more_than_999_remaining_tasks_then_badge_counter_should_be_displayed_with_999_plus_label() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1500)
        setContent {
            TaskListRow(taskList) {}
        }

        // FIXME why useUnmergedTree is needed?
        onNodeWithTag(REMAINING_TASKS_COUNT_BADGE, useUnmergedTree = true)
            .assertIsDisplayed()

        // FIXME why useUnmergedTree is needed?
        onNodeWithTag(REMAINING_TASKS_COUNT_BADGE_LABEL, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("999+")
    }
}