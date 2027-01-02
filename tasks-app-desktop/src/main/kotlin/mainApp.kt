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

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import java.awt.Toolkit
import java.io.File
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.swing.UIManager
import net.opatry.logging.fileLoggingModule
import net.opatry.tasks.app.di.DesktopProfile
import net.opatry.tasks.app.di.authModule
import net.opatry.tasks.app.di.dataModule
import net.opatry.tasks.app.di.loggingModule
import net.opatry.tasks.app.di.networkModule
import net.opatry.tasks.app.di.platformModule
import net.opatry.tasks.app.di.tasksAppModule
import net.opatry.tasks.app.di.utilModule
import net.opatry.tasks.app.presentation.CreditsSource
import net.opatry.tasks.app.presentation.CreditsViewModel
import net.opatry.tasks.app.presentation.LanguageViewModel
import net.opatry.tasks.app.presentation.PreferencesAppLanguageRepository
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeViewModel
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.presentation.applyLanguage
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.ui.TasksApp
import net.opatry.tasks.app.ui.component.AppMenuBar
import net.opatry.tasks.app.ui.component.AuthorizeGoogleTasksButton
import net.opatry.tasks.app.ui.component.LoadingPane
import net.opatry.tasks.app.ui.component.NewTaskListDialog
import net.opatry.tasks.app.ui.component.TaskEditMode
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheet
import net.opatry.tasks.app.ui.screen.AuthorizationScreen
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.ui.screen.DevelopmentTools
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.theme.TaskfolioTheme
import net.opatry.tasks.app.ui.theme.isDark
import org.koin.compose.KoinApplication
import org.koin.compose.viewmodel.koinViewModel
import org.koin.dsl.module
import ro.cosminmihu.ktor.monitor.KtorMonitorWindow

private const val GCP_CLIENT_ID = "191682949161-esokhlfh7uugqptqnu3su9vgqmvltv95.apps.googleusercontent.com"

private val profile = DesktopProfile()

// Debug builds append logs here (readable by agents), e.g. ~/.taskfolio_dev/logs/debug.log
private val debugLogFile by lazy { File(profile.rootDir, "logs/debug.log") }

object MainApp

