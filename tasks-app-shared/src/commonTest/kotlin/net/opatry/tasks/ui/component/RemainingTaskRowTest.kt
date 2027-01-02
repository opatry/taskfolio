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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import net.opatry.tasks.app.ui.component.DueDateUpdate
import net.opatry.tasks.app.ui.component.RemainingTaskRow
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.MENU_ICON
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.NOTES
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.ROW
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.TOGGLE_ICON
import net.opatry.tasks.app.ui.component.TaskAction
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.ADD_SUBTASK
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.DELETE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.DUE_TODAY
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.DUE_TOMORROW
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.INDENT
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_LIST
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_MENU
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_NEW_LIST
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.MOVE_TO_TOP
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.PICK_DEADLINE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.PICK_DUE_DATE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.RESET_DEADLINE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.RESET_DUE_DATE
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.TASK_MENU
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.UNINDENT
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_deadline_label
import net.opatry.tasks.resources.task_due_date_label_today
import net.opatry.tasks.resources.task_due_date_label_tomorrow
import net.opatry.tasks.resources.task_due_date_label_weeks_ago
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals


@OptIn(ExperimentalTestApi::class)
class RemainingTaskRowTest {
    @Test
    fun when_task_has_no_notes_and_no_due_date_then_row_should_have_title_and_no_notes_nor_due_date_chip() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first().copy(
            title = "My Task",
            notes = "",
            dueDate = null
        )
        setContent {
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithText("My Task")
            .assertIsDisplayed()

        onNodeWithTag(NOTES)
            .assertDoesNotExist()

        onNodeWithTag(DUE_DATE_CHIP)
            .assertDoesNotExist()
    }

    @Test
    fun when_task_has_notes_and_due_date_then_row_should_have_title_and_notes_and_date_chip() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first().copy(
            title = "My Task with notes & date",
            notes = "My notes",
            dueDate = today.minus(2, DateTimeUnit.WEEK)
        )
        lateinit var twoWeeksAgo: String
        setContent {
            twoWeeksAgo = pluralStringResource(Res.plurals.task_due_date_label_weeks_ago, 2, 2)
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithText("My Task with notes & date")
            .assertIsDisplayed()

        // FIXME why useUnmergedTree is needed?
        onNodeWithTag(NOTES, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("My notes")

        // FIXME why useUnmergedTree is needed?
        onNodeWithTag(DUE_DATE_CHIP, useUnmergedTree = true)
            .assertIsDisplayed()
            .onChildren()
            .assertCountEquals(1)
            .onFirst()
            .assertTextEquals(twoWeeksAgo)
    }

    @Test
    fun when_clicking_task_TOGGLE_ICON_then_should_trigger_ToggleCompletion_action() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(TOGGLE_ICON)
            .assertIsDisplayed()
            .performClick()

        assertEquals(TaskAction.ToggleCompletion(task), action, "Toggle completion action should have been triggered")
    }

    @Test
    fun when_clicking_MENU_ICON_then_should_display_task_menu() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first()
        setContent {
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithTag(TASK_MENU)
            .assertDoesNotExist()

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(TASK_MENU)
            .assertIsDisplayed()
    }

    @Test
    fun when_clicking_a_task_row_then_should_trigger_Edit_action() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(ROW)
            .performClick()

