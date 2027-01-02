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

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextRange
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.data.model.GoogleTasksLimits
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.currentDay
import net.opatry.tasks.app.ui.component.TaskEditMode
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheet
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.NOTES_FIELD
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SHEET_TITLE
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TASK_LIST_TITLE
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TITLE_FIELD
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TITLE_FIELD_ERROR_MESSAGE
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.VALIDATE_BUTTON
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_due_date_label_tomorrow
import net.opatry.tasks.resources.task_editor_sheet_edit_title
import net.opatry.tasks.resources.task_editor_sheet_new_subtask_title
import net.opatry.tasks.resources.task_editor_sheet_new_task_title
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class TaskEditorBottomSheetTest {
    @Test
    fun when_editMode_is_NewTask_then_title_should_be_for_new_task() = runComposeUiTest {
        lateinit var newTaskSheetTitle: String
        setContent {
            newTaskSheetTitle = stringResource(Res.string.task_editor_sheet_new_task_title)
            TaskEditorBottomSheet(
                editMode = TaskEditMode.NewTask,
                task = null,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(SHEET_TITLE)
            .assertIsDisplayed()
            .assertTextEquals(newTaskSheetTitle)

        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("")

        onNodeWithTag(NOTES_FIELD, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("")

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsNotEnabled()
    }

    @Test
    fun when_typing_title_beyond_google_tasks_max_length_then_title_should_stop_at_max_length() = runComposeUiTest {
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.NewTask,
                task = null,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true)
            .performTextInput("a".repeat(GoogleTasksLimits.TITLE_MAX_LENGTH + 10))

        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true)
            .assertTextEquals("a".repeat(GoogleTasksLimits.TITLE_MAX_LENGTH))
    }

    @Test
    fun when_typing_notes_beyond_google_tasks_max_length_then_notes_should_stop_at_max_length() = runComposeUiTest {
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.NewTask,
                task = null,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(NOTES_FIELD, useUnmergedTree = true)
            .performTextInput("n".repeat(GoogleTasksLimits.NOTES_MAX_LENGTH + 10))

        onNodeWithTag(NOTES_FIELD, useUnmergedTree = true)
            .assertTextEquals("n".repeat(GoogleTasksLimits.NOTES_MAX_LENGTH))
    }

    @Test
    fun when_editMode_is_Edit_then_title_should_be_for_task_edit() = runComposeUiTest {
        lateinit var editTaskSheetTitle: String
        setContent {
            editTaskSheetTitle = stringResource(Res.string.task_editor_sheet_edit_title)
            TaskEditorBottomSheet(
                editMode = TaskEditMode.Edit,
                task = TaskUIModel.Todo(
                    id = TaskId(1L),
                    title = "Task title",
                    notes = "Task notes",
                ),
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(SHEET_TITLE)
            .assertIsDisplayed()
            .assertTextEquals(editTaskSheetTitle)

        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Task title")

        onNodeWithTag(NOTES_FIELD, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Task notes")

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsEnabled()
    }

    @Test
    fun when_editMode_is_NewSubTask_then_title_should_be_for_new_subtask() = runComposeUiTest {
        lateinit var editTaskSheetTitle: String
        setContent {
            editTaskSheetTitle = stringResource(Res.string.task_editor_sheet_new_subtask_title)
            TaskEditorBottomSheet(
                editMode = TaskEditMode.NewSubTask,
                task = null,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(SHEET_TITLE)
            .assertIsDisplayed()
            .assertTextEquals(editTaskSheetTitle)
    }

    @Test
    fun when_editing_task_with_title_and_notes_and_due_date_then_all_fields_should_be_displayed() = runComposeUiTest {
        val task = TaskUIModel.Todo(
            id = TaskId(1L),
            title = "Task title",
            notes = "Task notes",
            dueDate = currentDay().plus(1, DateTimeUnit.DAY),
        )
        lateinit var tomorrowStr: String
        setContent {
            tomorrowStr = stringResource(Res.string.task_due_date_label_tomorrow)
            TaskEditorBottomSheet(
                editMode = TaskEditMode.Edit,
                task = task,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true)
            .assertTextEquals("Task title")

        onNodeWithTag(TITLE_FIELD_ERROR_MESSAGE)
            .assertDoesNotExist()

        onNodeWithTag(NOTES_FIELD, useUnmergedTree = true)
            .assertTextEquals("Task notes")

        onNodeWithTag(DUE_DATE_CHIP)
            .assertTextEquals(tomorrowStr)
    }

    @Test
    fun when_emptying_title_then_error_message_should_be_displayed_and_validate_button_disabled() = runComposeUiTest {
        val task = TaskUIModel.Todo(
            id = TaskId(1L),
            title = "Task title",
        )
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.Edit,
                task = task,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true)
            .performTextClearance()

        onNodeWithTag(TITLE_FIELD_ERROR_MESSAGE, useUnmergedTree = true)
            .assertIsDisplayed()

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsNotEnabled()
    }

    @Test
    fun when_validating_update_then_updated_values_should_be_notified() = runComposeUiTest {
        val task = TaskUIModel.Todo(
            id = TaskId(1L),
            title = "Task title",
            notes = "Task notes",
        )
        var newTitle: String? = null
        var newNotes: String? = null
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.Edit,
                task = task,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {},
                onValidate = { edition ->
                    newTitle = edition.title
                    newNotes = edition.notes
                },
            )
        }

        onNodeWithTag(TITLE_FIELD)
            // FIXME cursor should already be at the end of the text field
            .performTextInputSelection(TextRange(task.title.length))
        onNodeWithTag(TITLE_FIELD)
            .performTextInput(" and more")

        onNodeWithTag(NOTES_FIELD)
            .performTextClearance()

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsEnabled()
            .performClick()

        assertEquals("Task title and more", newTitle)
        assertEquals("", newNotes)
    }

    @Test
    fun when_canceling_then_sheet_should_be_dismissed() = runComposeUiTest {
        val task = TaskUIModel.Todo(
            id = TaskId(1L),
            title = "Task title",
            notes = "Task notes",
        )
        var isDismissed = false
        var validatedCalled = false
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.Edit,
                task = task,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Tasks"),
                onDismiss = {
                    isDismissed = true
                },
                onValidate = {
                    validatedCalled = true
                },
            )
        }

        onNodeWithTag(CANCEL_BUTTON, useUnmergedTree = true)
            .assertIsEnabled()
            .performClick()

        assertTrue(isDismissed)
        assertFalse(validatedCalled)
    }

    @Test
    fun when_showing_task_list_title_then_it_should_be_displayed() = runComposeUiTest {
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.NewTask,
                task = null,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Groceries"),
                showTaskListTitle = true,
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(TASK_LIST_TITLE)
            .assertTextEquals("Groceries")
    }

    @Test
    fun when_not_showing_task_list_title_then_it_should_not_exist() = runComposeUiTest {
        setContent {
            TaskEditorBottomSheet(
                editMode = TaskEditMode.NewTask,
                task = null,
                allTaskLists = emptyList(),
                selectedTaskList = TaskListUIModel(id = TaskListId(100), "Groceries"),
                onDismiss = {},
                onValidate = {},
            )
        }

        onNodeWithTag(TASK_LIST_TITLE)
            .assertDoesNotExist()
    }
}
