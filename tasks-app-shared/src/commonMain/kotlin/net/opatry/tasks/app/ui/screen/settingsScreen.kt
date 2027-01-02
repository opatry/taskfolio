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

package net.opatry.tasks.app.ui.screen

import AppWindow
import ArrowDownUp
import BellOff
import BellRing
import Check
import ChevronDown
import ChevronRight
import Copy
import Copyright
import Earth
import Github
import Grid2x2Plus
import Info
import Languages
import LucideIcons
import Monitor
import Moon
import Settings
import ShieldCheck
import Smartphone
import SquareArrowOutUpRight
import Star
import Sun
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.rememberScrollState
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.opatry.tasks.app.presentation.AppLanguage
import net.opatry.tasks.app.presentation.CreditsGroup
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.ui.component.RowsInset
import net.opatry.tasks.app.presentation.ThemeMode
import net.opatry.tasks.app.ui.component.AppAnimatedContent
import net.opatry.tasks.app.ui.component.AppDropdownMenu
import net.opatry.tasks.app.ui.component.AppListItem
import net.opatry.tasks.app.ui.component.BackIconButton
import net.opatry.tasks.app.ui.component.CloseIconButton
import net.opatry.tasks.app.ui.component.LiftOnScroll
import net.opatry.tasks.app.ui.component.ListDetailScaffold
import net.opatry.tasks.app.ui.component.isCopyConfirmedBySystem
import net.opatry.tasks.app.ui.component.isDetailVisible
import net.opatry.tasks.app.ui.component.isSideBySide
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_add_widget_item
import net.opatry.tasks.resources.about_screen_app_version_subtitle
import net.opatry.tasks.resources.about_screen_credits_item
import net.opatry.tasks.resources.about_screen_github_item
import net.opatry.tasks.resources.about_screen_privacy_policy_item
import net.opatry.tasks.resources.about_screen_rate_item
import net.opatry.tasks.resources.about_screen_website_item
import net.opatry.tasks.resources.settings_copied
import net.opatry.tasks.resources.settings_copy_version
import net.opatry.tasks.resources.settings_language
import net.opatry.tasks.resources.settings_language_english
import net.opatry.tasks.resources.settings_language_french
import net.opatry.tasks.resources.settings_language_system
import net.opatry.tasks.resources.settings_reminders
import net.opatry.tasks.resources.settings_reminders_desc
import net.opatry.tasks.resources.settings_section_about
import net.opatry.tasks.resources.settings_section_account
import net.opatry.tasks.resources.settings_section_appearance
import net.opatry.tasks.resources.settings_section_notifications
import net.opatry.tasks.resources.settings_section_privacy_credits
import net.opatry.tasks.resources.settings_theme
import net.opatry.tasks.resources.settings_theme_dark
import net.opatry.tasks.resources.settings_theme_light
import net.opatry.tasks.resources.settings_theme_system
import net.opatry.tasks.resources.settings_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource


@VisibleForTesting
object SettingsScreenTestTag {
    const val THEME = "SETTINGS_SCREEN_THEME"
    const val LANGUAGE = "SETTINGS_SCREEN_LANGUAGE"
    const val ADD_WIDGET = "SETTINGS_SCREEN_ADD_WIDGET"
    const val REMINDERS = "SETTINGS_SCREEN_REMINDERS"
    const val APP_INFO = "SETTINGS_SCREEN_APP_INFO"
    const val DESIGN_SYSTEM = "SETTINGS_SCREEN_DESIGN_SYSTEM"
    const val DEVELOPMENT_TOOLS = "SETTINGS_SCREEN_DEVELOPMENT_TOOLS"

    fun themeMode(mode: ThemeMode) = "SETTINGS_SCREEN_THEME_${mode.name}"
    fun language(language: AppLanguage) = "SETTINGS_SCREEN_LANGUAGE_${language.name}"
}

/**
 * @property storeUrl where the app can be rated, if it comes from a store.
 * @property onAddWidget offers to add the widget to the home screen, null where it isn't possible.
 * @property isWidgetAdded whether the widget is already on a home screen, which hides [onAddWidget].
 * @property themeMode the theme currently in use, as the user picked it.
 * @property onThemeModeSelected called when the user picks another theme.
 * @property language the language the user picked, [AppLanguage.System] by default.
 * @property onLanguageSelected called when the user picks another language.
 * @property areRemindersEnabled whether the user is reminded of the tasks due today.
 * @property onRemindersToggled called when the user turns reminders on or off, null where there are none.
 * @property development shows a section for developers, null in release builds.
 */
