/*
 * Copyright (c) 2024 Olivier Patry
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

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.onboarding_screen_authorize_cta
import org.jetbrains.compose.resources.stringResource


@Composable
fun AuthorizeGoogleTasksButton(
    modifier: Modifier = Modifier,
    onSuccess: suspend (GoogleAuthenticator.OAuthToken) -> Unit,
) {
    AuthorizeButton(rememberGoogleSignIn(onSuccess), modifier)
}

@Composable
internal fun AuthorizeButton(signIn: GoogleSignIn, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = signIn.start, enabled = !signIn.isOngoing) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(signIn.isOngoing, label = "authorize_button_content") { ongoing ->
                    when {
                        ongoing -> LoadingIndicator(Modifier.size(24.dp))
                        else -> Text(stringResource(Res.string.onboarding_screen_authorize_cta))
                    }
                }
            }
        }

        AnimatedContent(signIn.error, label = "authorize_error_message") { message ->
            Text(message ?: "", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Preview
@Composable
private fun AuthorizeButtonPreview() {
    TaskfolioThemedPreview {
        AuthorizeButton(GoogleSignIn(isOngoing = false, error = null, start = {}), Modifier.padding(16.dp))
    }
}

@Preview
@Composable
private fun AuthorizeButtonErrorPreview() {
    TaskfolioThemedPreview {
        AuthorizeButton(GoogleSignIn(isOngoing = false, error = "Something went wrong", start = {}), Modifier.padding(16.dp))
    }
}

@Preview
@Composable
private fun AuthorizeButtonLoadingPreview() {
    TaskfolioThemedPreview {
        AuthorizeButton(GoogleSignIn(isOngoing = true, error = null, start = {}), Modifier.padding(16.dp))
    }
}
