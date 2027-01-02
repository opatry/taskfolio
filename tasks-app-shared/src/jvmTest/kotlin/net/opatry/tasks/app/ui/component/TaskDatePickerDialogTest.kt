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

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.datetime.LocalDate
import net.opatry.tasks.app.ui.component.TaskDatePickerDialogTestTag.RESET_BUTTON
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TaskDatePickerDialogTest {
    @Test
    fun `given a date in a month of six weeks then all its days are fully visible`() = runComposeUiTest {
        // six weeks whether they start on a Sunday or a Monday
        setContent {
            TaskDatePickerDialog(LocalDate(2027, 5, 1), resetLabel = "Reset", onDismissRequest = {}, onDateChange = {})
        }

        // the headline and the month also have the year, in the language of the machine
        val days = onAllNodes(hasText("2027", substring = true) and isSelectable()).fetchSemanticsNodes()
        assertEquals(31, days.size)
        days.forEach { day ->
            assertEquals(day.size.height, day.boundsInRoot.height.roundToInt(), "visible height of ${day.config[SemanticsProperties.Text]}")
        }
    }

    @Test
    fun `given a date when removing it then there is no date anymore`() = runComposeUiTest {
        val changes = mutableListOf<LocalDate?>()
        setContent {
            TaskDatePickerDialog(LocalDate(2027, 1, 2), resetLabel = "Reset", onDismissRequest = {}, onDateChange = changes::add)
        }

        onNodeWithTag(RESET_BUTTON).performClick()

        assertEquals(listOf<LocalDate?>(null), changes)
    }

    @Test
    fun `given no date then there is nothing to remove`() = runComposeUiTest {
        setContent {
            TaskDatePickerDialog(null, resetLabel = "Reset", onDismissRequest = {}, onDateChange = {})
        }

        onNodeWithTag(RESET_BUTTON).assertDoesNotExist()
    }
}