data class SettingsApp(
    val name: String,
    val version: String,
    val storeUrl: String? = null,
    val onAddWidget: (() -> Unit)? = null,
    val isWidgetAdded: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.System,
    val onThemeModeSelected: (ThemeMode) -> Unit = {},
    val language: AppLanguage = AppLanguage.System,
    val onLanguageSelected: (AppLanguage) -> Unit = {},
    val areRemindersEnabled: Boolean = false,
    val onRemindersToggled: ((Boolean) -> Unit)? = null,
    val development: DevelopmentTools? = null,
    val credits: StateFlow<List<CreditsGroup>?>,
)

/** What debug builds offer to help developing the app. */
class DevelopmentTools(
    val viewModel: DevelopmentViewModel,
    val onNetworkLogClick: () -> Unit,
)

enum class SettingsScreenDetail {
    Credits,
    DesignSystem,
    DevelopmentTools,
}

/** @param onClose leaves the settings, whatever is open in them. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun SettingsScreen(
    settingsApp: SettingsApp,
    onClose: () -> Unit,
    accountSection: @Composable () -> Unit,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<SettingsScreenDetail>()
    val scope = rememberCoroutineScope()
    val detail = navigator.currentDestination?.contentKey

    BoxWithConstraints {
        // of the screen, not of the pane
        val compact = maxWidth < CompactWidth

        ListDetailScaffold(
            navigator = navigator,
            listPane = {
                val listState = rememberLazyListState()
                val snackbarHostState = remember { SnackbarHostState() }
                val copiedMessage = stringResource(Res.string.settings_copied)
                Row {
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        topBar = {
                            LiftOnScroll(listState) { SettingsScreenTopAppBar(onClose) }
                        },
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                    ) { innerPadding ->
                        Box(Modifier.padding(innerPadding)) {
                            SettingsScreenContent(
                                settingsApp = settingsApp,
                                listState = listState,
                                compact = compact,
                                accountSection = accountSection,
                                // only when it is shown beside
                                selectedDetail = detail.takeIf { navigator.isSideBySide },
                                onCopied = {
                                    if (!isCopyConfirmedBySystem) {
                                        scope.launch {
                                            // copying again confirms again, instead of waiting for its turn
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar(copiedMessage)
                                        }
                                    }
                                },
                            ) { newDetail ->
                                if (newDetail != detail) {
                                    scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, newDetail) }
                                }
                            }
                        }
                    }
                    if (navigator.isSideBySide) {
                        VerticalDivider()
                    }
                }
            },
            detailPane = { navigateBack ->
                // stays while the pane slides out
                var shownDetail by remember { mutableStateOf(detail) }
                if (navigator.isDetailVisible) {
                    shownDetail = detail
                }
                AppAnimatedContent(targetState = shownDetail) { currentDetail ->
                    when (currentDetail) {
                        null -> Box(Modifier.fillMaxSize())

                        SettingsScreenDetail.DesignSystem -> {
                            val scrollState = rememberScrollState()
                            Scaffold(
                                topBar = {
                                    LiftOnScroll(scrollState) { DetailTopAppBar("Design system", navigateBack) }
                                },
                            ) { innerPadding ->
                                DesignSystemContent(Modifier.padding(innerPadding), scrollState)
                            }
                        }

                        SettingsScreenDetail.DevelopmentTools -> settingsApp.development?.let { development ->
                            val snackbarHostState = remember { SnackbarHostState() }
                            val scrollState = rememberScrollState()
                            val isBusy by development.viewModel.isBusy.collectAsStateWithLifecycle()
                            LaunchedEffect(development) {
                                development.viewModel.messages.collect { message ->
                                    launch { snackbarHostState.showSnackbar(message) }
                                }
                            }
                            Scaffold(
                                topBar = {
                                    LiftOnScroll(scrollState) {
                                        Box {
                                            DetailTopAppBar("Tools", navigateBack)
                                            // over the bar, for the content not to move
                                            if (isBusy) {
                                                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
                                            }
                                        }
                                    }
                                },
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                            ) { innerPadding ->
                                DevelopmentToolsContent(development.viewModel, Modifier.padding(innerPadding), scrollState)
                            }
                        }

                        SettingsScreenDetail.Credits -> {
                            val listState = rememberLazyListState()
                            Scaffold(
                                topBar = {
                                    LiftOnScroll(listState) { CreditsScreenTopAppBar(navigateBack) }
                                },
                            ) { innerPadding ->
                                val creditsGroups by settingsApp.credits.collectAsState()
                                val uriHandler = LocalUriHandler.current
                                CreditsScreenContent(
                                    groups = creditsGroups,
                                    modifier = Modifier.padding(innerPadding),
                                    listState = listState,
                                    onLicenseClick = uriHandler::openUri,
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

private const val TASKFOLIO_WEBSITE_URL = "https://opatry.github.io/taskfolio/"
private const val TASKFOLIO_GITHUB_URL = "https://github.com/opatry/taskfolio"
private const val TASKFOLIO_PRIVACY_POLICY_URL = "https://opatry.github.io/taskfolio/privacy-policy"

/** Below this width, the app is shown on a phone: the system theme is then drawn as a phone. */
private val CompactWidth = 600.dp

