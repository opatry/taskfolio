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
import Plus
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
import net.opatry.tasks.app.presentation.model.AccountUIModel
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.ADD_ACCOUNT
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_IN_EXPLANATION
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CONFIRM_BUTTON
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.account_add
import net.opatry.tasks.resources.account_expired
import net.opatry.tasks.resources.account_no_email
import net.opatry.tasks.resources.account_pending
import net.opatry.tasks.resources.account_sign_explanation
import net.opatry.tasks.resources.account_sign_out
import net.opatry.tasks.resources.account_sign_out_of
import net.opatry.tasks.resources.dialog_cancel
import net.opatry.tasks.resources.sign_out_confirm_dialog_message
import net.opatry.tasks.resources.sign_out_confirm_dialog_title
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_confirm
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_message
import org.jetbrains.compose.resources.stringResource

@VisibleForTesting
internal object AccountSectionTestTag {
    const val ADD_ACCOUNT = "ACCOUNT_SECTION_ADD_ACCOUNT"
    const val SIGN_OUT_CONFIRM_BUTTON = "ACCOUNT_SECTION_SIGN_OUT_CONFIRM_BUTTON"
    const val SIGN_OUT_CANCEL_BUTTON = "ACCOUNT_SECTION_SIGN_OUT_CANCEL_BUTTON"
    const val SIGN_IN_EXPLANATION = "ACCOUNT_SECTION_SIGN_IN_EXPLANATION"

    fun account(id: Long) = "ACCOUNT_SECTION_ACCOUNT_$id"
    fun signOutButton(id: Long) = "ACCOUNT_SECTION_SIGN_OUT_BUTTON_$id"
}

@Composable
fun AccountSection(viewModel: UserViewModel) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val isAccountPending by viewModel.isAccountPending.collectAsStateWithLifecycle()

    AccountSection(
        accounts = accounts,
        isAccountPending = isAccountPending,
        signIn = rememberGoogleSignIn { token -> viewModel.signIn(token).await() },
        onSwitch = viewModel::switchAccount,
        onSignOut = viewModel::signOut,
    )
}

/**
 * @param accounts `null` until they are known.
 * @param isAccountPending an account was added but can't be listed yet.
 * @param signIn adds an account, or reconnects one of [accounts].
 */
@Composable
fun AccountSection(
    accounts: List<AccountUIModel>?,
    isAccountPending: Boolean,
    signIn: GoogleSignIn,
    onSwitch: (accountId: Long) -> Unit,
    onSignOut: (accountId: Long) -> Unit,
) {
    when {
        accounts == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }

        accounts.isEmpty() -> Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(if (isAccountPending) Res.string.account_pending else Res.string.account_sign_explanation),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(SIGN_IN_EXPLANATION),
            )
            AuthorizeButton(signIn)
        }

        else -> Column {
            accounts.forEach { account ->
                key(account.id) {
                    AccountRow(
                        account = account,
                        onClick = when {
                            !account.isConnected -> signIn.start.takeUnless { signIn.isOngoing }
                            account.isActive -> null
                            else -> {
                                { onSwitch(account.id) }
                            }
                        },
                        onSignOut = { onSignOut(account.id) },
                    )
                }
            }
            AddAccountRow(isAccountPending, signIn)
        }
    }
}

@Composable
private fun AccountRow(account: AccountUIModel, onClick: (() -> Unit)?, onSignOut: () -> Unit) {
    var showSignOutConfirmation by rememberSaveable { mutableStateOf(false) }

    AppListItem(
        modifier = Modifier.testTag(AccountSectionTestTag.account(account.id)),
        onClick = onClick,
        selected = account.isActive,
        leadingContent = {
            RowIconSlot { UserAvatar(UserState.SignedIn(account.name, account.email, account.avatarUrl), size = 32.dp) }
        },
        headlineContent = { Text(account.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(
                    text = account.email ?: stringResource(Res.string.account_no_email),
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                if (!account.isConnected) {
                    Text(stringResource(Res.string.account_expired), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        trailingContent = {
            RowIconSlot {
                TooltipIconButton(
                    icon = LucideIcons.LogOut,
                    label = stringResource(Res.string.account_sign_out_of, account.label),
                    onClick = { showSignOutConfirmation = true },
                    modifier = Modifier.testTag(AccountSectionTestTag.signOutButton(account.id)),
                )
            }
        },
    )

    if (showSignOutConfirmation) {
        SignOutConfirmationDialog(
            account = account,
            onDismiss = { showSignOutConfirmation = false },
            onConfirm = {
                showSignOutConfirmation = false
                onSignOut()
            },
        )
    }
}

/** Accounts often have the same name. */
private val AccountUIModel.label: String
    get() = email ?: name

@Composable
private fun AddAccountRow(isAccountPending: Boolean, signIn: GoogleSignIn) {
    val error = signIn.error
    AppListItem(
        modifier = Modifier.testTag(ADD_ACCOUNT),
        onClick = signIn.start.takeUnless { signIn.isOngoing },
        leadingContent = {
            RowIconSlot {
                if (signIn.isOngoing) {
                    LoadingIndicator(Modifier.size(24.dp))
                } else {
                    Icon(LucideIcons.Plus, null)
                }
            }
        },
        headlineContent = { Text(stringResource(Res.string.account_add)) },
        supportingContent = when {
            error != null -> {
                { Text(error, color = MaterialTheme.colorScheme.error) }
            }

            isAccountPending -> {
                { Text(stringResource(Res.string.account_pending)) }
            }

            else -> null
        },
    )
}

/** As wide as the icons of the other rows, to stay aligned with them, whatever the size of [content]. */
@Composable
private fun RowIconSlot(content: @Composable () -> Unit) {
    Box(Modifier.size(24.dp).wrapContentSize(unbounded = true)) { content() }
}

@Composable
private fun SignOutConfirmationDialog(
    account: AccountUIModel,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val message = if (account.hasUnsentChanges) Res.string.sign_out_unsent_changes_dialog_message else Res.string.sign_out_confirm_dialog_message
    val confirm = if (account.hasUnsentChanges) Res.string.sign_out_unsent_changes_dialog_confirm else Res.string.account_sign_out

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.sign_out_confirm_dialog_title, account.label)) },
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

private val PreviewSignIn = GoogleSignIn(isOngoing = false, error = null, start = {})

@Preview
@Composable
private fun AccountSectionSignedInPreview() {
    TaskfolioThemedPreview {
        AccountSection(
            accounts = listOf(
                AccountUIModel(id = 1, name = "Bob Razowski", email = "bob@monster.inc", isActive = true),
                AccountUIModel(id = 2, name = "James Sullivan", email = "sulli@monster.inc"),
                AccountUIModel(id = 3, name = "Randall Boggs", email = "randall@monster.inc", isConnected = false),
            ),
            isAccountPending = false,
            signIn = PreviewSignIn,
            onSwitch = {},
            onSignOut = {},
        )
    }
}

@Preview
@Composable
private fun AccountSectionUnsignedPreview() {
    TaskfolioThemedPreview {
        AccountSection(
            accounts = emptyList(),
            isAccountPending = false,
            signIn = PreviewSignIn,
            onSwitch = {},
            onSignOut = {},
        )
    }
}
