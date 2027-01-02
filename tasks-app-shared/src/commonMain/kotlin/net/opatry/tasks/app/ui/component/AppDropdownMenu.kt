/*
 * Copyright (c) 2026 Olivier Patry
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

import androidx.collection.intListOf
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Material centers a menu too tall for its own vertical margin, so its height is capped to keep that margin (not exposed by Material). */
private val MenuVerticalMargin = 48.dp

/** Material's own horizontal margin, not exposed. */
private val MenuHorizontalMargin = 8.dp

/**
 * The dropdown menu of the app, every menu uses it so that they share the same shape, colours and elevation.
 *
 * Position, margin to the window edges and motion are the ones of Material's [DropdownMenuPopup].
 * `DropdownMenu` isn't used because it sticks to the window edges: it forces its horizontal margin to 0.
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchorPosition: MenuAnchorPosition = MenuAnchorPosition.Below,
    content: @Composable ColumnScope.() -> Unit,
) {
    val maxHeight = LocalWindowInfo.current.containerDpSize.height - MenuVerticalMargin * 2
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(anchorPosition),
    ) {
        DropdownMenuGroup(
            shapes = MenuGroupShapes(
                shape = MaterialTheme.shapes.medium,
                inactiveShape = MaterialTheme.shapes.medium,
            ),
            modifier = Modifier
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState()),
            containerColor = MenuDefaults.containerColor,
            content = content,
        )
    }
}

/**
 * A menu opened from an item of an [AppDropdownMenu], to call next to this item in a `Box`.
 *
 * It opens beside the first menu, or over it when the window is too narrow, below the item to keep it visible.
 */
@Composable
fun AppDropdownSubmenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val margin = with(LocalDensity.current) { MenuHorizontalMargin.roundToPx() }
    // Material moves the last candidate inside the window when none fits
    val anchorPosition = remember(margin) {
        MenuAnchorPosition.Custom(
            xCandidates = {
                val leftSide = anchorBounds.left - menuSize.width
                when (layoutDirection) {
                    LayoutDirection.Ltr -> intListOf(leftSide, anchorBounds.right, anchorBounds.right - menuSize.width)
                    LayoutDirection.Rtl -> intListOf(anchorBounds.right, leftSide, anchorBounds.left)
                }
            },
            yCandidates = {
                val isBeside = anchorBounds.left - menuSize.width >= margin ||
                    anchorBounds.right + menuSize.width <= windowSize.width - margin
                intListOf(if (isBeside) anchorBounds.top else anchorBounds.bottom)
            },
        )
    }
    AppDropdownMenu(expanded, onDismissRequest, modifier, anchorPosition, content)
}
