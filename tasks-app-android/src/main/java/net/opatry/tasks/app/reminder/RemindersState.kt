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

package net.opatry.tasks.app.reminder

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import net.opatry.tasks.app.R
import net.opatry.tasks.app.presentation.RemindersViewModel
import org.koin.compose.koinInject

/**
 * @property areEnabled whether the user wants them, and Android lets the app show them.
 * @property isOfferPending whether they have to be offered to the user.
 * @property onToggled asks for the permission to show notifications when it's needed.
 */
data class RemindersState(
    val areEnabled: Boolean,
    val isOfferPending: Boolean,
    val onToggled: (Boolean) -> Unit,
    val onOfferAnswered: () -> Unit,
)

@Composable
fun rememberRemindersState(
    viewModel: RemindersViewModel,
    snackbarHostState: SnackbarHostState,
    notifications: ReminderNotifications = koinInject(),
): RemindersState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val areWanted by viewModel.isEnabled.collectAsStateWithLifecycle()
    val isOfferPending by viewModel.isOfferPending.collectAsStateWithLifecycle()

    // they can be blocked or allowed from the system settings
    var areAllowed by remember { mutableStateOf(notifications.areAllowed) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        areAllowed = notifications.areAllowed
    }

    val blockedMessage = stringResource(R.string.reminders_blocked)
    val openSettingsLabel = stringResource(R.string.reminders_blocked_open_settings)
    fun enableIfAllowed() {
        areAllowed = notifications.areAllowed
        if (areAllowed) {
            viewModel.enable()
        } else {
            // Android doesn't ask again once refused
            scope.launch {
                val result = snackbarHostState.showSnackbar(blockedMessage, openSettingsLabel, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) {
                    // effective as soon as the user allows them there
                    viewModel.enable()
                    context.openNotificationSettings()
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { enableIfAllowed() }

    return RemindersState(
        areEnabled = areWanted && areAllowed,
        isOfferPending = isOfferPending,
        onToggled = { isEnabled ->
            when {
                !isEnabled -> viewModel.disable()

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifications.areAllowed ->
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)

                else -> enableIfAllowed()
            }
        },
        onOfferAnswered = viewModel::onOfferAnswered,
    )
}

private fun Context.openNotificationSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    } catch (_: ActivityNotFoundException) {
        // some devices don't have it
    }
}