@Composable
private fun SettingsScreenContent(
    settingsApp: SettingsApp,
    listState: LazyListState,
    compact: Boolean,
    accountSection: @Composable () -> Unit,
    selectedDetail: SettingsScreenDetail?,
    onCopied: () -> Unit,
    onOpenDetail: (SettingsScreenDetail) -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    // rows keep away from the edges, as their rounded shape shows once hovered or selected
    LazyColumn(state = listState, contentPadding = PaddingValues(start = RowsInset, end = RowsInset, bottom = 8.dp)) {
        item(key = "header_account") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                SettingsSectionHeader(stringResource(Res.string.settings_section_account), first = true)
            }
        }
        item(key = "account") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                accountSection()
            }
        }

        item(key = "header_appearance") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                SettingsSectionHeader(stringResource(Res.string.settings_section_appearance))
            }
        }
        item(key = "theme") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                ChoiceItem(
                    headline = Res.string.settings_theme,
                    leadingIcon = themeModeIcon(settingsApp.themeMode, compact),
                    options = ThemeMode.entries,
                    selected = settingsApp.themeMode,
                    label = { it.labelRes() },
                    icon = { themeModeIcon(it, compact) },
                    rowTag = SettingsScreenTestTag.THEME,
                    optionTag = { SettingsScreenTestTag.themeMode(it) },
                    onSelected = settingsApp.onThemeModeSelected,
                )
            }
        }
        item(key = "language") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                ChoiceItem(
                    headline = Res.string.settings_language,
                    leadingIcon = LucideIcons.Languages,
                    options = AppLanguage.entries,
                    selected = settingsApp.language,
                    label = { it.labelRes() },
                    icon = null,
                    rowTag = SettingsScreenTestTag.LANGUAGE,
                    optionTag = { SettingsScreenTestTag.language(it) },
                    onSelected = settingsApp.onLanguageSelected,
                )
            }
        }
        addWidgetItem(settingsApp)

        settingsApp.onRemindersToggled?.let { onRemindersToggled ->
            item(key = "header_notifications") {
                Box(Modifier.fillMaxWidth().animateItem()) {
                    SettingsSectionHeader(stringResource(Res.string.settings_section_notifications))
                }
            }
            item(key = "reminders") {
                Box(Modifier.fillMaxWidth().animateItem()) {
                    RemindersItem(settingsApp.areRemindersEnabled, onRemindersToggled)
                }
            }
        }

        item(key = "header_about") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                SettingsSectionHeader(stringResource(Res.string.settings_section_about))
            }
        }
        item(key = "app_info") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                AppInfoItem(settingsApp.name, settingsApp.version, onCopied)
            }
        }
        settingsApp.storeUrl?.let { storeUrl ->
            item(key = "rate") {
                Box(Modifier.fillMaxWidth().animateItem()) {
                    AboutExternalLink(stringResource(Res.string.about_screen_rate_item), LucideIcons.Star) {
                        uriHandler.openUri(storeUrl)
                    }
                }
            }
        }
        item(key = "website") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                AboutExternalLink(stringResource(Res.string.about_screen_website_item), LucideIcons.Earth) {
                    uriHandler.openUri(TASKFOLIO_WEBSITE_URL)
                }
            }
        }
        item(key = "github") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                AboutExternalLink(stringResource(Res.string.about_screen_github_item), LucideIcons.Github) {
                    uriHandler.openUri(TASKFOLIO_GITHUB_URL)
                }
            }
        }

        item(key = "header_privacy_credits") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                SettingsSectionHeader(stringResource(Res.string.settings_section_privacy_credits))
            }
        }
        item(key = "privacy") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                AboutExternalLink(stringResource(Res.string.about_screen_privacy_policy_item), LucideIcons.ShieldCheck) {
                    uriHandler.openUri(TASKFOLIO_PRIVACY_POLICY_URL)
                }
            }
        }
        item(key = "credits") {
            Box(Modifier.fillMaxWidth().animateItem()) {
                AppListItem(
                    onClick = { onOpenDetail(SettingsScreenDetail.Credits) },
                    selected = selectedDetail == SettingsScreenDetail.Credits,
                    leadingContent = { Icon(LucideIcons.Copyright, null) },
                    headlineContent = { Text(stringResource(Res.string.about_screen_credits_item)) },
                    trailingContent = { Icon(LucideIcons.ChevronRight, null) },
                )
            }
        }

        settingsApp.development?.let { development ->
            developmentSection(development, selectedDetail, onOpenDetail)
        }
    }
}

