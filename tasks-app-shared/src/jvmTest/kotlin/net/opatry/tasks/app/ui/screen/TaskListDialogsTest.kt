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

package net.opatry.tasks.app.ui.screen

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import net.opatry.tasks.app.presentation.InMemoryTaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.ui.component.TaskDatePickerDialogTestTag.CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.TaskDatePickerDialogTestTag.RESET_BUTTON
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.TEXT_FIELD
import net.opatry.tasks.app.ui.component.LocalFocusOnOpen
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.MENU_ICON
import net.opatry.tasks.app.ui.component.RemainingTaskRowTestTag.ROW
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.DEADLINE_CHIP as SHEET_DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.DUE_DATE_CHIP as SHEET_DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.NOTES_FIELD
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.RESET_DEADLINE_BUTTON
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.RESET_DUE_DATE_BUTTON
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SET_DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SET_DUE_DATE_TODAY_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TITLE_FIELD
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.VALIDATE_BUTTON
import net.opatry.tasks.app.ui.component.TaskListEditMenuTestTag.RENAME
import net.opatry.tasks.app.ui.component.TaskListScaffoldTestTag.ADD_TASK_FAB
import net.opatry.tasks.app.ui.component.TaskListTopAppBarTestTag.MORE_MENU_ICON
import net.opatry.tasks.app.ui.component.TaskMenuTestTag.ADD_SUBTASK
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.task_due_date_label_today
import net.opatry.tasks.resources.task_due_date_label_tomorrow
import net.opatry.tasks.resources.task_due_date_update_cta
import net.opatry.tasks.ui.component.createTask
import net.opatry.tasks.ui.component.createTaskList
import net.opatry.tasks.ui.component.today
import net.opatry.test.MainDispatcherRule
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyBlocking
import kotlin.test.Test

