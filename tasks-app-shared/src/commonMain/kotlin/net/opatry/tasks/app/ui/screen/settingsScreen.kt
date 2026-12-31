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

import ChevronRight
import Check
import Copy
import Copyright
import Earth
import Github
import Grid2x2Plus
import LucideIcons
import Monitor
import Moon
import ShieldCheck
import Smartphone
import SquareArrowOutUpRight
import Star
import Sun
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.ThemeMode
import net.opatry.tasks.app.ui.component.MyBackHandler
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_add_widget_item
import net.opatry.tasks.resources.about_screen_app_version_subtitle
import net.opatry.tasks.resources.about_screen_credits_item
import net.opatry.tasks.resources.about_screen_github_item
import net.opatry.tasks.resources.about_screen_privacy_policy_item
import net.opatry.tasks.resources.about_screen_rate_item
import net.opatry.tasks.resources.about_screen_website_item
import net.opatry.tasks.resources.app_icon
import net.opatry.tasks.resources.navigation_settings
import net.opatry.tasks.resources.settings_copy_version
import net.opatry.tasks.resources.settings_section_about
import net.opatry.tasks.resources.settings_section_appearance
import net.opatry.tasks.resources.settings_section_privacy_credits
import net.opatry.tasks.resources.settings_theme
import net.opatry.tasks.resources.settings_theme_dark
import net.opatry.tasks.resources.settings_theme_light
import net.opatry.tasks.resources.settings_theme_system
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview


@VisibleForTesting
object SettingsScreenTestTag {
    const val THEME = "SETTINGS_SCREEN_THEME"
    const val ADD_WIDGET = "SETTINGS_SCREEN_ADD_WIDGET"

    fun themeMode(mode: ThemeMode) = "SETTINGS_SCREEN_THEME_${mode.name}"
}

/**
 * @property storeUrl where the app can be rated, if it comes from a store.
 * @property onAddWidget offers to add the widget to the home screen, null where it isn't possible.
 * @property themeMode the theme currently in use, as the user picked it.
 * @property onThemeModeSelected called when the user picks another theme.
 */
data class SettingsApp(
    val name: String,
    val version: String,
    val storeUrl: String? = null,
    val onAddWidget: (() -> Unit)? = null,
    val themeMode: ThemeMode = ThemeMode.System,
    val onThemeModeSelected: (ThemeMode) -> Unit = {},
    val aboutLibrariesJsonProvider: suspend () -> String,
)

enum class SettingsScreenDestination {
    Settings,
    Credits,
}

