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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import net.opatry.tasks.app.ui.component.EditTextDialog
import net.opatry.tasks.app.ui.component.LENGTH_COUNTER_TAG
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.DIALOG_TITLE
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.ERROR_MESSAGE
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.TEXT_FIELD
import net.opatry.tasks.app.ui.component.EditTextDialogTestTag.VALIDATE_BUTTON
import net.opatry.tasks.data.model.GoogleTasksLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditTextDialogTest {
    @Test
    fun when_providing_validate_label_then_validate_button_should_use_this_label() = runComposeUiTest {
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Plop",
                onValidate = {},
            )
        }

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsDisplayed()
            .assertTextEquals("Plop")
    }

    @Test
    fun when_typing_beyond_max_length_then_text_should_stop_at_max_length() = runComposeUiTest {
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
                maxLength = 5,
            )
        }

        onNodeWithTag(TEXT_FIELD)
            .assertIsFocused()
            .performTextInput("abcdefgh")

        onNodeWithTag(TEXT_FIELD, useUnmergedTree = true)
            .assertTextEquals("abcde")
    }

    @Test
    fun when_text_is_below_95_percent_of_max_length_then_length_counter_should_not_be_shown() = runComposeUiTest {
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
                maxLength = 100,
            )
        }

        onNodeWithTag(TEXT_FIELD)
            .performTextInput("a".repeat(94))

        onAllNodesWithTag(LENGTH_COUNTER_TAG, useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun when_text_reaches_95_percent_of_max_length_then_length_counter_should_show_length_and_max() = runComposeUiTest {
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
                maxLength = 100,
            )
        }

        onNodeWithTag(TEXT_FIELD)
            .performTextInput("a".repeat(95))

        onNodeWithTag(LENGTH_COUNTER_TAG, useUnmergedTree = true)
            .assertTextEquals("95/100")
    }

    @Test
    fun when_no_max_length_is_given_then_title_should_accept_google_tasks_max_length() = runComposeUiTest {
        var text: String? = null
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = { text = it },
            )
        }

        val maxTitle = "a".repeat(GoogleTasksLimits.TITLE_MAX_LENGTH)
        onNodeWithTag(TEXT_FIELD)
            .performTextInput(maxTitle + "b")
        onNodeWithTag(VALIDATE_BUTTON, useUnmergedTree = true)
            .performClick()

        assertEquals(maxTitle, text)
    }

    @Test
    fun when_clicking_validate_with_text_then_should_trigger_callback_with_text() = runComposeUiTest {
        var text: String? = null
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                dialogTitle = "my title",
                validateLabel = "Validate",
                onValidate = { text = it },
            )
        }

        onNodeWithTag(TEXT_FIELD)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsFocused()
            .performTextInput("test value")

        onNodeWithTag(VALIDATE_BUTTON, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals("test value", text)
    }

    @Test
    fun when_input_is_blank_and_blank_is_not_allowed_then_validate_button_should_be_disabled() = runComposeUiTest {
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
                allowBlank = false,
            )
        }

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun when_input_is_blank_and_blank_allowed_then_validate_button_should_be_enabled() = runComposeUiTest {
        setContent {
            EditTextDialog(
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
                allowBlank = true,
            )
        }

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsDisplayed()
            .assertIsEnabled()
    }

    @Test
    fun when_dialog_title_is_provided_then_title_node_should_be_displayed_with_provided_title() = runComposeUiTest {
        setContent {
            EditTextDialog(
                dialogTitle = "toto",
                validateLabel = "Validate",
                onDismissRequest = {},
                onValidate = {},
            )
        }

        onNodeWithTag(DIALOG_TITLE)
            .assertIsDisplayed()
            .assertTextEquals("toto")
    }

    @Test
    fun when_dialog_title_is_null_then_no_title_node_should_be_displayed() = runComposeUiTest {
        setContent {
            EditTextDialog(
                dialogTitle = null,
                validateLabel = "Validate",
                onDismissRequest = {},
                onValidate = {},
                allowBlank = true,
            )
        }

        onNodeWithTag(DIALOG_TITLE)
            .assertDoesNotExist()
    }

    @Test
    fun when_dismissed_then_should_trigger_dismiss_callback() = runComposeUiTest {
        var isDismissed = false
        setContent {
            Column {
                Text("Outside", Modifier.clickable {
                    println("HERE I AM")
                })
                EditTextDialog(
                    onDismissRequest = { isDismissed = true },
                    validateLabel = "Validate",
                    onValidate = {},
                )
            }
        }

        onNodeWithText("Outside")
            .performClick()

        assertTrue(isDismissed)
    }

    @Test
    fun when_canceled_then_should_trigger_dismiss_callback() = runComposeUiTest {
        var isDismissed = false
        setContent {
            EditTextDialog(
                onDismissRequest = { isDismissed = true },
                validateLabel = "Validate",
                onValidate = {},
            )
        }

        onNodeWithTag(CANCEL_BUTTON)
            .performClick()

        assertTrue(isDismissed)
    }

    @Test
    fun when_initial_text_is_provided_then_text_field_should_contain_it_and_validate_button_be_enabled() = runComposeUiTest {
        setContent {
            EditTextDialog(
                initialText = "initial text",
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
            )
        }

        onNodeWithTag(TEXT_FIELD, useUnmergedTree = true)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextEquals("initial text")

        onNodeWithTag(VALIDATE_BUTTON)
            .assertIsDisplayed()
            .assertIsEnabled()

        onNodeWithTag(ERROR_MESSAGE)
            .assertDoesNotExist()
    }

    @Test
    fun when_text_is_considered_invalid_then_supporting_text_should_be_displayed() = runComposeUiTest {
        setContent {
            EditTextDialog(
                initialText = "initial text",
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
                allowBlank = false,
            )
        }

        onNodeWithTag(TEXT_FIELD)
            .performTextClearance()

        onNodeWithTag(ERROR_MESSAGE, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun when_initial_text_is_blank_and_blank_is_not_allowed_then_supporting_text_should_be_hidden() = runComposeUiTest {
        setContent {
            EditTextDialog(
                initialText = "",
                onDismissRequest = {},
                validateLabel = "Validate",
                onValidate = {},
            )
        }

        onNodeWithTag(ERROR_MESSAGE)
            .assertDoesNotExist()
    }
}