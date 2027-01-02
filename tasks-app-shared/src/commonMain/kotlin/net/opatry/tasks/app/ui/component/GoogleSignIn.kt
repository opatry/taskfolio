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

import androidx.compose.runtime.Composable
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.google.tasks.TasksScopes


/** What the user is asked to share at sign in, on every platform. */
internal val SignInScopes = listOf(
    GoogleAuthenticator.Scope.Profile,
    GoogleAuthenticator.Scope.Email,
    GoogleAuthenticator.Scope(TasksScopes.Tasks),
)

/**
 * @property isOngoing from [start] until the account is signed in, or the user gives up.
 * @property error what made the last attempt fail, if it did.
 * @property start lets the user choose a Google account and authorize the app.
 */
class GoogleSignIn(
    val isOngoing: Boolean,
    val error: String?,
    val start: () -> Unit,
)

/** @param onSuccess signs in the account, the sign in is ongoing until it returns. It gives `false` if the account can't be kept on this device. */
@Composable
expect fun rememberGoogleSignIn(onSuccess: suspend (GoogleAuthenticator.OAuthToken) -> Boolean): GoogleSignIn
