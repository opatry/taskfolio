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

package net.opatry.tasks.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.opatry.tasks.app.platform.AndroidUriHandler
import net.opatry.tasks.app.presentation.CreditsViewModel
import net.opatry.tasks.app.presentation.LanguageViewModel
import net.opatry.tasks.app.presentation.RemindersViewModel
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeViewModel
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.reminder.OPEN_TASK_ACCOUNT_ID_EXTRA
import net.opatry.tasks.app.reminder.rememberRemindersState
import net.opatry.tasks.app.splash.fadeOut
import net.opatry.tasks.app.ui.ReviewPrompt
import net.opatry.tasks.app.ui.TasksApp
import net.opatry.tasks.app.ui.component.AuthorizeGoogleTasksButton
import net.opatry.tasks.app.ui.component.LoadingPane
import net.opatry.tasks.app.ui.component.RemindersOffer
import net.opatry.tasks.app.ui.screen.AuthorizationScreen
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.ui.screen.DevelopmentTools
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.theme.TaskfolioTheme
import net.opatry.tasks.app.ui.theme.isDark
import net.opatry.tasks.app.update.AppUpdatePrompt
import net.opatry.tasks.app.update.AppUpdateViewModel
import net.opatry.tasks.app.widget.HomeScreenWidget
import net.opatry.tasks.app.widget.OPEN_TASK_ID_EXTRA
import net.opatry.tasks.app.widget.OPEN_TASK_LIST_ID_EXTRA
import org.koin.android.ext.android.inject
import org.koin.compose.viewmodel.koinViewModel

// not the current application id, debug builds aren't on Google Play
private const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=net.opatry.tasks.app"

/** The animation of the splash screen is only worth a wait when the app starts, not each time its activity does. */
private var isFirstLaunch = true

class MainActivity : AppCompatActivity() {
    private val homeScreenWidget: HomeScreenWidget by inject()

    /** A task to open, asked by the widget or a reminder, consumed once its task list is opened. */
    private var pendingOpenTask by mutableStateOf<OpenTaskRequest?>(null)

    /** The splash screen still covers the app, which is ready. */
    private var isSplashScreenLeaving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        // already done when the activity is created again, the user might be elsewhere since then
        if (savedInstanceState == null) {
            pendingOpenTask = intent.toOpenTaskRequest()
        }

