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

package net.opatry.tasks.app.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import net.opatry.tasks.app.R
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Offers the update of the app: the Google Play prompt first, then a message in [snackbarHostState] to restart once a
 * flexible update has downloaded.
 */
@Composable
fun AppUpdatePrompt(
    snackbarHostState: SnackbarHostState,
    viewModel: AppUpdateViewModel = koinViewModel(),
    playUpdates: PlayAppUpdates = koinInject(),
) {
    val nextStep by viewModel.nextStep.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.checkForUpdate()
        onPauseOrDispose {}
    }

    // The result needs no handling: an update still pending comes back through the next check.
    val launcher = rememberLauncherForActivityResult(StartIntentSenderForResult()) {}
    val message = stringResource(R.string.app_update_downloaded)
    val restart = stringResource(R.string.app_update_restart)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(nextStep, lifecycle) {
        when (val step = nextStep) {
            AppUpdateStep.None -> Unit

            is AppUpdateStep.Offer -> {
                viewModel.acceptOffer(step)
                playUpdates.start(step.kind, launcher)
            }

            // It leaves on its own, not to cover the screen for long, and comes back each time the app is resumed.
            AppUpdateStep.Restart -> lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = restart,
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) playUpdates.restart()
            }
        }
    }
}
