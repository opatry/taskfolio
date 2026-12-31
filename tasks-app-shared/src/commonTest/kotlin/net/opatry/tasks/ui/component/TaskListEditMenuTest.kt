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

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import net.opatry.tasks.app.ui.component.TaskListEditMenu
import net.opatry.tasks.app.ui.component.TaskListEditMenuAction
import net.opatry.tasks.app.ui.component.TaskListEditMenuTestTag.CLEAR_COMPLETED_TASKS
import net.opatry.tasks.app.ui.component.TaskListEditMenuTestTag.DELETE
import net.opatry.tasks.app.ui.component.TaskListEditMenuTestTag.DELETE_NOT_ALLOWED_NOTICE
import net.opatry.tasks.app.ui.component.TaskListEditMenuTestTag.EDIT_MENU
import net.opatry.tasks.app.ui.component.TaskListEditMenuTestTag.RENAME
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TaskListEditMenuTest {
    @Test
    fun when_not_expanded_then_EDIT_MENU_should_not_be_displayed() = runComposeUiTest {
        val taskList = createTaskList()
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = false,
                onDismiss = {},
                onAction = {},
            )
        }

        onNodeWithTag(EDIT_MENU)
            .assertDoesNotExist()
    }

    @Test
    fun when_expanded_then_EDIT_MENU_should_be_displayed_with_all_edit_actions_items() = runComposeUiTest {
        val taskList = createTaskList()
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {},
            )
        }

        onNodeWithTag(EDIT_MENU)
            .assertIsDisplayed()

        onNodeWithTag(RENAME)
            .assertIsDisplayed()

        onNodeWithTag(CLEAR_COMPLETED_TASKS)
            .assertIsDisplayed()

        onNodeWithTag(DELETE)
            .assertIsDisplayed()
    }

    @Test
    fun when_dismissed_then_onDismiss_callback_should_be_fired() = runComposeUiTest {
        val taskList = createTaskList()
        var dismissed = false
        setContent {
            Column {
                Text("Dismiss")
                TaskListEditMenu(
                    taskList = taskList,
                    expanded = true,
                    onDismiss = {
                        dismissed = true
                    },
                    onAction = {},
                )
            }
        }

        onNodeWithText("Dismiss")
            .performClick()

        assertTrue(dismissed)
    }

    @Test
    fun when_no_completed_tasks_then_CLEAR_COMPLETED_TASKS_should_be_disabled() = runComposeUiTest {
        val taskList = createTaskList(completedTaskCount = 0)
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {},
            )
        }

        onNodeWithTag(RENAME)
            .assertIsDisplayed()
            .assertIsEnabled()

        onNodeWithTag(CLEAR_COMPLETED_TASKS)
            .assertIsDisplayed()
            .assertIsNotEnabled()

        onNodeWithTag(DELETE)
            .assertIsDisplayed()
            .assertIsEnabled()
    }

    @Test
    fun when_some_completed_tasks_then_CLEAR_COMPLETED_TASKS_should_be_enabled() = runComposeUiTest {
        val taskList = createTaskList(completedTaskCount = 3)
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {},
            )
        }

        onNodeWithTag(RENAME)
            .assertIsDisplayed()
            .assertIsEnabled()

        onNodeWithTag(CLEAR_COMPLETED_TASKS)
            .assertIsDisplayed()
            .assertIsEnabled()

        onNodeWithTag(DELETE)
            .assertIsDisplayed()
            .assertIsEnabled()
    }

    @Test
    fun when_RENAME_is_clicked_then_should_notify_Rename_action() = runComposeUiTest {
        val taskList = createTaskList()
        var action: TaskListEditMenuAction? = null
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {
                    action = it
                },
            )
        }

        onNodeWithTag(RENAME)
            .performClick()

        assertEquals(TaskListEditMenuAction.Rename, action)
    }

    @Test
    fun when_CLEAR_COMPLETED_TASKS_is_clicked_then_should_notify_ClearCompletedTasks_action() = runComposeUiTest {
        val taskList = createTaskList(completedTaskCount = 1)
        var action: TaskListEditMenuAction? = null
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {
                    action = it
                },
            )
        }

        onNodeWithTag(CLEAR_COMPLETED_TASKS)
            .performClick()

        assertEquals(TaskListEditMenuAction.ClearCompletedTasks, action)
    }

    @Test
    fun when_DELETE_is_clicked_then_should_notify_Delete_action() = runComposeUiTest {
        val taskList = createTaskList()
        var action: TaskListEditMenuAction? = null
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {
                    action = it
                },
            )
        }

        onNodeWithTag(DELETE)
            .performClick()

        onNodeWithTag(DELETE_NOT_ALLOWED_NOTICE)
            .assertDoesNotExist()

        assertEquals(TaskListEditMenuAction.Delete, action)
    }

    @Test
    fun when_list_cannot_be_delete_then_DELETE_should_be_disabled_with_a_notice() = runComposeUiTest {
        val taskList = createTaskList(canBeDeleted = false)
        setContent {
            TaskListEditMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onAction = {},
            )
        }

        onNodeWithTag(DELETE, useUnmergedTree = true)
            .assertIsNotEnabled()

        onNodeWithTag(DELETE_NOT_ALLOWED_NOTICE, useUnmergedTree = true)
            .assertIsDisplayed()
    }
}