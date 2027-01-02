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

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.runBlocking
import net.opatry.tasks.app.presentation.model.AccountUIModel
import net.opatry.tasks.app.ui.component.AccountSection
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.ADD_ACCOUNT
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_IN_EXPLANATION
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.SIGN_OUT_CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.account
import net.opatry.tasks.app.ui.component.AccountSectionTestTag.signOutButton
import net.opatry.tasks.app.ui.component.GoogleSignIn
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.account_expired
import net.opatry.tasks.resources.account_no_email
import net.opatry.tasks.resources.account_pending
import net.opatry.tasks.resources.onboarding_screen_authorize_cta
import net.opatry.tasks.resources.sign_out_confirm_dialog_message
import net.opatry.tasks.resources.sign_out_unsent_changes_dialog_message
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AccountSectionTest {
    private val alice = AccountUIModel(id = 1, name = "Alice", email = "alice@acme.org", isActive = true)
    private val bob = AccountUIModel(id = 2, name = "Bob", email = "bob@acme.org")

    /** What the user did, in order. */
    private val actions = mutableListOf<String>()

    private fun ComposeUiTest.setAccountSection(
        vararg accounts: AccountUIModel,
        isAccountPending: Boolean = false,
        isSignInOngoing: Boolean = false,
        signInError: String? = null,
    ) = setContent {
        AccountSection(
            accounts = accounts.toList(),
            isAccountPending = isAccountPending,
            signIn = GoogleSignIn(isSignInOngoing, signInError) { actions += "sign in" },
            onSwitch = { actions += "switch to $it" },
            onSignOut = { actions += "sign out of $it" },
        )
    }

    private fun string(resource: StringResource) = runBlocking { getString(resource) }

    @Test
    fun accounts_are_listed_and_the_active_one_is_selected() = runComposeUiTest {
        setAccountSection(alice, bob)

        onNodeWithTag(account(1)).assertIsSelected().assertTextContains("Alice").assertTextContains("alice@acme.org")
        onNodeWithTag(account(2)).assertIsNotSelected().assertTextContains("Bob").assertTextContains("bob@acme.org")
        onNodeWithTag(SIGN_IN_EXPLANATION).assertDoesNotExist()
    }

    @Test
    fun account_without_email_shows_a_placeholder() = runComposeUiTest {
        setAccountSection(alice.copy(email = null))

        onNodeWithTag(account(1)).assertTextContains(string(Res.string.account_no_email))
    }

    @Test
    fun without_account_then_should_offer_to_sign_in() = runComposeUiTest {
        setAccountSection()

        onNodeWithTag(SIGN_IN_EXPLANATION).assertIsDisplayed()
        onNodeWithTag(ADD_ACCOUNT).assertDoesNotExist()
        onNodeWithText(string(Res.string.onboarding_screen_authorize_cta)).performClick()
        assertEquals(listOf("sign in"), actions)
    }

    @Test
    fun clicking_another_account_switches_to_it() = runComposeUiTest {
        setAccountSection(alice, bob)

        onNodeWithTag(account(2)).performClick()

        assertEquals(listOf("switch to 2"), actions)
    }

    @Test
    fun clicking_an_expired_account_reconnects_it() = runComposeUiTest {
        setAccountSection(alice, bob.copy(isConnected = false))

        onNodeWithTag(account(2)).assertTextContains(string(Res.string.account_expired)).performClick()

        assertEquals(listOf("sign in"), actions)
    }

    @Test
    fun another_account_can_be_added() = runComposeUiTest {
        setAccountSection(alice)

        onNodeWithTag(ADD_ACCOUNT).performClick()

        assertEquals(listOf("sign in"), actions)
    }

    @Test
    fun account_cant_be_added_twice_at_the_same_time() = runComposeUiTest {
        setAccountSection(alice, isSignInOngoing = true)

        onNodeWithTag(ADD_ACCOUNT).performClick()

        assertEquals(emptyList(), actions)
    }

    @Test
    fun failure_to_add_an_account_is_shown() = runComposeUiTest {
        setAccountSection(alice, signInError = "No network")

        onNodeWithText("No network").assertIsDisplayed()
    }

    @Test
    fun account_which_cant_be_loaded_yet_is_told() = runComposeUiTest {
        setAccountSection(alice, isAccountPending = true)

        onNodeWithText(string(Res.string.account_pending)).assertIsDisplayed()
    }

    @Test
    fun when_signing_out_then_confirmation_is_needed() = runComposeUiTest {
        setAccountSection(alice, bob)

        onNodeWithTag(signOutButton(2)).performClick()
        onNodeWithTag(SIGN_OUT_CANCEL_BUTTON).performClick()
        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).assertDoesNotExist()
        assertEquals(emptyList(), actions)

        onNodeWithTag(signOutButton(2)).performClick()
        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).performClick()
        assertEquals(listOf("sign out of 2"), actions)
    }

    @Test
    fun when_signing_out_then_only_unsent_changes_of_the_account_should_be_told_as_lost() = runComposeUiTest {
        setAccountSection(alice, bob.copy(hasUnsentChanges = true))

        onNodeWithTag(signOutButton(1)).performClick()
        onNodeWithText(string(Res.string.sign_out_confirm_dialog_message)).assertIsDisplayed()
        onNodeWithTag(SIGN_OUT_CANCEL_BUTTON).performClick()

        onNodeWithTag(signOutButton(2)).performClick()
        onNodeWithText(string(Res.string.sign_out_unsent_changes_dialog_message)).assertIsDisplayed()
    }
}