        assertEquals(TaskAction.Edit(task), action, "Click on row should trigger Edit action")
    }

    @Test
    fun when_clicking_DUE_DATE_CHIP_then_should_trigger_UpdateDueDate_with_Pick_action() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(DUE_DATE_CHIP)
            .assertIsDisplayed()
            .performClick()

        assertEquals(TaskAction.UpdateDueDate(task, DueDateUpdate.Pick), action, "UpdateDueDate Pick action should have been triggered")
    }

    @Test
    fun when_task_has_a_due_date_then_its_chip_has_a_48_dp_high_tap_area() = runComposeUiTest {
        val task = createTask(title = "My Task", dueDate = today)
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(emptyList(), task) { action = it }
        }

        onNodeWithTag(DUE_DATE_CHIP).assertTouchHeightIsEqualTo(48.dp)
        // just above the visible part of the chip
        onNodeWithTag(DUE_DATE_CHIP).performTouchInput { click(Offset(centerX, -6.dp.toPx())) }

        assertEquals(TaskAction.UpdateDueDate(task, DueDateUpdate.Pick), action)
    }

    @Test
    fun when_task_has_no_notes_and_no_due_date_then_it_takes_a_single_line() = runComposeUiTest {
        setContent {
            RemainingTaskRow(emptyList(), createTask(title = "My Task", dueDate = null)) {}
        }

        onNodeWithTag(ROW).assertHeightIsEqualTo(48.dp)
    }

    private fun ComposeUiTest.assertDueDateMenu(dueDate: LocalDate?, vararg items: String) {
        setContent {
            RemainingTaskRow(emptyList(), createTask(title = "My Task", dueDate = dueDate)) {}
        }
        onNodeWithTag(MENU_ICON).performClick()

        // from top to bottom
        val shownItems = listOf(PICK_DUE_DATE, DUE_TODAY, DUE_TOMORROW, RESET_DUE_DATE)
            .filter { onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty() }
            .sortedBy { onNodeWithTag(it).assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot().top }
        assertEquals(items.toList(), shownItems)
    }

    @Test
    fun when_task_has_no_due_date_then_its_menu_only_offers_to_set_one() = runComposeUiTest {
        assertDueDateMenu(dueDate = null, PICK_DUE_DATE, DUE_TODAY, DUE_TOMORROW)
    }

    @Test
    fun when_task_is_due_today_then_its_menu_offers_the_other_dates_or_none() = runComposeUiTest {
        assertDueDateMenu(dueDate = today, PICK_DUE_DATE, DUE_TOMORROW, RESET_DUE_DATE)
    }

    @Test
    fun when_task_is_due_tomorrow_then_its_menu_offers_the_other_dates_or_none() = runComposeUiTest {
        assertDueDateMenu(dueDate = today.plus(1, DateTimeUnit.DAY), PICK_DUE_DATE, DUE_TODAY, RESET_DUE_DATE)
    }

    @Test
    fun when_task_is_overdue_then_its_menu_offers_all_dates_or_none() = runComposeUiTest {
        assertDueDateMenu(dueDate = today.minus(1, DateTimeUnit.DAY), PICK_DUE_DATE, DUE_TODAY, DUE_TOMORROW, RESET_DUE_DATE)
    }

    @Test
    fun when_choosing_a_due_date_in_the_menu_then_should_trigger_its_action_and_close_the_menu() = runComposeUiTest {
        val task = createTask(title = "My Task", dueDate = today.minus(1, DateTimeUnit.DAY))
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(emptyList(), task) { action = it }
        }

        mapOf(
            DUE_TODAY to DueDateUpdate.Today,
            DUE_TOMORROW to DueDateUpdate.Tomorrow,
            PICK_DUE_DATE to DueDateUpdate.Pick,
            RESET_DUE_DATE to DueDateUpdate.Reset,
        ).forEach { (item, update) ->
            onNodeWithTag(MENU_ICON).performClick()
            onNodeWithTag(item).performClick()

            assertEquals(TaskAction.UpdateDueDate(task, update), action)
            onNodeWithTag(TASK_MENU).assertDoesNotExist()
        }
    }

    @Test
    fun when_canCreateSubTask_is_false_then_ADD_SUBTASK_menu_should_be_hidden() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canCreateSubTask = false)))
        )
        val task = taskList.allRemainingTasks.first()
        setContent {
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(ADD_SUBTASK)
            .assertDoesNotExist()
    }

    @Test
    fun when_canCreateSubTask_is_true_then_ADD_SUBTASK_menu_should_be_enabled_and_trigger_AddSubTask_action() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canCreateSubTask = true)))
        )
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(ADD_SUBTASK)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals(TaskAction.AddSubTask(task), action, "AddSubTask action should have been triggered")
    }

    @Test
    fun when_canMoveToTop_is_false_then_MOVE_TO_TOP_menu_should_be_hidden() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canMoveToTop = false)))
        )
        val task = taskList.allRemainingTasks.first()
        setContent {
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(MOVE_TO_TOP)
            .assertDoesNotExist()
    }

    @Test
    fun when_canMoveToTop_is_true_then_MOVE_TO_TOP_menu_should_be_enabled_and_trigger_MoveToTop_action() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canMoveToTop = true)))
        )
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(MOVE_TO_TOP)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals(TaskAction.MoveToTop(task), action, "MoveToTop action should have been triggered")
    }

    @Test
    fun when_canUnindent_is_false_then_UNINDENT_menu_should_be_hidden() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canUnindent = false)))
        )
        val task = taskList.allRemainingTasks.first()
        setContent {
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(UNINDENT)
            .assertDoesNotExist()
    }

    @Test
    fun when_canUnindent_is_true_then_UNINDENT_menu_should_be_enabled_and_trigger_Unindent_action() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canUnindent = true)))
        )
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(UNINDENT)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals(TaskAction.Unindent(task), action, "Unindent action should have been triggered")
    }

    @Test
    fun when_canIndent_is_false_then_INDENT_menu_should_be_hidden() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canIndent = false)))
        )
        val task = taskList.allRemainingTasks.first()
        setContent {
            RemainingTaskRow(listOf(taskList), task) {}
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(INDENT)
            .assertDoesNotExist()
    }

    @Test
    fun when_canIndent_is_true_then_INDENT_menu_should_be_enabled_and_trigger_Indent_action() = runComposeUiTest {
        val taskList = createTaskList().copy(
            remainingTasks = mapOf(null to listOf(createTask(canIndent = true)))
        )
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(INDENT)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals(TaskAction.Indent(task), action, "Indent action should have been triggered")
    }

    @Test
    fun when_clicking_on_MOVE_TO_NEW_LIST_menu_then_should_trigger_MoveToNewList_action() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(MOVE_TO).performClick()

        onNodeWithTag(MOVE_TO_NEW_LIST)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals(TaskAction.MoveToNewList(task), action, "MoveToNewList action should have been triggered")
    }

    @Test
    fun when_clicking_on_MOVE_TO_LIST_menu_then_should_trigger_MoveToList_action_with_chosen_list() = runComposeUiTest {
        val taskList1 = createTaskList(title = "list1", remainingTaskCount = 1)
        val taskList2 = createTaskList(title = "list2")
        val task = taskList1.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList1, taskList2), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(MOVE_TO).performClick()

        onAllNodesWithTag(MOVE_TO_LIST)
            .assertCountEquals(2)
            .onFirst()
            .assertTextEquals(taskList1.title)
            .assertIsNotEnabled()

        onAllNodesWithTag(MOVE_TO_LIST)
            .onLast()
            .assertTextEquals(taskList2.title)
            .assertIsEnabled()
            .performClick()

        assertEquals(TaskAction.MoveToList(task, taskList2), action, "MoveToList action should have been triggered on list2")
    }

    @Test
    fun when_opening_the_menu_then_the_lists_are_only_shown_once_MOVE_TO_is_clicked() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        setContent {
            RemainingTaskRow(listOf(taskList), taskList.allRemainingTasks.first()) {}
        }

        onNodeWithTag(MENU_ICON).performClick()
        onNodeWithTag(MOVE_TO_LIST).assertDoesNotExist()

        onNodeWithTag(MOVE_TO).performClick()
        onNodeWithTag(MOVE_TO_LIST).assertIsDisplayed()
        onNodeWithTag(TASK_MENU).assertIsDisplayed()
    }

    @Test
    fun when_moving_to_a_list_then_both_menus_are_closed_and_open_again_without_the_lists() = runComposeUiTest {
        val taskList1 = createTaskList(title = "list1", remainingTaskCount = 1)
        val taskList2 = createTaskList(title = "list2")
        setContent {
            RemainingTaskRow(listOf(taskList1, taskList2), taskList1.allRemainingTasks.first()) {}
        }
        onNodeWithTag(MENU_ICON).performClick()
        onNodeWithTag(MOVE_TO).performClick()

        onAllNodesWithTag(MOVE_TO_LIST).onLast().performClick()

        onNodeWithTag(MOVE_TO_MENU).assertDoesNotExist()
        onNodeWithTag(TASK_MENU).assertDoesNotExist()
        onNodeWithTag(MENU_ICON).performClick()
        onNodeWithTag(TASK_MENU).assertIsDisplayed()
        onNodeWithTag(MOVE_TO_MENU).assertDoesNotExist()
    }

    @Test
    fun when_clicking_on_DELETE_menu_then_should_trigger_the_Delete_action() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first()
        var action: TaskAction? = null
        setContent {
            RemainingTaskRow(listOf(taskList), task) {
                action = it
            }
        }

        onNodeWithTag(MENU_ICON)
            .assertIsDisplayed()
            .performClick()

        onNodeWithTag(DELETE)
            .assertIsDisplayed()
            .performClick()

        assertEquals(TaskAction.Delete(task), action, "Delete action should have been triggered")
    }

    @Test
    fun when_task_has_both_dates_then_each_one_has_its_chip_and_its_action() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first().copy(
            dueDate = today,
            deadline = today.plus(1, DateTimeUnit.DAY),
        )
        val actions = mutableListOf<TaskAction>()
        lateinit var dueTomorrow: String
        lateinit var today: String
        setContent {
            today = stringResource(Res.string.task_due_date_label_today)
            dueTomorrow = stringResource(Res.string.task_deadline_label, stringResource(Res.string.task_due_date_label_tomorrow).lowercase())
            RemainingTaskRow(listOf(taskList), task, onAction = actions::add)
        }

        onNodeWithTag(DEADLINE_CHIP).assertTextEquals(dueTomorrow).performClick()
        onNodeWithTag(DUE_DATE_CHIP).assertTextEquals(today).performClick()

        assertEquals(listOf(TaskAction.PickDeadline(task), TaskAction.UpdateDueDate(task, DueDateUpdate.Pick)), actions)
    }

    @Test
    fun when_task_has_no_deadline_then_its_menu_only_allows_to_set_one() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first().copy(deadline = null)
        val actions = mutableListOf<TaskAction>()
        setContent {
            RemainingTaskRow(listOf(taskList), task, onAction = actions::add)
        }

        onNodeWithTag(DEADLINE_CHIP).assertDoesNotExist()
        onNodeWithTag(MENU_ICON).performClick()
        onNodeWithTag(RESET_DEADLINE).assertDoesNotExist()
        onNodeWithTag(PICK_DEADLINE).performClick()

        assertEquals(listOf<TaskAction>(TaskAction.PickDeadline(task)), actions)
    }

    @Test
    fun when_task_has_a_deadline_then_its_menu_allows_to_remove_it() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 1)
        val task = taskList.allRemainingTasks.first().copy(deadline = today)
        val actions = mutableListOf<TaskAction>()
        setContent {
            RemainingTaskRow(listOf(taskList), task, onAction = actions::add)
        }

        onNodeWithTag(MENU_ICON).performClick()
        onNodeWithTag(RESET_DEADLINE).performClick()

        assertEquals(listOf<TaskAction>(TaskAction.ResetDeadline(task)), actions)
    }
}