/** Goes through the dialogs and sheets opened from an open task list. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class TaskListDialogsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val updateDateLabel = runBlocking { getString(Res.string.task_due_date_update_cta) }

    private val todayLabel = runBlocking { getString(Res.string.task_due_date_label_today) }
    private val tomorrowLabel = runBlocking { getString(Res.string.task_due_date_label_tomorrow) }

    private val tomorrow = today.plus(1, DateTimeUnit.DAY)
    private val task = createTask(title = "Renew passport", dueDate = tomorrow, canCreateSubTask = true)
    private val taskList = createTaskList(title = "Home").copy(remainingTasks = mapOf(null to listOf(task)))

    private val taskRepository = mock<TaskRepository> {
        on { getTaskLists() } doReturn flowOf(emptyList())
        on { syncIssues } doReturn emptyFlow()
        on { activeAccountId } doReturn flowOf(1L)
        on { accountIdentifications } doReturn emptyFlow()
        on { hasFetchedAllTasks } doReturn flowOf(true)
        onBlocking { createTask(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull()) } doReturn 1L
    }
    private val viewModel = TaskListsViewModel(mock(), taskRepository, InMemoryTaskCleanupSnoozeStorage())

    private var shownTaskList by mutableStateOf(taskList)
    private var registry = SaveableStateRegistry(null) { true }
    private var isShown by mutableStateOf(true)

    private fun ComposeUiTest.setTaskList() {
        setContent {
            if (isShown) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                    TaskListDetail(viewModel, listOf(shownTaskList), shownTaskList, onBack = null)
                }
            }
        }
        waitForIdle()
    }

    /** Drops the composition and creates it again from its saved state, as Android does on a rotation. */
    private fun ComposeUiTest.recreate(taskList: TaskListUIModel = shownTaskList) {
        runOnIdle {
            registry = SaveableStateRegistry(registry.performSave()) { true }
            isShown = false
        }
        waitForIdle()
        runOnIdle {
            shownTaskList = taskList
            isShown = true
        }
        waitForIdle()
    }

    private fun ComposeUiTest.assertTitle(title: String) {
        onNodeWithTag(TITLE_FIELD, useUnmergedTree = true).assertTextEquals(title)
    }

    @Test
    fun `given a task with a date when adding a subtask then it does not take the date of its parent`() = runComposeUiTest {
        setTaskList()

        onNodeWithTag(MENU_ICON).performClick()
        onNodeWithTag(ADD_SUBTASK).performClick()
        onNodeWithTag(TITLE_FIELD).performTextInput("Take photos")
        onNodeWithTag(VALIDATE_BUTTON).performClick()
        waitForIdle()

        verifyBlocking(taskRepository) { createTask(taskList.id.value, task.id.value, "Take photos", "", null) }
    }

    @Test
    fun `given a date removed from the picker when adding a task then its sheet is empty`() = runComposeUiTest {
        setTaskList()

        onNodeWithTag(DUE_DATE_CHIP).performClick()
        onNodeWithTag(RESET_BUTTON).performClick()
        waitForIdle()
        onNodeWithTag(ADD_TASK_FAB).performClick()

        assertTitle("")
    }

    @Test
    fun `when opening the sheet of a new task then its title is focused`() = runComposeUiTest {
        setTaskList()

        onNodeWithTag(ADD_TASK_FAB).performClick()

        onNodeWithTag(TITLE_FIELD).assertIsFocused()
    }

    @Test
    fun `when opening an existing task then its title is focused with the cursor at the end`() = runComposeUiTest {
        setTaskList()

        onNodeWithTag(ROW).performClick()

        onNodeWithTag(TITLE_FIELD).assertIsFocused()
        onNodeWithTag(TITLE_FIELD).performTextInput(" soon")
        assertTitle("Renew passport soon")
    }

    @Test
    fun `given an edited task when the screen is recreated then the sheet keeps what was typed`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(ROW).performClick()
        onNodeWithTag(TITLE_FIELD).performTextReplacement("Renew ID card")
        onNodeWithTag(NOTES_FIELD).performTextReplacement("At the town hall")

        recreate()

        assertTitle("Renew ID card")
        onNodeWithTag(VALIDATE_BUTTON).performClick()
        waitForIdle()
        verifyBlocking(taskRepository) {
            updateTask(task.id.value, "Renew ID card", "At the town hall", tomorrow.atStartOfDayIn(TimeZone.UTC), null)
        }
    }

    @Test
    fun `given the date picker of a task when the screen is recreated then it still applies to this task`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(DUE_DATE_CHIP).performClick()

        recreate()

        onNodeWithText(updateDateLabel).assertIsDisplayed()
        onNodeWithTag(RESET_BUTTON).performClick()
        waitForIdle()
        verifyBlocking(taskRepository) { updateTaskDueDate(task.id.value, null) }
    }

    @Test
    fun `given a task without date when choosing one in its sheet then it is only saved once validated`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(ADD_TASK_FAB).performClick()
        onNodeWithTag(TITLE_FIELD).performTextInput("Call the plumber")

        onNodeWithTag(SET_DUE_DATE_TODAY_CHIP).performClick()
        onNodeWithTag(SHEET_DUE_DATE_CHIP).assertTextEquals(todayLabel)
        verifyBlocking(taskRepository, never()) { createTask(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull()) }

        onNodeWithTag(VALIDATE_BUTTON).performClick()
        waitForIdle()
        verifyBlocking(taskRepository) {
            createTask(taskList.id.value, null, "Call the plumber", "", today.atStartOfDayIn(TimeZone.UTC))
        }
    }

    @Test
    fun `given the picker opened from a sheet when confirming then the sheet is still there with its text and the date`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(ROW).performClick()
        onNodeWithTag(TITLE_FIELD).performTextReplacement("Renew ID card")
        onNodeWithTag(SHEET_DUE_DATE_CHIP).performClick()

        recreate()
        onNodeWithTag(CONFIRM_BUTTON).performClick()

        onNodeWithTag(CONFIRM_BUTTON).assertDoesNotExist()
        assertTitle("Renew ID card")
        onNodeWithTag(SHEET_DUE_DATE_CHIP).assertTextEquals(tomorrowLabel)
    }

    @Test
    fun `when removing the date in the sheet then the task has none once validated`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(ROW).performClick()

        onNodeWithTag(RESET_DUE_DATE_BUTTON).performClick()
        onNodeWithTag(VALIDATE_BUTTON).performClick()
        waitForIdle()

        verifyBlocking(taskRepository) { updateTask(task.id.value, "Renew passport", "", null, null) }
    }

    @Test
    fun `given a list being renamed when the screen is recreated then the dialog keeps what was typed`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(MORE_MENU_ICON).performClick()
        onNodeWithTag(RENAME).performClick()
        onNodeWithTag(TEXT_FIELD).performTextReplacement("House")

        recreate()

        onNodeWithTag(TEXT_FIELD, useUnmergedTree = true).assertTextEquals("House")
    }

    @Test
    fun `given the dialog of a list when another one is open once restored then the dialog is gone`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(MORE_MENU_ICON).performClick()
        onNodeWithTag(RENAME).performClick()

        recreate(createTaskList(title = "Work"))

        onNodeWithTag(TEXT_FIELD).assertDoesNotExist()
    }

    @Test
    fun `given an edited task when it is deleted elsewhere then its sheet closes`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(ROW).performClick()

        runOnIdle { shownTaskList = taskList.copy(remainingTasks = emptyMap()) }

        onNodeWithTag(TITLE_FIELD).assertDoesNotExist()
    }

    @Test
    fun `given pictures are taken when opening a sheet then nothing is focused`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalFocusOnOpen provides false) {
                TaskListDetail(viewModel, listOf(taskList), taskList, onBack = null)
            }
        }

        onNodeWithTag(ROW).performClick()

        onNodeWithTag(TITLE_FIELD).assertIsNotFocused()
    }

    @Test
    fun `given the picker of a deadline when the screen is recreated then it still applies to the deadline`() = runComposeUiTest {
        shownTaskList = taskList.copy(remainingTasks = mapOf(null to listOf(task.copy(deadline = tomorrow))))
        setTaskList()
        onNodeWithTag(DEADLINE_CHIP).performClick()

        recreate()

        onNodeWithTag(RESET_BUTTON).performClick()
        waitForIdle()
        verifyBlocking(taskRepository) { updateTaskDeadline(task.id.value, null) }
        verifyBlocking(taskRepository, never()) { updateTaskDueDate(any(), anyOrNull()) }
    }

    @Test
    fun `given a deadline chosen in the sheet of a new task when validating then the task has it`() = runComposeUiTest {
        setTaskList()
        onNodeWithTag(ADD_TASK_FAB).performClick()
        onNodeWithTag(TITLE_FIELD).performTextInput("Call the plumber")

        onNodeWithTag(SET_DEADLINE_CHIP).performClick()
        // each day also has the year, in the language of the machine
        onAllNodes(hasText(today.year.toString(), substring = true) and isSelectable())[14].performClick()
        onNodeWithTag(CONFIRM_BUTTON).performClick()
        onNodeWithTag(SHEET_DEADLINE_CHIP).assertIsDisplayed()
        onNodeWithTag(VALIDATE_BUTTON).performClick()
        waitForIdle()

        verifyBlocking(taskRepository) {
            createTask(taskList.id.value, null, "Call the plumber", "", null, LocalDate(today.year, today.month, 15))
        }
    }

    @Test
    fun `when removing the deadline in the sheet then the task has none once validated`() = runComposeUiTest {
        shownTaskList = taskList.copy(remainingTasks = mapOf(null to listOf(task.copy(dueDate = null, deadline = tomorrow))))
        setTaskList()
        onNodeWithTag(ROW).performClick()

        onNodeWithTag(RESET_DEADLINE_BUTTON).performClick()
        onNodeWithTag(VALIDATE_BUTTON).performClick()
        waitForIdle()

        verifyBlocking(taskRepository) { updateTask(task.id.value, "Renew passport", "", null, null) }
    }
}
