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

import IndentDecrease
import IndentIncrease
import LucideIcons
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.opatry.tasks.app.ui.component.SwipeToIndentTestTag.INDENT_ICON
import net.opatry.tasks.app.ui.component.SwipeToIndentTestTag.UNINDENT_ICON
import kotlin.math.abs
import kotlin.math.roundToInt

@VisibleForTesting
object SwipeToIndentTestTag {
    const val INDENT_ICON = "SWIPE_INDENT_ICON"
    const val UNINDENT_ICON = "SWIPE_UNINDENT_ICON"
}

/** Releasing beyond this distance applies the action, before it nothing happens. */
private val SwipeThreshold = 56.dp
private val SwipeMaxDistance = 80.dp
private val IconSize = 24.dp
private val IconSpacing = 16.dp

/** Swipe toward the end to indent, toward the start to unindent. */
@Composable
internal fun SwipeToIndentBox(
    canIndent: Boolean,
    canUnindent: Boolean,
    onIndent: () -> Unit,
    onUnindent: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val threshold = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val maxDistance = with(LocalDensity.current) { SwipeMaxDistance.toPx() }
    val minOffset = if (canUnindent) -maxDistance else 0f
    val maxOffset = if (canIndent) maxDistance else 0f

    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    val isArmed = abs(offsetX) >= threshold

    LaunchedEffect(isArmed) {
        if (isArmed) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }

    Box(
        modifier
            .clipToBounds()
            .draggable(
                state = rememberDraggableState { delta ->
                    offsetX = (offsetX + delta).coerceIn(minOffset, maxOffset)
                },
                orientation = Orientation.Horizontal,
                enabled = canIndent || canUnindent,
                reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
                onDragStarted = { settleJob?.cancel() },
                onDragStopped = {
                    when {
                        offsetX >= threshold -> onIndent()
                        offsetX <= -threshold -> onUnindent()
                    }
                    // the gesture might be disabled by the action, the row has to go back in place anyway
                    settleJob = coroutineScope.launch {
                        animate(initialValue = offsetX, targetValue = 0f) { value, _ -> offsetX = value }
                    }
                },
            ),
    ) {
        if (offsetX != 0f) {
            val isIndent = offsetX > 0f
            val iconDistance = with(LocalDensity.current) { (IconSize + IconSpacing).toPx() }
            Icon(
                if (isIndent) LucideIcons.IndentIncrease else LucideIcons.IndentDecrease,
                // the same actions are available from the task menu
                contentDescription = null,
                modifier = Modifier
                    .testTag(if (isIndent) INDENT_ICON else UNINDENT_ICON)
                    .align(if (isIndent) Alignment.CenterStart else Alignment.CenterEnd)
                    .offset { IntOffset((if (isIndent) offsetX - iconDistance else offsetX + iconDistance).roundToInt(), 0) }
                    .size(IconSize),
                tint = when {
                    isArmed -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                },
            )
        }
        Box(Modifier.offset { IntOffset(offsetX.roundToInt(), 0) }) {
            content()
        }
    }
}
