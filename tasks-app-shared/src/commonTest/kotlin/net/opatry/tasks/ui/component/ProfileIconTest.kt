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

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.ui.component.ProfileIcon
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.AVATAR_IMAGE
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.FALLBACK_AVATAR_ICON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.LOADING_INDICATOR
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.PROFILE_BUTTON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.UNSIGNED_ICON
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProfileIconTest {

    @Test
    fun when_missing_user_state_then_LOADING_INDICATOR_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(userState = null, onClick = {})
        }

        onNodeWithTag(LOADING_INDICATOR, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_unsigned_user_state_then_UNSIGNED_ICON_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(userState = UserState.Unsigned, onClick = {})
        }

        onNodeWithTag(UNSIGNED_ICON, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_newcomer_user_state_then_UNSIGNED_ICON_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(userState = UserState.Newcomer, onClick = {})
        }

        onNodeWithTag(UNSIGNED_ICON, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Ignore // AsyncImage seems to cause trouble in tests, need investigation
    @Test
    fun when_signed_user_state_with_avatar_then_AVATAR_IMAGE_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(userState = UserState.SignedIn(name = "toto", avatarUrl = "TBD"), onClick = {})
        }

        onNodeWithTag(AVATAR_IMAGE, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_signed_user_state_without_avatar_then_FALLBACK_AVATAR_ICON_should_be_displayed() = runComposeUiTest {
        setContent {
            ProfileIcon(userState = UserState.SignedIn(name = "toto", avatarUrl = null), onClick = {})
        }

        onNodeWithTag(FALLBACK_AVATAR_ICON, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_clicked_then_onClick_should_be_triggered_whatever_the_user_state() = runComposeUiTest {
        var userState by mutableStateOf<UserState?>(null)
        var clicks = 0
        setContent {
            ProfileIcon(userState, onClick = { clicks++ })
        }

        listOf(null, UserState.Unsigned, UserState.SignedIn(name = "toto")).forEach { state ->
            userState = state
            waitForIdle()
            onNodeWithTag(PROFILE_BUTTON).performClick()
        }

        assertEquals(3, clicks)
    }
}
