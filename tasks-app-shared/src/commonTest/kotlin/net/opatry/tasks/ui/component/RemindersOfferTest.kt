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

package net.opatry.tasks.ui.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import net.opatry.tasks.app.ui.component.RemindersOffer
import net.opatry.tasks.app.ui.component.RemindersOfferTestTag.ACCEPT_BUTTON
import net.opatry.tasks.app.ui.component.RemindersOfferTestTag.DECLINE_BUTTON
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RemindersOfferTest {
    private var isPending by mutableStateOf(true)
    private var isHeldBack by mutableStateOf(false)
    private val answers = mutableListOf<Boolean>()

    private fun ComposeUiTest.setOffer() = setContent {
        RemindersOffer(
            isPending = isPending,
            isHeldBack = isHeldBack,
            onAccept = {
                answers += true
                isPending = false
            },
            onDecline = {
                answers += false
                isPending = false
            },
        )
    }

    private fun ComposeUiTest.answer(buttonTag: String) {
        waitUntilExactlyOneExists(hasTestTag(buttonTag), timeoutMillis = 5_000)
        onNodeWithTag(buttonTag).performClick()
        waitUntilDoesNotExist(hasTestTag(buttonTag), timeoutMillis = 5_000)
        waitForIdle()
    }

    @Test
    fun given_a_pending_offer_when_accepting_then_sheet_leaves_and_it_is_accepted_once() = runComposeUiTest {
        setOffer()

        answer(ACCEPT_BUTTON)

        assertEquals(listOf(true), answers)
    }

    @Test
    fun given_a_pending_offer_when_declining_then_sheet_leaves_and_it_is_declined_once() = runComposeUiTest {
        setOffer()

        answer(DECLINE_BUTTON)

        assertEquals(listOf(false), answers)
    }

    @Test
    fun given_an_answered_offer_then_nothing_is_shown() = runComposeUiTest {
        isPending = false
        setOffer()

        mainClock.advanceTimeBy(5_000)

        onNodeWithTag(ACCEPT_BUTTON).assertDoesNotExist()
    }

    @Test
    fun given_an_offer_held_back_then_it_is_shown_once_it_is_not() = runComposeUiTest {
        isHeldBack = true
        setOffer()
        mainClock.advanceTimeBy(5_000)
        onNodeWithTag(ACCEPT_BUTTON).assertDoesNotExist()

        isHeldBack = false

        waitUntilExactlyOneExists(hasTestTag(ACCEPT_BUTTON), timeoutMillis = 5_000)
    }
}
