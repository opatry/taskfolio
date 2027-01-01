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

package net.opatry.tasks.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import net.opatry.tasks.app.auth.SignInExpiration
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeMode
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_credits_item
import net.opatry.tasks.resources.app_name
import net.opatry.tasks.resources.navigation_settings
import net.opatry.tasks.resources.navigation_tasks
import net.opatry.tasks.resources.settings_theme
import net.opatry.tasks.resources.settings_theme_dark
import net.opatry.test.MainDispatcherRule
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class TasksAppNavigationTest {
    // the test thread stands for the main one, as the lifecycle checks it
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val appName = runBlocking { getString(Res.string.app_name) }
    private val tasksLabel = runBlocking { getString(Res.string.navigation_tasks) }
    private val settingsLabel = runBlocking { getString(Res.string.navigation_settings) }
    private val themeLabel = runBlocking { getString(Res.string.settings_theme) }
    private val darkLabel = runBlocking { getString(Res.string.settings_theme_dark) }
    private val creditsLabel = runBlocking { getString(Res.string.about_screen_credits_item) }

    private val taskRepository = mock<TaskRepository> {
        on { getTaskLists() } doReturn flowOf(emptyList())
        on { syncIssues } doReturn emptyFlow()
        on { hasUnsentChanges } doReturn flowOf(false)
        on { hasFetchedAllTasks } doReturn flowOf(true)
    }
    private val userViewModel = UserViewModel(mock(), mock(), mock(), mock(), mock(), taskRepository, SignInExpiration())
    private val tasksViewModel = TaskListsViewModel(mock(), taskRepository)

    private var settingsApp by mutableStateOf(SettingsApp("Settings app name", "1.0") { CREDITS_JSON })

    private val backInput = DirectNavigationEventInput()
    private val backDispatcherOwner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(backInput) }
    }

    private var registry = SaveableStateRegistry(null) { true }
    private var isShown by mutableStateOf(true)

    private fun ComposeUiTest.setTasksApp() {
        setContent {
            if (isShown) {
                CompositionLocalProvider(
                    LocalSaveableStateRegistry provides registry,
                    LocalNavigationEventDispatcherOwner provides backDispatcherOwner,
                ) {
                    // small enough for the settings to scroll
                    Box(Modifier.size(width = 400.dp, height = 300.dp)) {
                        TasksApp(settingsApp, userViewModel, tasksViewModel)
                    }
                }
            }
        }
        waitForIdle()
    }

    /** Drops the composition and creates it again from its saved state, as Android does on a process death. */
    private fun ComposeUiTest.recreate() {
        runOnIdle {
            registry = SaveableStateRegistry(registry.performSave()) { true }
            isShown = false
        }
        waitForIdle()
        runOnIdle { isShown = true }
        waitForIdle()
    }

    private fun ComposeUiTest.tab(label: String) = onNode(hasText(label) and isSelectable())

    private fun ComposeUiTest.assertOnTasks() {
        tab(tasksLabel).assertIsSelected()
        tab(settingsLabel).assertIsNotSelected()
        onNodeWithText(appName).assertExists()
        onNodeWithText(themeLabel).assertDoesNotExist()
    }

    private fun ComposeUiTest.assertOnSettings() {
        tab(settingsLabel).assertIsSelected()
        tab(tasksLabel).assertIsNotSelected()
        onNodeWithText(themeLabel).assertExists()
        onNodeWithText(appName).assertDoesNotExist()
    }

    private fun ComposeUiTest.pressBack() {
        runOnIdle {
            backInput.backStarted(NavigationEvent())
            backInput.backCompleted()
        }
        waitForIdle()
    }

    private fun ComposeUiTest.scrollToCredits() {
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText(creditsLabel))
    }

    private fun ComposeUiTest.settingsScroll() =
        onNode(hasScrollToNodeAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test
    fun `app starts on tasks`() = runComposeUiTest {
        setTasksApp()

        assertOnTasks()
    }

    @Test
    fun `selecting a tab shows its screen`() = runComposeUiTest {
        setTasksApp()

        tab(settingsLabel).performClick()
        assertOnSettings()

        tab(tasksLabel).performClick()
        assertOnTasks()
    }

    @Test
    fun `back from settings returns to tasks whatever the number of tab changes`() = runComposeUiTest {
        setTasksApp()
        repeat(2) {
            tab(settingsLabel).performClick()
            tab(tasksLabel).performClick()
        }
        tab(settingsLabel).performClick()

        pressBack()
        assertOnTasks()

        // nothing below the tasks
        pressBack()
        assertOnTasks()
    }

    @Test
    fun `settings scroll position is kept when switching tabs`() = runComposeUiTest {
        setTasksApp()
        tab(settingsLabel).performClick()
        scrollToCredits()
        val scroll = settingsScroll()
        assertTrue(scroll > 0f)

        tab(tasksLabel).performClick()
        tab(settingsLabel).performClick()

        assertEquals(scroll, settingsScroll())
    }

    @Test
    fun `settings start from the top again after going back`() = runComposeUiTest {
        setTasksApp()
        tab(settingsLabel).performClick()
        scrollToCredits()
        val scroll = settingsScroll()

        pressBack()
        tab(settingsLabel).performClick()

        assertEquals(0f, settingsScroll())
    }

    @Test
    fun `selecting the current tab again changes nothing`() = runComposeUiTest {
        setTasksApp()
        tab(settingsLabel).performClick()
        scrollToCredits()
        val scroll = settingsScroll()

        tab(settingsLabel).performClick()

        assertEquals(scroll, settingsScroll())
        pressBack()
        assertOnTasks()
    }

    @Test
    fun `selecting settings again keeps the credits open`() = runComposeUiTest {
        setTasksApp()
        tab(settingsLabel).performClick()
        scrollToCredits()
        onNodeWithText(creditsLabel).performClick()
        // loaded in the background
        waitUntilExactlyOneExists(hasText(CREDITED_LIBRARY))

        tab(settingsLabel).performClick()

        onNodeWithText(CREDITED_LIBRARY).assertExists()
    }

    @Test
    fun `settings shown follow their changes`() = runComposeUiTest {
        setTasksApp()
        tab(settingsLabel).performClick()
        onNodeWithText(darkLabel).assertDoesNotExist()

        runOnIdle { settingsApp = settingsApp.copy(themeMode = ThemeMode.Dark) }

        onNodeWithText(darkLabel).assertExists()
    }

    @Test
    fun `current tab is restored with the saved state`() = runComposeUiTest {
        setTasksApp()
        tab(settingsLabel).performClick()
        waitForIdle()

        recreate()

        assertOnSettings()
        pressBack()
        assertOnTasks()
    }

    private companion object {
        const val CREDITED_LIBRARY = "Some library"
        const val CREDITS_JSON = """{"libraries":[{"uniqueId":"some:library","name":"$CREDITED_LIBRARY","artifactVersion":"1.0","developers":[],"licenses":[]}],"licenses":{}}"""
    }
}
