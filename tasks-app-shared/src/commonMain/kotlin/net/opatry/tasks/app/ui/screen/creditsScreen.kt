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

import LucideIcons
import SquareArrowOutUpRight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.CreditsGroup
import net.opatry.tasks.app.presentation.CreditsLibrary
import net.opatry.tasks.app.presentation.CreditsLicense
import net.opatry.tasks.app.ui.component.AppListItem
import net.opatry.tasks.app.ui.component.BackIconButton
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.credits_screen_license_unknown_authors
import net.opatry.tasks.resources.credits_screen_title
import org.jetbrains.compose.resources.stringResource

/** @param onBack `null` when there is nothing to go back to, beside the settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditsScreenTopAppBar(onBack: (() -> Unit)?) {
    TopAppBar(
        title = {
            Text(stringResource(Res.string.credits_screen_title))
        },
        navigationIcon = {
            if (onBack != null) {
                BackIconButton(onBack)
            }
        }
    )
}

@Composable
fun CreditsScreenContent(
    groups: List<CreditsGroup>?,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onLicenseClick: (String) -> Unit,
) {
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(bottom = 8.dp)) {
        groups?.forEach { (authors, libs) ->
            stickyHeader(key = authors) {
                LibraryAuthorsRow(
                    authors ?: stringResource(Res.string.credits_screen_license_unknown_authors),
                    Modifier.animateItem(),
                )
            }
            items(libs, CreditsLibrary::uniqueId) { lib ->
                LibraryRow(lib, onLicenseClick, Modifier.animateItem())
            }
        }
    }
}

@Composable
internal fun LibraryAuthorsRow(authors: String, modifier: Modifier = Modifier) {
    Text(
        authors,
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .fillMaxWidth()
            .padding(8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
internal fun LibraryRow(lib: CreditsLibrary, onLicenseClick: (String) -> Unit, modifier: Modifier = Modifier) {
    AppListItem(
        modifier = modifier,
        headlineContent = { Text(lib.name) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lib.description?.let { description ->
                    Text(
                        description,
                        maxLines = 3,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    lib.licenses.forEach { license ->
                        LicenseChip(license.name) {
                            license.url?.let { onLicenseClick(it) }
                        }
                    }
                }
            }
        },
        trailingContent = lib.version?.let { version ->
            {
                Text(version, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
internal fun LicenseChip(licenseName: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                licenseName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
        },
        trailingIcon = {
            Icon(
                LucideIcons.SquareArrowOutUpRight,
                null,
                Modifier.size(16.dp)
            )
        },
        shape = MaterialTheme.shapes.extraLarge,
    )
}

private val previewLibrary = CreditsLibrary(
    uniqueId = "com.example:library",
    name = "library",
    version = "1.0.0",
    description = "Description of the library",
    licenses = listOf(CreditsLicense("Apache License 2.0", null)),
)

@Preview
@Composable
private fun CreditsScreenPreview() {
    TaskfolioThemedPreview {
        Scaffold(
            topBar = {
                CreditsScreenTopAppBar {}
            }
        ) { innerPadding ->
            CreditsScreenContent(
                groups = listOf(CreditsGroup("Google", listOf(previewLibrary))),
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
                onLicenseClick = {},
            )
        }
    }
}

@Preview
@Composable
private fun LibraryAuthorsRowPreview() {
    TaskfolioThemedPreview {
        LibraryAuthorsRow(
            "Google",
        )
    }
}

@Preview
@Composable
private fun LibraryRowPreview() {
    TaskfolioThemedPreview {
        LibraryRow(previewLibrary, onLicenseClick = {})
    }
}

@Preview
@Composable
private fun LicenseChipPreview() {
    TaskfolioThemedPreview {
        LicenseChip("Apache-2.0") { }
    }
}

