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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider

/** Space kept between a dropdown menu and the window edges. */
private val DropdownMenuEdgeMargin = 16.dp

/** Every dropdown menu of the app uses this one, so that they share shape, colours, elevation and motion. */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // kept composed until the exit animation is over
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = expanded
    if (!transitionState.currentState && !transitionState.targetState) return

    val edgeMarginPx = with(LocalDensity.current) { DropdownMenuEdgeMargin.roundToPx() }
    val positionProvider = remember(edgeMarginPx) { DropdownMenuPositionProvider(edgeMarginPx) }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = MenuDefaults.DefaultMenuProperties,
    ) {
        AnimatedVisibility(
            visibleState = transitionState,
            enter = fadeIn(tween(DropdownMenuFadeMillis)) +
                    scaleIn(
                        animationSpec = tween(DropdownMenuFadeMillis),
                        initialScale = DropdownMenuInitialScale,
                        transformOrigin = DropdownMenuTransformOrigin,
                    ),
            exit = fadeOut(tween(DropdownMenuFadeMillis)) +
                    scaleOut(
                        animationSpec = tween(DropdownMenuFadeMillis),
                        targetScale = DropdownMenuInitialScale,
                        transformOrigin = DropdownMenuTransformOrigin,
                    ),
        ) {
            Surface(
                modifier = modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
                shape = MaterialTheme.shapes.medium,
                color = MenuDefaults.containerColor,
                tonalElevation = MenuDefaults.TonalElevation,
                shadowElevation = MenuDefaults.ShadowElevation,
            ) {
                Column(
                    Modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = DropdownMenuMinWidth)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = DropdownMenuVerticalPadding),
                    content = content,
                )
            }
        }
    }
}

private const val DropdownMenuFadeMillis = 150
private const val DropdownMenuInitialScale = 0.9f
private val DropdownMenuTransformOrigin = TransformOrigin(pivotFractionX = 1f, pivotFractionY = 0f)
private val DropdownMenuMinWidth = 112.dp
private val DropdownMenuVerticalPadding = 8.dp

/**
 * Aligns the menu to the end of its anchor, below it, and keeps it within the window with [edgeMarginPx] around it,
 * even when the anchor is at the window edge.
 */
private class DropdownMenuPositionProvider(private val edgeMarginPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = dropdownMenuOffset(anchorBounds, windowSize, popupContentSize, edgeMarginPx)
}

/**
 * Offset of a dropdown menu of [menuSize] beside [anchorBounds]: below it, aligned to its end, or above when there is no room
 * below. Kept [edgeMarginPx] away from the window edges.
 */
internal fun dropdownMenuOffset(
    anchorBounds: IntRect,
    windowSize: IntSize,
    menuSize: IntSize,
    edgeMarginPx: Int,
): IntOffset {
    val minX = edgeMarginPx
    val maxX = windowSize.width - menuSize.width - edgeMarginPx
    val minY = edgeMarginPx
    val maxY = windowSize.height - menuSize.height - edgeMarginPx
    val x = anchorBounds.right - menuSize.width
    // below the anchor, or above it when there is no room below
    val belowY = anchorBounds.bottom
    val fitsBelow = belowY + menuSize.height <= windowSize.height - edgeMarginPx
    val y = if (fitsBelow) belowY else anchorBounds.top - menuSize.height
    return IntOffset(
        x = x.coerceAtMost(maxX).coerceAtLeast(minX),
        y = y.coerceAtMost(maxY).coerceAtLeast(minY),
    )
}
