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

package net.opatry.tasks.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview

/** Keeps rows away from the side edges of their pane: to apply on the container of any [AppListItem]. */
val RowsInset = 8.dp

/** The shape of every row of the app, which its hover, press and selection follow. */
private val RowShape: Shape
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.shapes.large

/**
 * A row of the app: always use it instead of Material's `ListItem`, for all of them to look alike.
 *
 * @param onClick `null` when the row does nothing.
 * @param selected whether what the row opens is shown beside, `null` when the row can't be selected.
 */
@Composable
fun AppListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    ListItem(
        // on the item itself: the row, its texts and its selection are a single element for screen readers
        modifier = modifier
            .then(if (selected == null) Modifier else Modifier.semantics { this.selected = selected })
            .then(if (onClick == null) Modifier.clip(RowShape) else Modifier.clickableRow(onClick)),
        headlineContent = headlineContent,
        supportingContent = supportingContent,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        colors = ListItemDefaults.colors(
            containerColor = when (selected) {
                true -> colorScheme.secondaryContainer.copy(alpha = .3f).compositeOver(colorScheme.surfaceContainerHighest)
                false, null -> Color.Unspecified
            },
        ),
    )
}

/** Makes a row with a custom content clickable, with the same look as [AppListItem]. */
@Composable
fun Modifier.clickableRow(onClick: () -> Unit): Modifier = clip(RowShape).clickable(onClick = onClick)

@Preview
@Composable
private fun AppListItemPreview() {
    TaskfolioThemedPreview {
        Column(Modifier.padding(8.dp)) {
            AppListItem(headlineContent = { Text("Row") }, onClick = {})
            AppListItem(headlineContent = { Text("Selected row") }, onClick = {}, selected = true)
        }
    }
}
