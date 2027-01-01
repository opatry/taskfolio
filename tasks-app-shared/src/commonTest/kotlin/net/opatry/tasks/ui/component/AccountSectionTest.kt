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

package net.opatry.tasks.ui.component

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.runBlocking
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.ui.component.AccountSection
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_IN_EXPLANATION
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.USER_EMAIL
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.USER_NAME
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.account_no_email
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_message
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AccountSectionTest {
    private var signOutCount = 0

    private fun ComposeUiTest.setAccountSection(userState: UserState) = setContent {
        AccountSection(
            userState = userState,
            hasUnsentChanges = false,
            onSignOut = { signOutCount++ },
            authorizeButton = { Text(AUTHORIZE) },
        )
    }

    @Test
    fun when_signed_in_then_user_info_should_be_displayed() = runComposeUiTest {
        setAccountSection(UserState.SignedIn(name = "toto", email = "plop@acme.org"))

        onNodeWithTag(USER_NAME, useUnmergedTree = true).assertTextEquals("toto")
        onNodeWithTag(USER_EMAIL, useUnmergedTree = true).assertTextEquals("plop@acme.org")
        onNodeWithText(AUTHORIZE).assertDoesNotExist()
    }

    @Test
    fun when_signed_in_without_email_then_email_placeholder_should_be_displayed() = runComposeUiTest {
        setAccountSection(UserState.SignedIn(name = "toto", email = null))

        onNodeWithTag(USER_EMAIL, useUnmergedTree = true)
            .assertTextEquals(runBlocking { getString(Res.string.account_no_email) })
    }

    @Test
    fun when_signed_out_then_should_offer_to_sign_in() = runComposeUiTest {
        setAccountSection(UserState.Unsigned)

        onNodeWithTag(SIGN_IN_EXPLANATION).assertIsDisplayed()
        onNodeWithText(AUTHORIZE).assertIsDisplayed()
        onNodeWithTag(SIGN_OUT_BUTTON).assertDoesNotExist()
    }

    @Test
    fun when_signing_out_then_confirmation_is_needed() = runComposeUiTest {
        setAccountSection(UserState.SignedIn(name = "toto"))

        onNodeWithTag(SIGN_OUT_BUTTON).performClick()
        assertEquals(0, signOutCount)
        onNodeWithTag(SIGN_OUT_CANCEL_BUTTON).performClick()
        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).assertDoesNotExist()
        assertEquals(0, signOutCount)

        onNodeWithTag(SIGN_OUT_BUTTON).performClick()
        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).performClick()
        assertEquals(1, signOutCount)
    }

    @Test
    fun when_signing_out_then_only_unsent_changes_should_be_told_as_lost() = runComposeUiTest {
        val lossWarning = runBlocking { getString(Res.string.sign_out_unsent_changes_dialog_message) }
        var hasUnsentChanges by mutableStateOf(false)
        setContent {
            AccountSection(
                userState = UserState.SignedIn(name = "toto"),
                hasUnsentChanges = hasUnsentChanges,
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(SIGN_OUT_BUTTON).performClick()
        onNodeWithText(lossWarning).assertDoesNotExist()

        hasUnsentChanges = true
        onNodeWithText(lossWarning).assertIsDisplayed()
    }

    private companion object {
        const val AUTHORIZE = "Authorize"
    }
}
