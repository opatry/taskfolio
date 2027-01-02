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

import androidx.compose.material3.DividerDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.app.auth.SignInExpiration
import net.opatry.tasks.app.presentation.CreditsGroup
import net.opatry.tasks.app.presentation.CreditsLibrary
import net.opatry.tasks.app.presentation.InMemoryTaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeMode
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.signOutButton
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.TEXT_FIELD
import net.opatry.tasks.app.ui.component.EmptyStatesTestTag.NO_TASK_LISTS_EMPTY_STATE_CREATE_LIST_BUTTON
import net.opatry.tasks.app.ui.component.LiftOnScrollTestTag.LIFTED_HEADER
import net.opatry.tasks.app.ui.component.TaskListsPaneTestTag.TASK_LIST_ROW
import net.opatry.tasks.app.ui.component.TasksColumnTestTag.TASKS_COLUMN
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.screen.SettingsScreenTestTag.APP_INFO
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.TaskListSorting
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.UserDao
import net.opatry.tasks.data.entity.UserEntity
import net.opatry.tasks.data.model.TaskDataModel
import net.opatry.tasks.data.model.TaskListDataModel
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_credits_item
import net.opatry.tasks.resources.about_screen_privacy_policy_item
import net.opatry.tasks.resources.app_name
import net.opatry.tasks.resources.navigation_back_icon_content_desc
import net.opatry.tasks.resources.navigation_close_icon_content_desc
import net.opatry.tasks.resources.navigation_settings_icon_content_desc
import net.opatry.tasks.resources.settings_copied
import net.opatry.tasks.resources.settings_theme
import net.opatry.tasks.resources.settings_theme_dark
import net.opatry.tasks.resources.settings_title
import net.opatry.tasks.resources.task_lists_screen_empty_list_title
import net.opatry.test.MainDispatcherRule
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class TasksAppNavigationTest {
    // the test thread stands for the main one, as the lifecycle checks it
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val appName = runBlocking { getString(Res.string.app_name) }
    private val openSettingsLabel = runBlocking { getString(Res.string.navigation_settings_icon_content_desc) }
    private val closeLabel = runBlocking { getString(Res.string.navigation_close_icon_content_desc) }
    private val settingsLabel = runBlocking { getString(Res.string.settings_title) }
    private val themeLabel = runBlocking { getString(Res.string.settings_theme) }
    private val darkLabel = runBlocking { getString(Res.string.settings_theme_dark) }
    private val privacyLabel = runBlocking { getString(Res.string.about_screen_privacy_policy_item) }
    private val noTasksLabel = runBlocking { getString(Res.string.task_lists_screen_empty_list_title) }
    private val backLabel = runBlocking { getString(Res.string.navigation_back_icon_content_desc) }
    private val copiedLabel = runBlocking { getString(Res.string.settings_copied) }
    private val creditsLabel = runBlocking { getString(Res.string.about_screen_credits_item) }

    /** Leaves the one of the computer alone. */
    private val clipboard = object : ClipboardManager {
        private var text: AnnotatedString? = null

        override fun getText() = text

        override fun setText(annotatedString: AnnotatedString) {
            text = annotatedString
        }
    }

    private val groceries =
        TaskListDataModel(1, "Groceries", Instant.fromEpochSeconds(0), emptyList(), TaskListSorting.Manual, isDefault = true)
    private val longGroceries = groceries.copy(tasks = List(30) {
        TaskDataModel(
            id = it + 1L,
            title = "Task $it",
            lastUpdateDate = Instant.fromEpochSeconds(0),
            position = it.toString().padStart(2, '0'),
            indent = 0,
            isParentTask = false,
        )
    })
    private val taskLists = MutableStateFlow(emptyList<TaskListDataModel>())
    private val taskRepository = mock<TaskRepository> {
        on { getTaskLists() } doReturn taskLists
        on { syncIssues } doReturn emptyFlow()
        on { activeAccountId } doReturn flowOf(1L)
        on { accountIdsWithUnsentChanges } doReturn flowOf(emptySet())
        on { hasFetchedAllTasks } doReturn flowOf(true)
        on { accountIdentifications } doReturn emptyFlow()
    }
    private val userDao = mock<UserDao> {
        val user = UserEntity(id = 1, remoteId = "bob", name = USER_NAME, isSignedIn = true, isActive = true)
        onBlocking { getCurrentUser() } doReturn user
        on { getAccountsAsFlow() } doReturn flowOf(listOf(user))
    }
    private val accountConnector = mock<AccountConnector> {
        onBlocking { isConnected(any()) } doReturn true
        onBlocking { isIdentificationNeeded() } doReturn false
    }
    private val userViewModel =
        UserViewModel(mock(), userDao, mock(), accountConnector, mock(), taskRepository, SignInExpiration())
    private val tasksViewModel = TaskListsViewModel(mock(), taskRepository, InMemoryTaskCleanupSnoozeStorage())

    private var settingsApp by mutableStateOf(SettingsApp("Settings app name", "1.0", credits = MutableStateFlow(CREDITS)))

    private val backInput = DirectNavigationEventInput()
    private val backDispatcherOwner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(backInput) }
    }

    private var registry = SaveableStateRegistry(null) { true }
    private var isShown by mutableStateOf(true)

    @BeforeTest
    fun setUp() {
        // needed by the account section to sign in
        startKoin {
            modules(
                module {
                    single<GoogleAuthenticator> { mock() }
                    single<Logger> { mock() }
                }
            )
        }
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    private fun ComposeUiTest.setTasksApp() {
        userViewModel.refreshUserState()
        setContent {
            if (isShown) {
                CompositionLocalProvider(
                    LocalSaveableStateRegistry provides registry,
                    LocalNavigationEventDispatcherOwner provides backDispatcherOwner,
                    LocalClipboardManager provides clipboard,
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

    private fun ComposeUiTest.openSettings() {
        onNodeWithContentDescription(openSettingsLabel).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.assertOnTasks() {
        onNodeWithText(appName).assertExists()
        onNodeWithText(settingsLabel).assertDoesNotExist()
    }

    private fun ComposeUiTest.assertOnSettings() {
        onNodeWithText(settingsLabel).assertExists()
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
        openSettings()
        scrollToCredits()
        onNodeWithText(creditsLabel).performClick()
        waitUntilExactlyOneExists(hasText(CREDITED_LIBRARY))
        waitForIdle()
    }

    private fun ComposeUiTest.top(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot().top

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
    fun `the avatar opens the settings, which hold the account`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        onNodeWithText(USER_NAME).assertDoesNotExist()

        openSettings()

        assertOnSettings()
        onNodeWithText(USER_NAME).assertExists()
    }

    @Test
    fun `the cross closes the settings`() {
        listOf(PhoneSize, DesktopSize).forEach { size ->
            runSkikoComposeUiTest(size) {
                setTasksApp()
                openSettings()

                onNodeWithContentDescription(closeLabel).performClick()
                waitForIdle()

                assertOnTasks()
            }
        }
    }

    @Test
    fun `back from settings returns to tasks`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openSettings()

        pressBack()
        assertOnTasks()

        // nothing below the tasks
        pressBack()
        assertOnTasks()
    }

    @Test
    fun `settings start from the top again after going back`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openSettings()
        scrollToCredits()
        assertTrue(settingsScroll() > 0f)

        pressBack()
        openSettings()

        assertEquals(0f, settingsScroll())
    }

    @Test
    fun `settings shown follow their changes`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openSettings()
        onNodeWithText(darkLabel).assertDoesNotExist()

        runOnIdle { settingsApp = settingsApp.copy(themeMode = ThemeMode.Dark) }

        onNodeWithText(darkLabel).assertExists()
    }

    @Test
    fun `open settings are restored with the saved state`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openSettings()

        recreate()

        assertOnSettings()
        pressBack()
        assertOnTasks()
    }

    @Test
    fun `a new list being named is restored with the saved state`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        onNodeWithTag(NO_TASK_LISTS_EMPTY_STATE_CREATE_LIST_BUTTON).performClick()
        onNodeWithTag(TEXT_FIELD).performTextReplacement("Groceries")

        recreate()

        onNodeWithTag(TEXT_FIELD, useUnmergedTree = true).assertTextEquals("Groceries")
    }

    @Test
    fun `the sign out confirmation is restored with the saved state`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openSettings()
        onNodeWithTag(signOutButton(1)).performClick()

        recreate()

        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).assertExists()
    }

    @Test
    fun `settings slide up over the tasks and back down`() {
        listOf(PhoneSize, DesktopSize).forEach { size ->
            runSkikoComposeUiTest(size) {
                setTasksApp()
                val tasksTop = top(appName)

                var entering = 0.dp
                duringTransition(action = { onNodeWithContentDescription(openSettingsLabel).performClick() }) {
                    entering = top(settingsLabel)
                    assertEquals(tasksTop, top(appName))
                }
                val settled = top(settingsLabel)
                assertTrue(entering > settled)

                duringTransition(action = ::startAndCompleteBack) {
                    assertTrue(top(settingsLabel) > settled)
                    assertEquals(tasksTop, top(appName))
                }
                assertOnTasks()
            }
        }
    }

    @Test
    fun `settings follow the back gesture and return when it is cancelled`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openSettings()
        val settled = top(settingsLabel)

        runOnIdle {
            backInput.backStarted(NavigationEvent())
            backInput.backProgressed(NavigationEvent(progress = .5f))
        }
        waitForIdle()
        assertTrue(top(settingsLabel) > settled)
        onNodeWithText(appName).assertExists()

        runOnIdle { backInput.backCancelled() }
        waitForIdle()
        assertEquals(settled, top(settingsLabel))
        assertOnSettings()
    }

    @Test
    fun `on a phone, back from credits returns to settings then to tasks`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openCredits()
        onNodeWithText(themeLabel).assertDoesNotExist()

        pressBack()
        onNodeWithText(CREDITED_LIBRARY).assertDoesNotExist()
        assertOnSettings()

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
        openSettings()
        val settingsLeft = left(themeLabel)
        pressBack()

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
            assertOnSettings()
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
    fun `on a wide window, opening and closing settings keeps the task list open`() = runSkikoComposeUiTest(DesktopSize) {
        taskLists.value = listOf(groceries)
        setTasksApp()
        onNodeWithText("Groceries").performClick()
        waitForIdle()

        openSettings()
        pressBack()

        onNodeWithText(noTasksLabel).assertExists()
    }

    @Test
    fun `on a wide window, the credits are selected in the settings only while open`() = runSkikoComposeUiTest(DesktopSize) {
        setTasksApp()
        openSettings()

        onNodeWithText(creditsLabel).assertIsNotSelected()

        onNodeWithText(creditsLabel).performClick()
        waitUntilExactlyOneExists(hasText(CREDITED_LIBRARY))
        waitForIdle()

        onNode(hasText(creditsLabel) and isSelectable()).assertIsSelected()
    }

    @Test
    fun `on a phone, the credits are not selected once back in the settings`() = runSkikoComposeUiTest(PhoneSize) {
        setTasksApp()
        openCredits()
        pressBack()

        onNodeWithText(creditsLabel).assertIsNotSelected()
    }

    @Test
    fun `the account is aligned with the other settings`() = runSkikoComposeUiTest(DesktopSize) {
        setTasksApp()
        openSettings()

        assertEquals(left(themeLabel), left(USER_NAME))
    }

    @Test
    fun `copying the app info is confirmed, each time`() = runSkikoComposeUiTest(TallPhoneSize) {
        setTasksApp()
        openSettings()
        onNodeWithText(copiedLabel).assertDoesNotExist()

        repeat(2) {
            onNodeWithTag(APP_INFO).performClick()
            waitUntilExactlyOneExists(hasText(copiedLabel))
            waitUntilDoesNotExist(hasText(copiedLabel), timeoutMillis = 10_000)
        }
        assertEquals("Settings app name 1.0", clipboard.getText()?.text)
    }

    private fun ComposeUiTest.assertSpaceBelowLastRow(lastRow: SemanticsMatcher) {
        repeat(5) { onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() } }
        waitForIdle()

        val listBottom = onNode(hasScrollToNodeAction()).getUnclippedBoundsInRoot().bottom
        assertEquals(listBottom - 8.dp, onNode(lastRow).getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun `the last task list keeps away from the bottom`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = List(30) { groceries.copy(id = it + 1L, title = "List $it") }
        setTasksApp()

        assertSpaceBelowLastRow(hasText("List 29"))
    }

    @Test
    fun `the last setting keeps away from the bottom`() = runSkikoComposeUiTest(TallPhoneSize) {
        setTasksApp()
        openSettings()

        assertSpaceBelowLastRow(hasText(creditsLabel))
    }

    @Test
    fun `the last credit keeps away from the bottom`() = runSkikoComposeUiTest(Size(400f, 130f)) {
        setTasksApp()
        openCredits()

        assertSpaceBelowLastRow(hasText(CREDITED_LIBRARY))
    }

    /** Scrolls the only list shown, whose header must be lifted only once content is under it. */
    private fun ComposeUiTest.assertHeaderLiftsOnScroll() {
        onNodeWithTag(LIFTED_HEADER).assertDoesNotExist()

        onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() }
        waitForIdle()
        onNodeWithTag(LIFTED_HEADER).assertExists()

        repeat(5) { onNode(hasScrollToNodeAction()).performTouchInput { swipeDown() } }
        waitForIdle()
        onNodeWithTag(LIFTED_HEADER).assertDoesNotExist()
    }

    @Test
    fun `the header of the task lists lifts on scroll`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = List(30) { groceries.copy(id = it + 1L, title = "List $it") }
        setTasksApp()

        assertHeaderLiftsOnScroll()
    }

    @Test
    fun `the header of a task list lifts on scroll`() = runSkikoComposeUiTest(PhoneSize) {
        taskLists.value = listOf(longGroceries)
        setTasksApp()
        onNodeWithText("Groceries").performClick()
        waitForIdle()

        assertHeaderLiftsOnScroll()
    }

    @Test
    fun `the header of the settings lifts on scroll`() = runSkikoComposeUiTest(TallPhoneSize) {
        setTasksApp()
        openSettings()

        assertHeaderLiftsOnScroll()
    }

    @Test
    fun `the header of the credits lifts on scroll`() = runSkikoComposeUiTest(Size(400f, 130f)) {
        setTasksApp()
        openCredits()

        assertHeaderLiftsOnScroll()
    }

    @Test
    fun `on a wide window, the header of the open list reaches the divider`() = runSkikoComposeUiTest(DesktopSize) {
        taskLists.value = listOf(longGroceries)
        setTasksApp()
        onNodeWithText("Groceries").performClick()
        waitForIdle()
        onNodeWithTag(TASKS_COLUMN).performTouchInput { swipeUp() }
        waitForIdle()

        val rowRight = onNodeWithTag(TASK_LIST_ROW).getUnclippedBoundsInRoot().right
        val headerLeft = onNodeWithTag(LIFTED_HEADER).getUnclippedBoundsInRoot().left

        // only the divider between them, the margin of the row is part of it
        assertEquals(rowRight + DividerDefaults.Thickness, headerLeft)
    }

    private companion object {
        /** Small enough for the settings to scroll. */
        val PhoneSize = Size(400f, 400f)
        /** All the settings but the last ones are visible: loading a text while swiping blocks the test. */
        val TallPhoneSize = Size(400f, 700f)
        val DesktopSize = Size(1200f, 800f)

        const val TRANSITION_MILLIS = 100L

        const val USER_NAME = "Bob Razowski"
        const val CREDITED_LIBRARY = "Some library"
        val CREDITS = listOf(
            CreditsGroup(null, listOf(CreditsLibrary("some:library", CREDITED_LIBRARY, "1.0", null, emptyList()))),
        )
    }
}