@Composable
fun SettingsScreen(settingsApp: SettingsApp) {
    var currentDestination by remember { mutableStateOf(SettingsScreenDestination.Settings) }

    MyBackHandler({ currentDestination != SettingsScreenDestination.Settings }) {
        // TODO doesn't support deep navigation for now, would need a real "navigator.navigateBack()" if needed
        //  kept simple for now, just handle Android native back to leave Credits screen
        currentDestination = SettingsScreenDestination.Settings
    }

    Scaffold(
        topBar = {
            when (currentDestination) {
                SettingsScreenDestination.Settings -> SettingsScreenTopAppBar()
                SettingsScreenDestination.Credits -> CreditsScreenTopAppBar {
                    currentDestination = SettingsScreenDestination.Settings
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            when (currentDestination) {
                SettingsScreenDestination.Settings -> SettingsScreenContent(settingsApp) { destination ->
                    currentDestination = destination
                }

                SettingsScreenDestination.Credits -> CreditsScreenContent(settingsApp.aboutLibrariesJsonProvider)
            }
        }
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
    onNavigate: (SettingsScreenDestination) -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    BoxWithConstraints {
        val compact = maxWidth < CompactWidth

        LazyColumn {
            item {
                SettingsSectionHeader(stringResource(Res.string.settings_section_appearance), first = true)
            }
            item {
                ThemeModeItem(
                    selected = settingsApp.themeMode,
                    compact = compact,
                    onSelected = settingsApp.onThemeModeSelected,
                )
            }
            settingsApp.onAddWidget?.let { onAddWidget ->
                item {
                    ListItem(
                        modifier = Modifier
                            .testTag(SettingsScreenTestTag.ADD_WIDGET)
                            .clickable(onClick = onAddWidget),
                        leadingContent = { Icon(LucideIcons.Grid2x2Plus, null) },
                        headlineContent = { Text(stringResource(Res.string.about_screen_add_widget_item)) },
                    )
                }
            }

            item {
                SettingsSectionHeader(stringResource(Res.string.settings_section_about))
            }
            item {
                AppInfoItem(settingsApp.name, settingsApp.version)
            }
            settingsApp.storeUrl?.let { storeUrl ->
                item {
                    AboutExternalLink(stringResource(Res.string.about_screen_rate_item), LucideIcons.Star) {
                        uriHandler.openUri(storeUrl)
                    }
                }
            }
            item {
                AboutExternalLink(stringResource(Res.string.about_screen_website_item), LucideIcons.Earth) {
                    uriHandler.openUri(TASKFOLIO_WEBSITE_URL)
                }
            }
            item {
                AboutExternalLink(stringResource(Res.string.about_screen_github_item), LucideIcons.Github) {
                    uriHandler.openUri(TASKFOLIO_GITHUB_URL)
                }
            }

            item {
                SettingsSectionHeader(stringResource(Res.string.settings_section_privacy_credits))
            }
            item {
                AboutExternalLink(stringResource(Res.string.about_screen_privacy_policy_item), LucideIcons.ShieldCheck) {
                    uriHandler.openUri(TASKFOLIO_PRIVACY_POLICY_URL)
                }
            }
            item {
                ListItem(
                    modifier = Modifier.clickable(onClick = { onNavigate(SettingsScreenDestination.Credits) }),
                    leadingContent = { Icon(LucideIcons.Copyright, null) },
                    headlineContent = { Text(stringResource(Res.string.about_screen_credits_item)) },
                    trailingContent = { Icon(LucideIcons.ChevronRight, null) },
                )
            }
        }
    }
}

@Composable
private fun ThemeModeItem(
    selected: ThemeMode,
    compact: Boolean,
    onSelected: (ThemeMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        ListItem(
            modifier = Modifier
                .testTag(SettingsScreenTestTag.THEME)
                .clickable { expanded = true },
            leadingContent = { Icon(themeModeIcon(selected, compact), null) },
            headlineContent = { Text(stringResource(Res.string.settings_theme)) },
            supportingContent = { Text(stringResource(selected.labelRes())) },
            trailingContent = { Icon(LucideIcons.ChevronRight, null) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ThemeMode.entries.forEach { mode ->
                val isSelected = mode == selected
                val emphasis = if (isSelected) MaterialTheme.colorScheme.primary else Color.Unspecified
                DropdownMenuItem(
                    modifier = Modifier.testTag(SettingsScreenTestTag.themeMode(mode)),
                    text = {
                        Text(
                            text = stringResource(mode.labelRes()),
                            color = emphasis,
                            fontWeight = if (isSelected) FontWeight.Bold else null,
                        )
                    },
                    leadingIcon = { Icon(themeModeIcon(mode, compact), null, tint = emphasis) },
                    trailingIcon = if (isSelected) {
                        { Icon(LucideIcons.Check, null, tint = emphasis) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelected(mode)
                    },
                )
            }
        }
    }
}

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
internal fun SettingsScreenTopAppBar() {
    TopAppBar(
        title = { Text(stringResource(Res.string.navigation_settings)) },
        // the app already pads its content below the status bar, the bar must not add it again
        windowInsets = WindowInsets(0),
    )
}

@Composable
private fun AppInfoItem(appName: String, appVersion: String) {
    val clipboard = LocalClipboardManager.current

    ListItem(
        leadingContent = {
            Image(
                painterResource(Res.drawable.app_icon),
                null,
                Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        },
        headlineContent = { Text(appName) },
        supportingContent = { Text(stringResource(Res.string.about_screen_app_version_subtitle, appVersion)) },
        trailingContent = {
            IconButton(onClick = { clipboard.setText(AnnotatedString("$appName $appVersion")) }) {
                Icon(LucideIcons.Copy, stringResource(Res.string.settings_copy_version))
            }
        },
    )
}

@Composable
private fun AboutExternalLink(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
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
                aboutLibrariesJsonProvider = suspend { "" }
            ),
        )
    }
}
