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

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import net.opatry.tasks.app.auth.SignInExpiration
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeMode
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.data.TaskListSorting
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.model.TaskListDataModel
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_credits_item
import net.opatry.tasks.resources.about_screen_privacy_policy_item
import net.opatry.tasks.resources.app_name
import net.opatry.tasks.resources.navigation_back_icon_content_desc
import net.opatry.tasks.resources.navigation_settings
import net.opatry.tasks.resources.navigation_tasks
import net.opatry.tasks.resources.settings_theme
import net.opatry.tasks.resources.settings_theme_dark
import net.opatry.tasks.resources.task_lists_screen_empty_list_title
import net.opatry.test.MainDispatcherRule
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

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
    private val privacyLabel = runBlocking { getString(Res.string.about_screen_privacy_policy_item) }
    private val noTasksLabel = runBlocking { getString(Res.string.task_lists_screen_empty_list_title) }
    private val backLabel = runBlocking { getString(Res.string.navigation_back_icon_content_desc) }
    private val creditsLabel = runBlocking { getString(Res.string.about_screen_credits_item) }

    private val groceries =
        TaskListDataModel(1, "Groceries", Instant.fromEpochSeconds(0), emptyList(), TaskListSorting.Manual, isDefault = true)
    private val taskLists = MutableStateFlow(emptyList<TaskListDataModel>())
    private val taskRepository = mock<TaskRepository> {
        on { getTaskLists() } doReturn taskLists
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
                    TasksApp(settingsApp, userViewModel, tasksViewModel)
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

    private fun startAndCompleteBack() {
        backInput.backStarted(NavigationEvent())
        backInput.backCompleted()
    }

    private fun ComposeUiTest.pressBack() {
        runOnIdle(::startAndCompleteBack)
        waitForIdle()
    }

    private fun ComposeUiTest.scrollToCredits() {
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText(creditsLabel))
    }

    private fun ComposeUiTest.settingsScroll() =
        onNode(hasScrollToNodeAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun ComposeUiTest.openCredits() {
        tab(settingsLabel).performClick()
        scrollToCredits()
        onNodeWithText(creditsLabel).performClick()
        // loaded in the background
        waitUntilExactlyOneExists(hasText(CREDITED_LIBRARY))
        waitForIdle()
    }

    // unmerged: a moving pane hides its content from accessibility services
    private fun ComposeUiTest.left(text: String) = onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().left

    /** Runs [action], then [check] in the middle of the transition it starts. */
    private fun ComposeUiTest.duringTransition(action: () -> Unit, check: () -> Unit) {
        mainClock.autoAdvance = false
        action()
        mainClock.advanceTimeBy(TRANSITION_MILLIS)
        check()
        mainClock.autoAdvance = true
        waitForIdle()
    }

    @Test
    fun `app starts on tasks`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()

        assertOnTasks()
    }

    @Test
    fun `selecting a tab shows its screen`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()

        tab(settingsLabel).performClick()
        assertOnSettings()

        tab(tasksLabel).performClick()
        assertOnTasks()
    }

    @Test
    fun `back from settings returns to tasks whatever the number of tab changes`() = runSkikoComposeUiTest(PhoneSize) {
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
    fun `settings scroll position is kept when switching tabs`() = runSkikoComposeUiTest(PhoneSize) {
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
    fun `settings start from the top again after going back`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        tab(settingsLabel).performClick()
        scrollToCredits()
        val scroll = settingsScroll()

        pressBack()
        tab(settingsLabel).performClick()

        assertEquals(0f, settingsScroll())
    }

    @Test
    fun `selecting the current tab again changes nothing`() = runSkikoComposeUiTest(PhoneSize) {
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
    fun `selecting settings again keeps the credits open`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openCredits()

        tab(settingsLabel).performClick()

        onNodeWithText(CREDITED_LIBRARY).assertExists()
    }

    @Test
    fun `settings shown follow their changes`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        tab(settingsLabel).performClick()
        onNodeWithText(darkLabel).assertDoesNotExist()

        runOnIdle { settingsApp = settingsApp.copy(themeMode = ThemeMode.Dark) }

        onNodeWithText(darkLabel).assertExists()
    }

    @Test
    fun `current tab is restored with the saved state`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        tab(settingsLabel).performClick()
        waitForIdle()

        recreate()

        assertOnSettings()
        pressBack()
        assertOnTasks()
    }

    @Test
    fun `root screens cross fade`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()

        duringTransition(action = { tab(settingsLabel).performClick() }) {
            onNodeWithText(appName).assertExists()
            onNodeWithText(themeLabel).assertExists()
        }
        assertOnSettings()

        duringTransition(action = { tab(tasksLabel).performClick() }) {
            onNodeWithText(appName).assertExists()
            onNodeWithText(themeLabel).assertExists()
        }
        assertOnTasks()
    }

    @Test
    fun `on a phone, back from credits returns to settings then to tasks`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openCredits()
        onNodeWithText(themeLabel).assertDoesNotExist()

        pressBack()
        onNodeWithText(CREDITED_LIBRARY).assertDoesNotExist()
        tab(settingsLabel).assertIsSelected()

        pressBack()
        assertOnTasks()
    }

    @Test
    fun `on a phone, credits come from the right and leave to the right`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openCredits()
        val settled = left(CREDITED_LIBRARY)

        duringTransition(action = ::startAndCompleteBack) {
            assertTrue(left(CREDITED_LIBRARY) > settled)
            assertTrue(left(privacyLabel) < settled)
        }

        onNodeWithText(CREDITED_LIBRARY).assertDoesNotExist()
    }

    @Test
    fun `on a phone, credits follow the back gesture and return when it is cancelled`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openCredits()
        val settled = left(CREDITED_LIBRARY)

        runOnIdle {
            backInput.backStarted(NavigationEvent())
            backInput.backProgressed(NavigationEvent(progress = .3f))
        }
        waitForIdle()
        val slightlyMoved = left(CREDITED_LIBRARY)
        assertTrue(slightlyMoved > settled)
        // settings show behind
        onNodeWithText(privacyLabel, useUnmergedTree = true).assertExists()

        runOnIdle { backInput.backProgressed(NavigationEvent(progress = .9f)) }
        waitForIdle()
        assertTrue(left(CREDITED_LIBRARY) > slightlyMoved)

        runOnIdle { backInput.backCancelled() }
        waitForIdle()
        assertEquals(settled, left(CREDITED_LIBRARY))
    }

    @Test
    fun `on a wide window, credits open beside the settings`() = runSkikoComposeUiTest(DesktopSize) {
        setTasksApp()
        tab(settingsLabel).performClick()
        val settingsLeft = left(themeLabel)

        openCredits()

        assertEquals(settingsLeft, left(themeLabel))
        assertTrue(left(CREDITED_LIBRARY) > settingsLeft + 300.dp)
        // nothing to go back to inside the settings
        pressBack()
        assertOnTasks()
    }

    @Test
    fun `on a phone, a task list is pushed and back slides it out`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = listOf(groceries)
        setTasksApp()
        onNodeWithText(noTasksLabel).assertDoesNotExist()

        var entering = 0.dp
        duringTransition(action = { onNodeWithText("Groceries").performClick() }) {
            entering = left(noTasksLabel)
        }
        val settled = left(noTasksLabel)
        assertTrue(entering > settled)

        duringTransition(action = ::startAndCompleteBack) {
            assertTrue(left(noTasksLabel) > settled)
        }
        onNodeWithText(noTasksLabel).assertDoesNotExist()
        assertNull(tasksViewModel.selectedTaskListId.value)
        assertOnTasks()
    }

    @Test
    fun `on a phone, an open task list has a back arrow instead of the app header`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = listOf(groceries)
        setTasksApp()
        onNodeWithText(appName).assertExists()
        onNodeWithContentDescription(backLabel).assertDoesNotExist()

        onNodeWithText("Groceries").performClick()
        waitForIdle()
        onNodeWithText(appName).assertDoesNotExist()

        onNodeWithContentDescription(backLabel).performClick()
        waitForIdle()
        onNodeWithText(appName).assertExists()
        assertNull(tasksViewModel.selectedTaskListId.value)
    }

    @Test
    fun `on a wide window, the app header stays above both panes, without back arrow`() = runSkikoComposeUiTest(DesktopSize) {
        taskLists.value = listOf(groceries)
        setTasksApp()

        onNodeWithText("Groceries").performClick()
        waitForIdle()

        onNodeWithText(noTasksLabel).assertExists()
        onNodeWithText(appName).assertExists()
        onNodeWithContentDescription(backLabel).assertDoesNotExist()
    }

    @Test
    fun `credits have a back arrow on a phone only`() {
        runSkikoComposeUiTest(PhoneSize) {
            setTasksApp()
            openCredits()

            onNodeWithContentDescription(backLabel).performClick()
            waitForIdle()

            onNodeWithText(CREDITED_LIBRARY).assertDoesNotExist()
            tab(settingsLabel).assertIsSelected()
        }
        runSkikoComposeUiTest(DesktopSize) {
            setTasksApp()
            openCredits()

            onNodeWithContentDescription(backLabel).assertDoesNotExist()
        }
    }

    @Test
    fun `on a phone, deleting the open task list returns to the task lists`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = listOf(groceries)
        setTasksApp()
        onNodeWithText("Groceries").performClick()
        waitForIdle()

        runOnIdle {
            tasksViewModel.deleteTaskList(TaskListId(groceries.id))
            taskLists.value = emptyList()
        }
        waitForIdle()

        onNodeWithText(appName).assertExists()
        onNodeWithContentDescription(backLabel).assertDoesNotExist()
    }

    @Test
    fun `on a phone, switching tabs keeps the task list open`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = listOf(groceries)
        setTasksApp()
        onNodeWithText("Groceries").performClick()
        waitForIdle()

        tab(settingsLabel).performClick()
        waitForIdle()
        tab(tasksLabel).performClick()
        waitForIdle()

        onNodeWithText(noTasksLabel).assertExists()
        onNodeWithContentDescription(backLabel).assertExists()
    }

    private companion object {
        /** Small enough for the settings to scroll. */
        val PhoneSize = Size(400f, 300f)
        val DesktopSize = Size(1200f, 800f)

        const val TRANSITION_MILLIS = 100L

        const val CREDITED_LIBRARY = "Some library"
        const val CREDITS_JSON = """{"libraries":[{"uniqueId":"some:library","name":"$CREDITED_LIBRARY","artifactVersion":"1.0","developers":[],"licenses":[]}],"licenses":{}}"""
    }
}
