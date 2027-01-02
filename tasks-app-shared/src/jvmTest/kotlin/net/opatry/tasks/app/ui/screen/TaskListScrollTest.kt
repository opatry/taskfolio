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

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import net.opatry.tasks.app.presentation.InMemoryTaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.TASKS_COLUMN
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.ui.component.createTask
import net.opatry.tasks.ui.component.createTaskList
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class TaskListScrollTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val taskRepository = mock<TaskRepository> {
        on { getTaskLists() } doReturn flowOf(emptyList())
        on { syncIssues } doReturn emptyFlow()
        on { activeAccountId } doReturn flowOf(1L)
        on { accountIdentifications } doReturn emptyFlow()
        on { hasFetchedAllTasks } doReturn flowOf(true)
    }
    private val viewModel = TaskListsViewModel(mock(), taskRepository, InMemoryTaskCleanupSnoozeStorage())

    private fun longList(id: Long, name: String) = createTaskList(title = name).copy(
        id = TaskListId(id),
        remainingTasks = mapOf(null to (0..49).map { createTask(title = "$name $it") }),
    )

    @Test
    fun `each task list keeps its own scroll position`() = runComposeUiTest {
        val home = longList(1, "Home")
        val work = longList(2, "Work")
        var shown by mutableStateOf(home)
        setContent {
            TaskListDetailPane(viewModel, listOf(home, work), shown, isPaneVisible = true, onBack = null)
        }
        onNodeWithTag(TASKS_COLUMN).performScrollToIndex(30)

        shown = work
        waitForIdle()
        onNodeWithText("Work 0").assertIsDisplayed()

        shown = home
        waitForIdle()
        onNodeWithText("Home 30").assertIsDisplayed()
    }
}