// Windows and Linux pick the closest size for the title bar and the task bar. macOS uses the icon of the app bundle.
private val windowIcons by lazy {
    listOf(16, 32, 48, 256).map { size ->
        ImageIO.read(MainApp::class.java.getResource("/icon/$size.png"))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun main() {
    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    // the language is applied before any text is drawn
    applyLanguage(PreferencesAppLanguageRepository(Preferences.userRoot().node(profile.preferencesNode)).current())

    val appName = System.getProperty("app.name") ?: "Taskfolio"
    val fullVersion = System.getProperty("app.version.full") ?: "0.0.0.0"
    val versionLabel = System.getProperty("app.version")?.let { " v$it" } ?: ""
    val releaseBuild = System.getProperty("build.release").toBoolean()
    application {
        val screenSize by remember {
            mutableStateOf(Toolkit.getDefaultToolkit().screenSize)
        }

        val defaultSize = DpSize(1024.dp, 800.dp)
        val minSize = Dimension(600, 400)

        var windowState = rememberWindowState(
            position = WindowPosition(Alignment.Center), width = defaultSize.width, height = defaultSize.height
        )

        var showNewTaskListDialog by remember { mutableStateOf(false) }
        var showNewTaskEditorSheet by remember { mutableStateOf(false) }
        var selectedTaskList by remember { mutableStateOf<TaskListUIModel?>(null) }
        var showKtorMonitor by remember { mutableStateOf(false) }
        if (!releaseBuild) {
            KtorMonitorWindow(
                show = showKtorMonitor,
                onCloseRequest = { showKtorMonitor = false }
            )
        }

        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "$appName$versionLabel",
        ) {
            if (window.minimumSize != minSize) window.minimumSize = minSize
            LaunchedEffect(window) { window.iconImages = windowIcons }

            if (windowState.placement == WindowPlacement.Floating) {
                val insets = window.insets
                val maxWidth = screenSize.width - insets.left - insets.right
                val finalWidth = if (window.size.width > maxWidth) maxWidth else window.size.width
                val maxHeight = screenSize.height - insets.bottom - insets.top
                val finalHeight = if (window.size.height > maxHeight) maxHeight else window.size.height

                if (finalWidth != window.size.width || finalHeight != window.size.height) {
                    windowState = WindowState(
                        placement = windowState.placement,
                        position = windowState.position,
                        isMinimized = windowState.isMinimized,
                        width = finalWidth.dp,
                        height = finalHeight.dp
                    )
                }
            }

            AppMenuBar(
                showDevelopmentTools = !releaseBuild,
                onNewTaskListClick = { showNewTaskListDialog = true },
                canCreateTask = selectedTaskList != null,
                onNewTaskClick = { showNewTaskEditorSheet = true },
                onNetworkLogClick = { showKtorMonitor = true },
            )

            KoinApplication(application = {
                modules(
                    utilModule,
                    if (releaseBuild) loggingModule else fileLoggingModule(debugLogFile),
                    platformModule("desktop"),
                    dataModule,
                    authModule(GCP_CLIENT_ID),
                    networkModule,
                    tasksAppModule,
                    module {
                        single<CreditsSource> {
                            CreditsSource { MainApp::class.java.getResource("/licenses_desktop.json")?.readText() ?: "" }
                        }
                    },
                )
            }) {
                val userViewModel = koinViewModel<UserViewModel>()
                val userState by userViewModel.state.collectAsState(null)

                if (userState == null) {
                    LaunchedEffect(userState) {
                        userViewModel.refreshUserState()
                    }
                }

                val themeViewModel = koinViewModel<ThemeViewModel>()
                val themeMode by themeViewModel.themeMode.collectAsState()
                val creditsViewModel = koinViewModel<CreditsViewModel>()
                val languageViewModel = koinViewModel<LanguageViewModel>()
                val language by languageViewModel.language.collectAsState()

                TaskfolioTheme(darkTheme = themeMode.isDark()) {
                    Surface {
                        when (userState) {
                            null -> LoadingPane()

                            UserState.Unsigned,
                            is UserState.SignedIn -> {
                                val development = if (releaseBuild) {
                                    null
                                } else {
                                    val developmentViewModel = koinViewModel<DevelopmentViewModel>()
                                    DevelopmentTools(developmentViewModel) { showKtorMonitor = true }
                                }
                                val settingsApp = SettingsApp(
                                    name = appName,
                                    version = fullVersion,
                                    themeMode = themeMode,
                                    onThemeModeSelected = themeViewModel::selectThemeMode,
                                    language = language,
                                    onLanguageSelected = languageViewModel::selectLanguage,
                                    development = development,
                                    credits = creditsViewModel.groups,
                                )
                                val tasksViewModel = koinViewModel<TaskListsViewModel>()
                                val taskLists by tasksViewModel.taskLists.collectAsState(emptyList())
                                selectedTaskList = taskLists.firstOrNull(TaskListUIModel::isSelected)

                                if (showNewTaskListDialog) {
                                    NewTaskListDialog(
                                        onDismissRequest = { showNewTaskListDialog = false },
                                        onCreate = { title ->
                                            showNewTaskListDialog = false
                                            tasksViewModel.createTaskList(title)
                                        },
                                    )
                                }

                                val taskList = selectedTaskList
                                if (showNewTaskEditorSheet && taskList != null) {
                                    TaskEditorBottomSheet(
                                        editMode = TaskEditMode.NewTask,
                                        task = null,
                                        allTaskLists = taskLists,
                                        selectedTaskList = taskList,
                                        onDismiss = { showNewTaskEditorSheet = false },
                                        onValidate = { edition ->
                                            showNewTaskEditorSheet = false
                                            tasksViewModel.createTask(
                                                edition.taskList.id,
                                                edition.title,
                                                edition.notes,
                                                edition.dueDate,
                                                edition.deadline,
                                            )
                                        }
                                    )
                                }

                                // no status bar to keep the header away from the window title
                                TasksApp(settingsApp, userViewModel, tasksViewModel, headerTopPadding = 16.dp)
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
