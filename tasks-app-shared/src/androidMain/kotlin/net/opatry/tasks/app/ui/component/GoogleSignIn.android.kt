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

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.sign_in_not_stored
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject


@Composable
actual fun rememberGoogleSignIn(onSuccess: suspend (GoogleAuthenticator.OAuthToken) -> Boolean): GoogleSignIn {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val authenticator = koinInject<GoogleAuthenticator>()
    val logger = koinInject<Logger>()
    val notStoredMessage = stringResource(Res.string.sign_in_not_stored)
    val currentOnSuccess by rememberUpdatedState(onSuccess)
    var isOngoing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun onError(e: Exception) {
        logger.logError("Can't authorize Google Tasks", e)
        error = e.message
        isOngoing = false
    }

    /** Runs a step of the sign in, which is over when [step] gives an auth code, `null` when Google asks the user first. */
    fun launchStep(step: suspend () -> String?) {
        coroutineScope.launch {
            try {
                val authCode = step() ?: return@launch
                val token = authenticator.getToken(GoogleAuthenticator.Grant.AuthorizationCode(authCode))
                if (!currentOnSuccess(token)) {
                    error = notStoredMessage
                }
                isOngoing = false
            } catch (e: TimeoutCancellationException) {
                onError(e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    val startForResult = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            isOngoing = true
            launchStep {
                val authorization = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
                checkNotNull(authorization.serverAuthCode) { "No auth code in result" }
            }
        } else {
            logger.logInfo("Google Tasks authorization not granted (result code ${result.resultCode})")
            isOngoing = false
        }
    }

    return GoogleSignIn(isOngoing, error) {
        isOngoing = true
        error = null
        launchStep {
            authenticator.authorize(SignInScopes, force = true) { request ->
                val pendingIntent = checkNotNull((request as AuthorizationResult).pendingIntent) { "No pending intent in auth result" }
                startForResult.launch(IntentSenderRequest.Builder(pendingIntent).build())
            }.takeIf(String::isNotEmpty)
        }
    }
}
