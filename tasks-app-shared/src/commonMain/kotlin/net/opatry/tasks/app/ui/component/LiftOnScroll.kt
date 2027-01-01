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

import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.ui.component.LiftOnScrollTestTag.LIFTED_HEADER

@VisibleForTesting
object LiftOnScrollTestTag {
    const val LIFTED_HEADER = "LIFTED_HEADER"
}

private val LiftedElevation = 3.dp

/** A header which casts a light shadow once the content of [scrollState] is scrolled under it. */
@Composable
fun LiftOnScroll(
    scrollState: ScrollableState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isLifted by remember(scrollState) { derivedStateOf { scrollState.canScrollBackward } }
    val elevation by animateDpAsState(if (isLifted) LiftedElevation else 0.dp)
    Surface(
        modifier = if (isLifted) modifier.testTag(LIFTED_HEADER) else modifier,
        color = MaterialTheme.colorScheme.background,
        shadowElevation = elevation,
        content = content,
    )
}