        var isUserStateKnown = false
        splashScreen.setKeepOnScreenCondition { !isUserStateKnown }
        val waitForAnimation = isFirstLaunch && pendingOpenTask == null
        isFirstLaunch = false
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            isSplashScreenLeaving = true
            splashScreenView.fadeOut(waitForAnimation) { isSplashScreenLeaving = false }
        }

        setContent {
            val uriHandler = remember { AndroidUriHandler(this) }
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                val userViewModel = koinViewModel<UserViewModel>()
                val userState by userViewModel.state.collectAsStateWithLifecycle(null)

                SideEffect { isUserStateKnown = userState != null }

                if (userState == null) {
                    LaunchedEffect(userState) {
                        userViewModel.refreshUserState()
                    }
                }

                val snackbarHostState = remember { SnackbarHostState() }
                val appUpdateViewModel = koinViewModel<AppUpdateViewModel>()
                AppUpdatePrompt(snackbarHostState, appUpdateViewModel)

                val themeViewModel = koinViewModel<ThemeViewModel>()
                val themeMode by themeViewModel.themeMode.collectAsStateWithLifecycle()
                val darkTheme = themeMode.isDark()
                // system bar icons follow the theme in use, not the system one, once the dark splash screen is gone
                val darkBackground = isSplashScreenLeaving || darkTheme
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkBackground
                        isAppearanceLightNavigationBars = !darkBackground
                    }
                }

                val creditsViewModel = koinViewModel<CreditsViewModel>()
                val languageViewModel = koinViewModel<LanguageViewModel>()
                val language by languageViewModel.language.collectAsStateWithLifecycle()

                val reminders = rememberRemindersState(koinViewModel<RemindersViewModel>(), snackbarHostState)

                // the widget is added from the launcher, so the state is read again each time the app comes back
                var isWidgetAdded by remember { mutableStateOf(homeScreenWidget.isAdded) }
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            isWidgetAdded = homeScreenWidget.isAdded
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                TaskfolioTheme(darkTheme = darkTheme) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            when (userState) {
                                null -> LoadingPane()

                                UserState.Unsigned,
                                is UserState.SignedIn -> {
                                    val development = if (BuildConfig.DEBUG) {
                                        val developmentViewModel = koinViewModel<DevelopmentViewModel>()
                                        DevelopmentTools(developmentViewModel, ::openNetworkLogs)
                                    } else {
                                        null
                                    }
                                    val settingsApp = SettingsApp(
                                        name = getString(R.string.app_name),
                                        version = "${BuildConfig.VERSION_NAME}.${BuildConfig.VERSION_CODE}",
                                        storeUrl = PLAY_STORE_URL,
                                        onAddWidget = homeScreenWidget.takeIf { it.isPinningSupported }?.let { it::requestPin },
                                        isWidgetAdded = isWidgetAdded,
                                        themeMode = themeMode,
                                        onThemeModeSelected = themeViewModel::selectThemeMode,
                                        language = language,
                                        onLanguageSelected = languageViewModel::selectLanguage,
                                        areRemindersEnabled = reminders.areEnabled,
                                        onRemindersToggled = reminders.onToggled,
                                        development = development,
                                        credits = creditsViewModel.groups,
                                    )
                                    val tasksViewModel = koinViewModel<TaskListsViewModel>()
                                    LaunchedEffect(pendingOpenTask) {
                                        pendingOpenTask?.let { request ->
                                            request.accountId?.let { userViewModel.switchAccount(it).join() }
                                            tasksViewModel.openTask(request.taskListId, request.taskId)
                                            pendingOpenTask = null
                                        }
                                    }
                                    TasksApp(settingsApp, userViewModel, tasksViewModel, snackbarHostState) {
                                        val selectedTaskListId by tasksViewModel.selectedTaskListId.collectAsStateWithLifecycle()
                                        val isRefreshing by tasksViewModel.isRefreshing.collectAsStateWithLifecycle()
                                        RemindersOffer(
                                            isPending = reminders.isOfferPending,
                                            // refreshing stops while the sheet is shown
                                            isHeldBack = selectedTaskListId != null || isRefreshing,
                                            onAccept = {
                                                reminders.onOfferAnswered()
                                                reminders.onToggled(true)
                                            },
                                            onDecline = reminders.onOfferAnswered,
                                        )
                                    }
                                    val isAppUpdateIdle by appUpdateViewModel.isIdle.collectAsStateWithLifecycle()
                                    ReviewPrompt(tasksViewModel, isBlocked = !isAppUpdateIdle)
                                }

                                UserState.Newcomer -> AuthorizationScreen(userViewModel::skipSignIn) {
                                    AuthorizeGoogleTasksButton { token -> userViewModel.signIn(token).await() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** The activity only exists in debug builds, and not in the ones made on CI. */
    private fun openNetworkLogs() {
        runCatching {
            startActivity(Intent().setClassName(this, "ro.cosminmihu.ktor.monitor.ui.KtorMonitorActivity"))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.toOpenTaskRequest()?.let { pendingOpenTask = it }
    }
}

/**
 * A task asked by the widget or a reminder, with the task list it belongs to.
 *
 * @property accountId `null` for the active account.
 */
private data class OpenTaskRequest(
    val taskListId: TaskListId,
    val taskId: TaskId,
    val accountId: Long?,
)

private fun Intent.toOpenTaskRequest(): OpenTaskRequest? {
    if (!hasExtra(OPEN_TASK_LIST_ID_EXTRA) || !hasExtra(OPEN_TASK_ID_EXTRA)) return null
    return OpenTaskRequest(
        taskListId = TaskListId(getLongExtra(OPEN_TASK_LIST_ID_EXTRA, -1)),
        taskId = TaskId(getLongExtra(OPEN_TASK_ID_EXTRA, -1)),
        accountId = if (hasExtra(OPEN_TASK_ACCOUNT_ID_EXTRA)) getLongExtra(OPEN_TASK_ACCOUNT_ID_EXTRA, -1) else null,
    )
}
