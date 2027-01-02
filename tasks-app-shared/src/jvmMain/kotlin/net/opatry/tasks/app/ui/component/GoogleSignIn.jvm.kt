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

package net.opatry.tasks.app.ui.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.dialog_cancel
import net.opatry.tasks.resources.sign_in_browser_dialog_message
import net.opatry.tasks.resources.sign_in_browser_dialog_title
import net.opatry.tasks.resources.sign_in_not_stored
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject


@Composable
actual fun rememberGoogleSignIn(onSuccess: suspend (GoogleAuthenticator.OAuthToken) -> Boolean): GoogleSignIn {
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    val authenticator = koinInject<GoogleAuthenticator>()
    val logger = koinInject<Logger>()
    val notStoredMessage = stringResource(Res.string.sign_in_not_stored)
    val currentOnSuccess by rememberUpdatedState(onSuccess)
    var isOngoing by remember { mutableStateOf(false) }
    var ongoingJob by remember { mutableStateOf<Job?>(null) }
    var isInBrowser by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // nothing tells when the page is closed
    if (isInBrowser) {
        ContinueInBrowserDialog(onCancel = { ongoingJob?.cancel() })
    }

    fun onError(e: Exception) {
        logger.logError("Can't authorize Google Tasks", e)
        error = e.message
    }

    return GoogleSignIn(isOngoing, error) {
        isOngoing = true
        error = null
        ongoingJob = coroutineScope.launch {
            try {
                val authCode = authenticator.authorize(SignInScopes, force = true) { url ->
                    isInBrowser = true
                    uriHandler.openUri(url as String)
                }
                isInBrowser = false
                val token = authenticator.getToken(GoogleAuthenticator.Grant.AuthorizationCode(authCode))
                if (!currentOnSuccess(token)) {
                    error = notStoredMessage
                }
            } catch (e: TimeoutCancellationException) {
                onError(e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            } finally {
                isInBrowser = false
                isOngoing = false
            }
        }
    }
}

@Composable
private fun ContinueInBrowserDialog(onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(Res.string.sign_in_browser_dialog_title)) },
        text = { Text(stringResource(Res.string.sign_in_browser_dialog_message)) },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        },
        // most likely a click to come back to the app
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}
