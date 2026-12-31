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
import Copyright
import Earth
import Github
import Grid2x2Plus
import LucideIcons
import ShieldCheck
import SquareArrowOutUpRight
import Star
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview


@VisibleForTesting
object AboutScreenTestTag {
    const val ADD_WIDGET = "ABOUT_SCREEN_ADD_WIDGET"
}

/**
 * @property storeUrl where the app can be rated, if it comes from a store.
 * @property onAddWidget offers to add the widget to the home screen, null where it isn't possible.
 */
data class AboutApp(
    val name: String,
    val version: String,
    val storeUrl: String? = null,
    val onAddWidget: (() -> Unit)? = null,
    val aboutLibrariesJsonProvider: suspend () -> String
)

enum class AboutScreenDestination {
    About,
    Credits,
}

@Composable
fun AboutScreen(aboutApp: AboutApp) {
    var currentDestination by remember { mutableStateOf(AboutScreenDestination.About) }

    MyBackHandler({ currentDestination != AboutScreenDestination.About }) {
        // TODO doesn't support deep navigation for now, would need a real "navigator.navigateBack()" if needed
        //  kept simple for now, just handle Android native back to leave Credits screen
        currentDestination = AboutScreenDestination.About
    }

    Scaffold(
        topBar = {
            when (currentDestination) {
                AboutScreenDestination.About -> AboutScreenTopAppBar(aboutApp.name, aboutApp.version)
                AboutScreenDestination.Credits -> CreditsScreenTopAppBar {
                    currentDestination = AboutScreenDestination.About
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            when (currentDestination) {
                AboutScreenDestination.About -> AboutScreenContent(aboutApp.storeUrl, aboutApp.onAddWidget) { destination ->
                    currentDestination = destination
                }

                AboutScreenDestination.Credits -> CreditsScreenContent(aboutApp.aboutLibrariesJsonProvider)
            }
        }
    }
}

private const val TASKFOLIO_WEBSITE_URL = "https://opatry.github.io/taskfolio/"
private const val TASKFOLIO_GITHUB_URL = "https://github.com/opatry/taskfolio"
private const val TASKFOLIO_PRIVACY_POLICY_URL = "https://opatry.github.io/taskfolio/privacy-policy"

@Composable
fun AboutScreenContent(
    storeUrl: String?,
    onAddWidget: (() -> Unit)?,
    onNavigate: (AboutScreenDestination) -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    LazyColumn {
        if (onAddWidget != null) {
            item {
                ListItem(
                    modifier = Modifier
                        .testTag(AboutScreenTestTag.ADD_WIDGET)
                        .clickable(onClick = onAddWidget),
                    leadingContent = { Icon(LucideIcons.Grid2x2Plus, null) },
                    headlineContent = { Text(stringResource(Res.string.about_screen_add_widget_item)) },
                )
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
        if (storeUrl != null) {
            item {
                AboutExternalLink(stringResource(Res.string.about_screen_rate_item), LucideIcons.Star) {
                    uriHandler.openUri(storeUrl)
                }
            }
        }
        item {
            AboutExternalLink(stringResource(Res.string.about_screen_privacy_policy_item), LucideIcons.ShieldCheck) {
                uriHandler.openUri(TASKFOLIO_PRIVACY_POLICY_URL)
            }
        }
        item {
            ListItem(
                modifier = Modifier.clickable(onClick = { onNavigate(AboutScreenDestination.Credits) }),
                leadingContent = { Icon(LucideIcons.Copyright, null) },
                headlineContent = { Text(stringResource(Res.string.about_screen_credits_item)) },
                trailingContent = { Icon(LucideIcons.ChevronRight, null) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutScreenTopAppBar(appName: String, appVersion: String) {
    TopAppBar(
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(appName)
                // FIXME How to style only the version part taking into account localization?
                Text(stringResource(Res.string.about_screen_app_version_subtitle, appVersion), style = MaterialTheme.typography.labelSmall)
            }
        },
        navigationIcon = { AppIcon() }
    )
}

@Composable
private fun AppIcon() {
    Image(
        painterResource(Res.drawable.app_icon),
        null,
        Modifier
            .padding(8.dp)
            .heightIn(min = 24.dp, max = 48.dp)
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.medium),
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
private fun AboutScreenPreview() {
    TaskfolioThemedPreview {
        AboutScreen(
            AboutApp(
                name = "Taskfolio",
                version = "1.2.0",
                storeUrl = "https://store",
                aboutLibrariesJsonProvider = suspend { "" }
            ),
        )
    }
}
