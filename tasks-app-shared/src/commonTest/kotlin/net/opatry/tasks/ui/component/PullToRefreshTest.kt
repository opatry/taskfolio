/*
 * Copyright (c) 2026 Olivier Patry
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
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.ui.component.TaskListScaffold
import net.opatry.tasks.app.ui.component.TaskListsColumn
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PullToRefreshTest {
    private var refreshCount = 0
    private var isRefreshing by mutableStateOf(false)

    private fun onRefresh() {
        refreshCount++
        isRefreshing = true
    }

    private fun ComposeUiTest.setScreen(content: @Composable () -> Unit) = setContent {
        Box(Modifier.size(400.dp, 600.dp).testTag("screen")) { content() }
    }

    private fun ComposeUiTest.pull() {
        onNodeWithTag("screen").performTouchInput { swipeDown(startY = height * .3f, endY = height * .95f) }
        waitForIdle()
    }

    @Test
    fun `when pulling task lists then should refresh`() = runComposeUiTest {
        setScreen {
            TaskListsColumn(List(3) { createTaskList() }, {}, {}, isRefreshing, ::onRefresh)
        }

        pull()

        assertEquals(1, refreshCount)
    }

    @Test
    fun `when pulling tasks then should refresh`() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 3)
        setScreen {
            TaskListScaffold(listOf(taskList), taskList, isRefreshing = isRefreshing, onRefresh = ::onRefresh)
        }

        pull()

        assertEquals(1, refreshCount)
    }

    @Test
    fun `when pulling an empty task list then should refresh`() = runComposeUiTest {
        val taskList = createTaskList()
        setScreen {
            TaskListScaffold(listOf(taskList), taskList, isRefreshing = isRefreshing, onRefresh = ::onRefresh)
        }

        pull()

        assertEquals(1, refreshCount)
    }

    @Test
    fun `when scrolling back to the top then should not refresh`() = runComposeUiTest {
        val taskList = createTaskList(remainingTaskCount = 50)
        setScreen {
            TaskListScaffold(listOf(taskList), taskList, isRefreshing = isRefreshing, onRefresh = ::onRefresh)
        }
        repeat(3) { onNodeWithTag("screen").performTouchInput { swipeUp() } }
        waitForIdle()

        pull()

        assertEquals(0, refreshCount)
    }
}