// debug builds only, not translated
private fun LazyListScope.developmentSection(
    development: DevelopmentTools,
    selectedDetail: SettingsScreenDetail?,
    onOpenDetail: (SettingsScreenDetail) -> Unit,
) {
    item(key = "header_development") { SettingsSectionHeader("Development") }
    item(key = "design_system") {
        AppListItem(
            modifier = Modifier.testTag(SettingsScreenTestTag.DESIGN_SYSTEM),
            onClick = { onOpenDetail(SettingsScreenDetail.DesignSystem) },
            selected = selectedDetail == SettingsScreenDetail.DesignSystem,
            leadingContent = { Icon(LucideIcons.AppWindow, null) },
            headlineContent = { Text("Design system") },
            supportingContent = { Text("Colors, type and components") },
            trailingContent = { Icon(LucideIcons.ChevronRight, null) },
        )
    }
    item(key = "development_tools") {
        AppListItem(
            modifier = Modifier.testTag(SettingsScreenTestTag.DEVELOPMENT_TOOLS),
            onClick = { onOpenDetail(SettingsScreenDetail.DevelopmentTools) },
            selected = selectedDetail == SettingsScreenDetail.DevelopmentTools,
            leadingContent = { Icon(LucideIcons.Settings, null) },
            headlineContent = { Text("Tools") },
            supportingContent = { Text("Test data and fake errors") },
            trailingContent = { Icon(LucideIcons.ChevronRight, null) },
        )
    }
    item(key = "network_logs") {
        AppListItem(
            onClick = development.onNetworkLogClick,
            leadingContent = { Icon(LucideIcons.ArrowDownUp, null) },
            headlineContent = { Text("Network logs") },
            supportingContent = { Text("Ktor Monitor") },
            trailingContent = { Icon(LucideIcons.SquareArrowOutUpRight, null) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopAppBar(title: String, onBack: (() -> Unit)?) {
    TopAppBar(
        navigationIcon = { onBack?.let { BackIconButton(it) } },
        title = { Text(title) },
        windowInsets = WindowInsets(0),
    )
}

@Composable
private fun RemindersItem(isEnabled: Boolean, onToggled: (Boolean) -> Unit) {
    AppListItem(
        modifier = Modifier
            .testTag(SettingsScreenTestTag.REMINDERS)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(isEnabled)
            },
        onClick = { onToggled(!isEnabled) },
        leadingContent = { Icon(remindersIcon(isEnabled), null) },
        headlineContent = { Text(stringResource(Res.string.settings_reminders)) },
        supportingContent = { Text(stringResource(Res.string.settings_reminders_desc)) },
        // the whole row is clickable
        trailingContent = { Switch(checked = isEnabled, onCheckedChange = null) },
    )
}

/** The add widget row leaves with an animation once the widget is on a home screen. */
private fun LazyListScope.addWidgetItem(settingsApp: SettingsApp) {
    val onAddWidget = settingsApp.onAddWidget
    if (onAddWidget != null && !settingsApp.isWidgetAdded) {
        item(key = "add_widget") {
            AppListItem(
                modifier = Modifier
                    .animateItem()
                    .testTag(SettingsScreenTestTag.ADD_WIDGET),
                onClick = onAddWidget,
                leadingContent = { Icon(LucideIcons.Grid2x2Plus, null) },
                headlineContent = { Text(stringResource(Res.string.about_screen_add_widget_item)) },
            )
        }
    }
}

/**
 * A setting with a dropdown: the selected option is shown as supporting text, and the menu opens from the chevron.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceItem(
    headline: StringResource,
    leadingIcon: ImageVector,
    options: List<T>,
    selected: T,
    label: (T) -> StringResource,
    icon: ((T) -> ImageVector)?,
    rowTag: String,
    optionTag: (T) -> String,
    onSelected: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    AppListItem(
        modifier = Modifier.testTag(rowTag),
        onClick = { expanded = true },
        leadingContent = { Icon(leadingIcon, null) },
        headlineContent = { Text(stringResource(headline)) },
        supportingContent = { Text(stringResource(label(selected))) },
        trailingContent = {
            Box {
                // down opens a menu, unlike the right one of a row which opens a screen
                val rotation by animateFloatAsState(if (expanded) 180f else 0f)
                Icon(LucideIcons.ChevronDown, null, Modifier.graphicsLayer { rotationZ = rotation })
                AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { option ->
                        val isSelected = option == selected
                        // the icons take the colour of the menu when not selected, not the one of the icon set
                        val tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        DropdownMenuItem(
                            modifier = Modifier.testTag(optionTag(option)),
                            text = {
                                Text(
                                    text = stringResource(label(option)),
                                    color = tint,
                                    fontWeight = if (isSelected) FontWeight.Bold else null,
                                )
                            },
                            leadingIcon = if (icon != null) {
                                { Icon(icon(option), null, tint = tint) }
                            } else {
                                null
                            },
                            trailingIcon = if (isSelected) {
                                { Icon(LucideIcons.Check, null, tint = tint) }
                            } else {
                                null
                            },
                            onClick = {
                                expanded = false
                                onSelected(option)
                            },
                        )
                    }
                }
            }
        },
    )
}

internal fun remindersIcon(isEnabled: Boolean): ImageVector = if (isEnabled) LucideIcons.BellRing else LucideIcons.BellOff

/** The system theme is drawn as a phone on a phone, and as a desktop screen on a larger window. */
internal fun themeModeIcon(mode: ThemeMode, compact: Boolean): ImageVector = when (mode) {
    ThemeMode.System -> if (compact) LucideIcons.Smartphone else LucideIcons.Monitor
    ThemeMode.Light -> LucideIcons.Sun
    ThemeMode.Dark -> LucideIcons.Moon
}

internal fun ThemeMode.labelRes(): StringResource = when (this) {
    ThemeMode.System -> Res.string.settings_theme_system
    ThemeMode.Light -> Res.string.settings_theme_light
    ThemeMode.Dark -> Res.string.settings_theme_dark
}

internal fun AppLanguage.labelRes(): StringResource = when (this) {
    AppLanguage.System -> Res.string.settings_language_system
    AppLanguage.English -> Res.string.settings_language_english
    AppLanguage.French -> Res.string.settings_language_french
}

@Composable
private fun SettingsSectionHeader(title: String, first: Boolean = false) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = if (first) 8.dp else 24.dp, end = 16.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreenTopAppBar(onClose: () -> Unit) {
    TopAppBar(
        navigationIcon = { CloseIconButton(onClose) },
        title = { Text(stringResource(Res.string.settings_title)) },
        // the app already pads its content below the status bar, the bar must not add it again
        windowInsets = WindowInsets(0),
    )
}

@Composable
private fun AppInfoItem(appName: String, appVersion: String, onCopied: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val appInfo = "$appName $appVersion"

    AppListItem(
        modifier = Modifier.testTag(SettingsScreenTestTag.APP_INFO),
        onClick = {
            clipboard.setText(AnnotatedString(appInfo))
            onCopied()
        },
        leadingContent = { Icon(LucideIcons.Info, null) },
        headlineContent = { Text(appName) },
        supportingContent = { Text(stringResource(Res.string.about_screen_app_version_subtitle, appVersion)) },
        trailingContent = { Icon(LucideIcons.Copy, stringResource(Res.string.settings_copy_version)) },
    )
}

@Composable
private fun AboutExternalLink(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    AppListItem(
        onClick = onClick,
        leadingContent = {
            if (icon != null) {
                Icon(icon, null)
            } else {
                Spacer(Modifier.size(24.dp))
            }
        },
        headlineContent = { Text(label) },
        trailingContent = { Icon(LucideIcons.SquareArrowOutUpRight, null) },
    )
}

@Preview
@Composable
private fun SettingsScreenPreview() {
    TaskfolioThemedPreview {
        SettingsScreen(
            SettingsApp(
                name = "Taskfolio",
                version = "1.2.0",
                storeUrl = "https://store",
                credits = MutableStateFlow(null)
            ),
            onClose = {},
            accountSection = {},
        )
    }
}
