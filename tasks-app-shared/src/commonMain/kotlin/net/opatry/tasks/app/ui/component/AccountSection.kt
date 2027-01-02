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

import LogOut
import LucideIcons
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_IN_EXPLANATION
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.USER_EMAIL
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.USER_NAME
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.account_no_email
import net.opatry.tasks.resources.account_sign_explanation
import net.opatry.tasks.resources.account_sign_out
import net.opatry.tasks.resources.dialog_cancel
import net.opatry.tasks.resources.sign_out_confirm_dialog_message
import net.opatry.tasks.resources.sign_out_confirm_dialog_title
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_confirm
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_message
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_title
import org.jetbrains.compose.resources.stringResource

@VisibleForTesting
internal object AccountSectionTestTag {
    const val USER_NAME = "ACCOUNT_SECTION_USER_NAME"
    const val USER_EMAIL = "ACCOUNT_SECTION_USER_EMAIL"
    const val SIGN_OUT_BUTTON = "ACCOUNT_SECTION_SIGN_OUT_BUTTON"
    const val SIGN_OUT_CONFIRM_BUTTON = "ACCOUNT_SECTION_SIGN_OUT_CONFIRM_BUTTON"
    const val SIGN_OUT_CANCEL_BUTTON = "ACCOUNT_SECTION_SIGN_OUT_CANCEL_BUTTON"
    const val SIGN_IN_EXPLANATION = "ACCOUNT_SECTION_SIGN_IN_EXPLANATION"
}

@Composable
fun AccountSection(viewModel: UserViewModel) {
    val userState by viewModel.state.collectAsStateWithLifecycle()
    val hasUnsentChanges by viewModel.hasUnsentChanges.collectAsStateWithLifecycle(false)

    AccountSection(
        userState = userState,
        hasUnsentChanges = hasUnsentChanges,
        onSignOut = viewModel::signOut,
        authorizeButton = { AuthorizeGoogleTasksButton(onSuccess = viewModel::signIn) },
    )
}

@Composable
fun AccountSection(
    userState: UserState?,
    hasUnsentChanges: Boolean,
    onSignOut: () -> Unit,
    authorizeButton: @Composable () -> Unit,
) {
    when (userState) {
        null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }

        UserState.Newcomer,
        UserState.Unsigned -> Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.account_sign_explanation),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(SIGN_IN_EXPLANATION),
            )
            authorizeButton()
        }

        is UserState.SignedIn -> SignedInAccount(userState, hasUnsentChanges, onSignOut)
    }
}

@Composable
private fun SignedInAccount(
    user: UserState.SignedIn,
    hasUnsentChanges: Boolean,
    onSignOut: () -> Unit,
) {
    var showSignOutConfirmation by remember { mutableStateOf(false) }

    AppListItem(
        leadingContent = {
            RowIconSlot { UserAvatar(user, size = 32.dp) }
        },
        headlineContent = {
            Text(user.name, Modifier.testTag(USER_NAME), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                text = user.email ?: stringResource(Res.string.account_no_email),
                modifier = Modifier.testTag(USER_EMAIL),
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        },
        trailingContent = {
            RowIconSlot {
                TooltipIconButton(
                    icon = LucideIcons.LogOut,
                    label = stringResource(Res.string.account_sign_out),
                    onClick = { showSignOutConfirmation = true },
                    modifier = Modifier.testTag(SIGN_OUT_BUTTON),
                )
            }
        },
    )

    if (showSignOutConfirmation) {
        SignOutConfirmationDialog(
            hasUnsentChanges = hasUnsentChanges,
            onDismiss = { showSignOutConfirmation = false },
            onConfirm = {
                showSignOutConfirmation = false
                onSignOut()
            },
        )
    }
}

/** As wide as the icons of the other rows, to stay aligned with them, whatever the size of [content]. */
@Composable
private fun RowIconSlot(content: @Composable () -> Unit) {
    Box(Modifier.size(24.dp).wrapContentSize(unbounded = true)) { content() }
}

@Composable
private fun SignOutConfirmationDialog(
    hasUnsentChanges: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val title = if (hasUnsentChanges) Res.string.sign_out_unsent_changes_dialog_title else Res.string.sign_out_confirm_dialog_title
    val message = if (hasUnsentChanges) Res.string.sign_out_unsent_changes_dialog_message else Res.string.sign_out_confirm_dialog_message
    val confirm = if (hasUnsentChanges) Res.string.sign_out_unsent_changes_dialog_confirm else Res.string.account_sign_out

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(message)) },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(SIGN_OUT_CANCEL_BUTTON)) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag(SIGN_OUT_CONFIRM_BUTTON)) {
                Text(stringResource(confirm))
            }
        },
    )
}

@Preview
@Composable
private fun AccountSectionSignedInPreview() {
    TaskfolioThemedPreview {
        AccountSection(
            userState = UserState.SignedIn(name = "Bob Razowski", email = "bob@monster.inc"),
            hasUnsentChanges = false,
            onSignOut = {},
            authorizeButton = {},
        )
    }
}

@Preview
@Composable
private fun AccountSectionUnsignedPreview() {
    TaskfolioThemedPreview {
        AccountSection(
            userState = UserState.Unsigned,
            hasUnsentChanges = false,
            onSignOut = {},
            authorizeButton = { Button(onClick = {}) { Text("Authorize") } },
        )
    }
}
