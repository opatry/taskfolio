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

package net.opatry.tasks.app.ui

import Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.ui.component.FakeRemoteErrorsBanner
import net.opatry.tasks.app.ui.component.AccountSection
import net.opatry.tasks.app.ui.component.NewTaskListDialog
import net.opatry.tasks.app.ui.component.ProfileIcon
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.screen.SettingsScreen
import net.opatry.tasks.app.ui.screen.TaskListsMasterDetail
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.app_name
import org.jetbrains.compose.resources.stringResource

@Serializable
enum class AppTasksScreen : NavKey {
    Tasks,
    Settings,
}

private const val MODAL_SLIDE_MILLIS = 300

/** A hint of the screen below during the back gesture, the rest once it is released. */
private val ModalPredictiveBackEasing = CubicBezierEasing(.4f, 0f, 1f, .6f)

// the fade out changes nothing, it only keeps the screen below until the modal one covers it
private fun modalEnter() =
    slideInVertically(tween(MODAL_SLIDE_MILLIS)) { it } togetherWith fadeOut(tween(MODAL_SLIDE_MILLIS), targetAlpha = 1f)

private fun modalExit(easing: Easing = FastOutSlowInEasing) =
    EnterTransition.None togetherWith slideOutVertically(tween(MODAL_SLIDE_MILLIS, easing = easing)) { it }

/**
 * @param tasksOverlay shown over the tasks only, not over the settings.
 * @param headerTopPadding above the header of the tasks, larger where there is no status bar.
 */
@Composable
fun TasksApp(
    settingsApp: SettingsApp,
    userViewModel: UserViewModel,
    tasksViewModel: TaskListsViewModel,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    headerTopPadding: Dp = 8.dp,
    tasksOverlay: @Composable () -> Unit = {},
) {
    val backStack = rememberSerializable(serializer = NavBackStackSerializer(AppTasksScreen.serializer())) {
        NavBackStack(AppTasksScreen.Tasks)
    }
    // also clicked while they slide: never twice in the stack, and never closes the tasks
    val closeSettings: () -> Unit = { backStack.remove(AppTasksScreen.Settings) }
    val openSettings: () -> Unit = {
        if (AppTasksScreen.Settings !in backStack) {
            // must be known as not sent before signing out from there
            tasksViewModel.confirmPendingTaskDeletion()
            backStack.add(AppTasksScreen.Settings)
        }
    }

    val userState by userViewModel.state.collectAsStateWithLifecycle()
    val isSigned = userState is UserState.SignedIn

    val isFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isFocused, isSigned) {
        tasksViewModel.enableAutoRefresh(isFocused && isSigned)
    }

    var newTaskListDefaultTitle by rememberSaveable { mutableStateOf("") }
    var showNewTaskListDialog by rememberSaveable { mutableStateOf(false) }

    // the status bar is left to the platform
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    Box(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
        NavDisplay(
            backStack = backStack,
            onBack = closeSettings,
            transitionSpec = { modalEnter() },
            popTransitionSpec = { modalExit() },
            predictivePopTransitionSpec = { modalExit(ModalPredictiveBackEasing) },
            entryProvider = entryProvider {
                entry(AppTasksScreen.Tasks) {
                    TaskListsMasterDetail(
                        viewModel = tasksViewModel,
                        header = { TasksAppHeader(userState, headerTopPadding, onOpenSettings = openSettings) },
                        banner = { settingsApp.development?.let { FakeRemoteErrorsBanner(it.viewModel.fakeRemoteErrors) } },
                        onNewTaskList = { title ->
                            newTaskListDefaultTitle = title
                            showNewTaskListDialog = true
                        },
                    )

                    tasksOverlay()

                    if (showNewTaskListDialog) {
                        NewTaskListDialog(
                            defaultTitle = newTaskListDefaultTitle,
                            onDismissRequest = { showNewTaskListDialog = false },
                            onCreate = { title ->
                                showNewTaskListDialog = false
                                tasksViewModel.createTaskList(title)
                            },
                        )
                    }
                }

                entry(AppTasksScreen.Settings) {
                    // opaque, it slides over the tasks
                    Surface(Modifier.fillMaxSize()) {
                        SettingsScreen(
                            settingsApp = settingsApp,
                            onClose = closeSettings,
                            accountSection = { AccountSection(userViewModel) },
                        )
                    }
                }
            },
        )

        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun TasksAppHeader(userState: UserState?, topPadding: Dp, onOpenSettings: () -> Unit) {
    Card(
        Modifier.padding(start = 16.dp, top = topPadding, end = 16.dp, bottom = 8.dp),
        shape = MaterialTheme.shapes.extraLarge,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.app_name),
                Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                style = MaterialTheme.typography.titleMedium
            )
            ProfileIcon(userState, onClick = onOpenSettings)
        }
    }
}
