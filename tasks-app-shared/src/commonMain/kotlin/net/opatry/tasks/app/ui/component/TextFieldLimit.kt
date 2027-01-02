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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue


internal const val LENGTH_COUNTER_TAG = "LENGTH_COUNTER"

/** Keeps at most [maxLength] characters, so pasted or typed text beyond the limit is cut instead of refused. */
internal fun TextFieldValue.truncatedTo(maxLength: Int): TextFieldValue {
    if (text.length <= maxLength) return this
    return copy(
        text = text.take(maxLength),
        selection = TextRange(
            selection.start.coerceAtMost(maxLength),
            selection.end.coerceAtMost(maxLength),
        ),
    )
}

/** The counter shows once the text fills at least 95% of the limit. */
internal fun isNearLimit(length: Int, maxLength: Int): Boolean = length * 100 >= maxLength * 95

/** Shows "length/max" near the limit, in the error color once the limit is reached. */
@Composable
internal fun LengthCounter(length: Int, maxLength: Int, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = isNearLimit(length, maxLength), modifier = modifier) {
        Text(
            text = "$length/$maxLength",
            color = if (length >= maxLength) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag(LENGTH_COUNTER_TAG),
        )
    }
}
