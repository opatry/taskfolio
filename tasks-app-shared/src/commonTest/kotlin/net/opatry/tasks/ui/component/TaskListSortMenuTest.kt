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
import net.opatry.tasks.app.ui.component.TaskListSortMenu
import net.opatry.tasks.app.ui.component.TaskListSortMenuTestTag.SORT_DEADLINE
import net.opatry.tasks.app.ui.component.TaskListSortMenuTestTag.SORT_DUE_DATE
import net.opatry.tasks.app.ui.component.TaskListSortMenuTestTag.SORT_MANUAL
import net.opatry.tasks.app.ui.component.TaskListSortMenuTestTag.SORT_MENU
import net.opatry.tasks.app.ui.component.TaskListSortMenuTestTag.SORT_TITLE
import net.opatry.tasks.data.TaskListSorting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TaskListSortMenuTest {
    @Test
    fun when_not_expanded_then_SORT_MENU_should_not_be_displayed() = runComposeUiTest {
        val taskList = createTaskList()
        setContent {
            TaskListSortMenu(
                taskList = taskList,
                expanded = false,
                onDismiss = {},
                onSortingClick = {},
            )
        }

        onNodeWithTag(SORT_MENU)
            .assertDoesNotExist()
    }

    @Test
    fun when_expanded_then_SORT_MENU_should_be_displayed_with_all_sorting_actions_items() = runComposeUiTest {
        val taskList = createTaskList()
        setContent {
            TaskListSortMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onSortingClick = {},
            )
        }

        onNodeWithTag(SORT_MENU)
            .assertIsDisplayed()

        onNodeWithTag(SORT_MANUAL)
            .assertIsDisplayed()

        onNodeWithTag(SORT_DUE_DATE)
            .assertIsDisplayed()

        onNodeWithTag(SORT_TITLE)
            .assertIsDisplayed()
    }

    @Test
    fun when_dismissed_then_onDismiss_callback_should_be_fired() = runComposeUiTest {
        val taskList = createTaskList()
        var dismissed = false
        setContent {
            Column {
                Text("Dismiss")
                TaskListSortMenu(
                    taskList = taskList,
                    expanded = true,
                    onDismiss = {
                        dismissed = true
                    },
                    onSortingClick = {},
                )
            }
        }

        onNodeWithText("Dismiss")
            .performClick()

        assertTrue(dismissed)
    }

    @Test
    fun when_sorting_is_selected_then_corresponding_menu_item_should_be_disabled() = runComposeUiTest {
        val taskList = createTaskList().copy(sorting = TaskListSorting.Title)
        setContent {
            TaskListSortMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onSortingClick = {},
            )
        }

        onNodeWithTag(SORT_MANUAL)
            .assertIsDisplayed()
            .assertIsEnabled()

        onNodeWithTag(SORT_DUE_DATE)
            .assertIsDisplayed()
            .assertIsEnabled()

        onNodeWithTag(SORT_TITLE)
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun when_SORT_MANUAL_is_clicked_then_should_notify_Manual_sorting() = runComposeUiTest {
        val taskList = createTaskList().copy(sorting = TaskListSorting.Title)
        var sorting: TaskListSorting? = null
        setContent {
            TaskListSortMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onSortingClick = {
                    sorting = it
                },
            )
        }

        onNodeWithTag(SORT_MANUAL)
            .performClick()

        assertEquals(TaskListSorting.Manual, sorting, "Click on SORT_MANUAL should trigger Manual sort action")
    }

    @Test
    fun when_SORT_DUE_DATE_is_clicked_then_should_notify_DueDate_sorting() = runComposeUiTest {
        val taskList = createTaskList().copy(sorting = TaskListSorting.Manual)
        var sorting: TaskListSorting? = null
        setContent {
            TaskListSortMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onSortingClick = {
                    sorting = it
                },
            )
        }

        onNodeWithTag(SORT_DUE_DATE)
            .performClick()

        assertEquals(TaskListSorting.DueDate, sorting)
    }

    @Test
    fun when_SORT_TITLE_is_clicked_then_should_notify_Title_sorting() = runComposeUiTest {
        val taskList = createTaskList().copy(sorting = TaskListSorting.DueDate)
        var sorting: TaskListSorting? = null
        setContent {
            TaskListSortMenu(
                taskList = taskList,
                expanded = true,
                onDismiss = {},
                onSortingClick = {
                    sorting = it
                },
            )
        }

        onNodeWithTag(SORT_TITLE)
            .performClick()

        assertEquals(TaskListSorting.Title, sorting)
    }

    @Test
    fun when_SORT_DEADLINE_is_clicked_then_should_notify_Deadline_sorting() = runComposeUiTest {
        var sorting: TaskListSorting? = null
        setContent {
            TaskListSortMenu(
                taskList = createTaskList(),
                expanded = true,
                onDismiss = {},
                onSortingClick = {
                    sorting = it
                },
            )
        }

        onNodeWithTag(SORT_DEADLINE)
            .performClick()

        assertEquals(TaskListSorting.Deadline, sorting)
    }
}
