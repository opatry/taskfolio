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

import CloudAlert
import LucideIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.opatry.tasks.app.development.FakeRemoteErrors
import net.opatry.tasks.app.development.TasksEndpoint

/** Warns that errors are faked, until closed or changed. */
@Composable
fun FakeRemoteErrorsBanner(errors: FakeRemoteErrors, modifier: Modifier = Modifier) {
    val state by errors.state.collectAsStateWithLifecycle()
    AnimatedVisibility(state.error != null && !state.isBannerDismissed, modifier) {
        Banner(
            message = "Faking remote errors: ${state.error?.label.orEmpty()}, " +
                "${state.endpoints.size} of ${TasksEndpoint.entries.size} endpoints",
            icon = LucideIcons.CloudAlert,
            onClose = errors::dismissBanner,
        )
    }
}
