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

package net.opatry.tasks.app.test.store

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.ui.TasksApp
import net.opatry.tasks.app.ui.component.LocalFocusOnOpen
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.theme.TaskfolioTheme
import net.opatry.tasks.data.TaskDao
import net.opatry.tasks.data.TaskListDao
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.mp.KoinPlatform
import java.io.File
import java.util.Locale

/**
 * Shows the real app with made up tasks and saves its screens, in every language of the store listing.
 * `tools/store/capture.sh` runs it; it is skipped in any other run.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class StoreScreenCaptureTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun onlyWhenCapturing() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("storeCapture").toBoolean())
    }

    @Test
    fun captureEnglish() = captureAll(StoreContent.English)

    @Test
    fun captureFrench() = captureAll(StoreContent.French)

    private fun captureAll(content: StoreContent) {
        val koin = KoinPlatform.getKoin()
        val taskListDao = koin.get<TaskListDao>()
        val accountId = signInStoreAccount()
        val listIds = runBlocking { content.insertInto(accountId, taskListDao, koin.get<TaskDao>()) }
        try {
            capture(content, listIds, "lists", list = null)
            capture(content, listIds, "work", StoreList.Work)
            capture(content, listIds, "subtasks", StoreList.Trip)
            // An existing task: its fields are filled without typing.
            capture(content, listIds, "edit", StoreList.Home) {
                val task = content.taskLists.first { it.key == StoreList.Home }.tasks.first()
                onNodeWithText(task.title).performSemanticsAction(SemanticsActions.OnClick)
                waitUntilExactlyOneExists(hasTestTag(TaskEditorBottomSheetTestTag.TITLE_FIELD), TIMEOUT)
            }
            capture(content, listIds, "done", StoreList.Groceries)
            capture(content, listIds, "dark", StoreList.Errands, isDark = true)
        } finally {
            runBlocking { listIds.values.forEach { taskListDao.deleteTaskList(it) } }
        }
    }

    private fun capture(
        content: StoreContent,
        listIds: Map<StoreList, Long>,
        name: String,
        list: StoreList?,
        isDark: Boolean = false,
        arrange: AndroidComposeUiTest<ComponentActivity>.() -> Unit = {},
    ) = runAndroidComposeUiTest<ComponentActivity> {
        val koin = KoinPlatform.getKoin()
        val userViewModel = koin.get<UserViewModel>()
        val tasksViewModel = koin.get<TaskListsViewModel>()
        userViewModel.refreshUserState()

        requireNotNull(activity).speak(content.locale)
        setContent {
            TaskfolioTheme(darkTheme = isDark) {
                // neither cursor nor keyboard in the pictures
                CompositionLocalProvider(LocalFocusOnOpen provides false) {
                    Surface(Modifier.statusBarsPadding()) {
                        TasksApp(SettingsApp("Taskfolio", "") { "" }, userViewModel, tasksViewModel)
                    }
                }
            }
        }
        val expectedList = content.taskLists.first { list == null || it.key == list }
        waitUntilExactlyOneExists(hasText(expectedList.title), TIMEOUT)
        // Selected once the screen is shown, to open it: an earlier selection doesn't.
        list?.let { tasksViewModel.selectTaskList(TaskListId(listIds.getValue(it))) }
        // The list slides in: a click during the move would miss its target.
        waitForIdle()
        arrange()
        waitForIdle()
        // Compose is idle before the window has drawn its last frame.
        Thread.sleep(SETTLE_MILLIS)

        save(content.locale, name)
    }

    /** Sets the language before any content, on the activity so that the bottom sheet, another window, follows too. */
    @Suppress("DEPRECATION")
    private fun ComponentActivity.speak(languageTag: String) = instrumentation.runOnMainSync {
        val locales = LocaleList(Locale.forLanguageTag(languageTag))
        LocaleList.setDefault(locales)
        val configuration = Configuration(resources.configuration).apply { setLocales(locales) }
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }

    /** Leaves out the status bar, which may hold the notifications of the owner of the device. */
    private fun AndroidComposeUiTest<ComponentActivity>.save(locale: String, name: String) {
        val decorView = requireNotNull(activity).window.decorView
        val statusBarHeight = ViewCompat.getRootWindowInsets(decorView)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot()) { "No screenshot of $name" }
        val app = Bitmap.createBitmap(screen, 0, statusBarHeight, screen.width, screen.height - statusBarHeight)
        val directory = File(instrumentation.targetContext.filesDir, "store/$locale").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            assertTrue(app.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val SETTLE_MILLIS = 500L
    }
}
