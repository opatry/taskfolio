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

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.datetime.LocalDate
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.currentDay
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DateLabelLanguageTest {
    private val initialLocale = Locale.getDefault()

    @AfterTest
    fun tearDown() {
        Locale.setDefault(initialLocale)
    }

    @Test
    fun `given the app in French when a task is due another year then its date is in French`() {
        assertEquals("12 octobre 2099", labelOf(LocalDate(2099, 10, 12), Locale.FRANCE))
    }

    @Test
    fun `given the app in English when a task is due another year then its date is in English`() {
        assertEquals("October 12, 2099", labelOf(LocalDate(2099, 10, 12), Locale.US))
    }

    @Test
    fun `given the app in French when a task is due this year then its date is in French`() {
        val label = labelOf(LocalDate(currentDay().year, 12, 31), Locale.FRANCE)
        // the name of the day depends on the year
        assertEquals("31 déc.", label.substringAfter(' '))
    }

    private fun labelOf(date: LocalDate, locale: Locale): String {
        Locale.setDefault(locale)
        lateinit var label: String
        runComposeUiTest {
            setContent { label = DateRange.Later(date, numberOfDays = 2).toLabel() }
        }
        return label
    }
}
