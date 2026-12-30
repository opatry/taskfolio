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

package net.opatry.tasks.ui.component

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.assertEquals
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.ui.component.ProfileIcon
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.AVATAR_IMAGE
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.FALLBACK_AVATAR_ICON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.LOADING_INDICATOR
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.PROFILE_MENU_TOGGLE
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.SIGN_IN_EXPLANATION
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.SIGN_OUT_BUTTON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.SIGN_OUT_CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.SIGN_OUT_CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.UNSIGNED_ICON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.USER_EMAIL
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.USER_NAME
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.profile_popup_no_email
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ProfileIconTest {

    @Test
    fun when_missing_user_state_then_LOADING_INDICATOR_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = null,
                showUserMenu = true,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(LOADING_INDICATOR)
            .assertIsDisplayed()
    }

    @Test
    fun when_unsigned_user_state_then_UNSIGNED_ICON_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = UserState.Unsigned,
                showUserMenu = false,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(UNSIGNED_ICON, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_newcomer_user_state_then_UNSIGNED_ICON_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = UserState.Newcomer,
                showUserMenu = false,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(UNSIGNED_ICON, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Ignore // AsyncImage seems to cause trouble in tests, need investigation
    @Test
    fun when_signed_user_state_with_avatar_then_AVATAR_IMAGE_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto", avatarUrl = "TBD"),
                showUserMenu = false,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(AVATAR_IMAGE, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_signed_user_state_without_avatar_then_FALLBACK_AVATAR_ICON_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto", avatarUrl = null),
                showUserMenu = false,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(FALLBACK_AVATAR_ICON, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_menu_is_expanded_and_user_state_is_signed_then_user_info_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto", email = "plop@acme.org"),
                showUserMenu = true,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(USER_NAME)
            .assertIsDisplayed()
            .assertTextEquals("toto")

        onNodeWithTag(USER_EMAIL)
            .assertIsDisplayed()
            .assertTextEquals("plop@acme.org")

        onNodeWithTag(SIGN_OUT_BUTTON)
            .assertIsDisplayed()
            .assertIsEnabled()
    }

    @Test
    fun when_menu_is_expanded_and_user_state_has_no_email_then_email_placeholder_should_be_displayed() = runComposeUiTest {
        lateinit var emailPlaceholderStr: String
        setContent {
            emailPlaceholderStr = stringResource(Res.string.profile_popup_no_email)
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto", email = null),
                showUserMenu = true,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(USER_EMAIL)
            .assertIsDisplayed()
            .assertTextEquals(emailPlaceholderStr)
    }

    @Test
    fun when_menu_is_expanded_and_user_state_is_signed_in_and_sign_out_button_is_clicked_then_onSignOut_is_triggered() = runComposeUiTest {
        var signOutTriggered = false
        setContent {
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto"),
                showUserMenu = true,
                onExpand = {},
                onCollapse = {},
                onSignOut = {
                    signOutTriggered = true
                },
                authorizeButton = {},
            )
        }

        onNodeWithTag(SIGN_OUT_BUTTON)
            .performClick()

        assertTrue(signOutTriggered)
    }

    @Test
    fun when_menu_is_expanded_and_user_state_is_unsigned_then_authorize_button_is_displayed() = runComposeUiTest {
        var authorizeButtonConsumed = false
        setContent {
            ProfileIcon(
                userState = UserState.Unsigned,
                showUserMenu = true,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {
                    authorizeButtonConsumed = true
                },
            )
        }

        onNodeWithTag(SIGN_IN_EXPLANATION)
            .assertIsDisplayed()

        assertTrue(authorizeButtonConsumed)
    }

    @Test
    fun when_menu_is_collapsed_and_icon_is_clicked_then_onExpand_should_be_triggered() = runComposeUiTest {
        var expandTriggered = false
        setContent {
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto"),
                showUserMenu = false,
                onExpand = {
                    expandTriggered = true
                },
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(PROFILE_MENU_TOGGLE)
            .assertIsEnabled()
            .performClick()

        assertTrue(expandTriggered)
    }

    @Test
    fun when_menu_is_expanded_then_icon_should_be_disabled() = runComposeUiTest {
        setContent {
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto"),
                showUserMenu = true,
                onExpand = {},
                onCollapse = {},
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithTag(PROFILE_MENU_TOGGLE)
            .assertIsNotEnabled()
    }

    @Test
    fun when_menu_is_expanded_and_tap_outside_then_onCollapse_should_be_triggered() = runComposeUiTest {
        var collapseTriggered = false
        setContent {
            Row {
                Text("Outside")
            }
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto"),
                showUserMenu = true,
                onExpand = {},
                onCollapse = {
                    collapseTriggered = true
                },
                onSignOut = {},
                authorizeButton = {},
            )
        }

        onNodeWithText("Outside")
            .performClick()

        assertTrue(collapseTriggered)
    }

    @Test
    fun `when signing out with unsent changes then confirmation is needed`() = runComposeUiTest {
        var signOutCount = 0
        setContent {
            var showUserMenu by remember { mutableStateOf(true) }
            ProfileIcon(
                userState = UserState.SignedIn(name = "toto"),
                showUserMenu = showUserMenu,
                hasUnsentChanges = true,
                onExpand = { showUserMenu = true },
                onCollapse = { showUserMenu = false },
                onSignOut = { signOutCount++ },
                authorizeButton = {},
            )
        }

        onNodeWithTag(SIGN_OUT_BUTTON).performClick()
        assertEquals(0, signOutCount)
        onNodeWithTag(SIGN_OUT_CANCEL_BUTTON).performClick()
        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).assertDoesNotExist()
        assertEquals(0, signOutCount)

        onNodeWithTag(PROFILE_MENU_TOGGLE).performClick()
        onNodeWithTag(SIGN_OUT_BUTTON).performClick()
        onNodeWithTag(SIGN_OUT_CONFIRM_BUTTON).performClick()
        assertEquals(1, signOutCount)
    }
}
