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

import kotlinx.datetime.LocalDate
import net.opatry.tasks.app.ui.component.format
import kotlin.test.Test
import kotlin.test.assertEquals

@Suppress("TestFunctionName")
class DateFormatTest {
    private val date = LocalDate(2027, 1, 7)

    @Test
    fun a_date_of_this_year_follows_the_language() {
        assertEquals("Thu, Jan 7", date.format(withYear = false, "en-US"))
        assertEquals("jeu. 7 janv.", date.format(withYear = false, "fr-FR"))
    }

    @Test
    fun a_date_of_another_year_follows_the_language() {
        assertEquals("January 7, 2027", date.format(withYear = true, "en-US"))
        assertEquals("7 janvier 2027", date.format(withYear = true, "fr-FR"))
    }
}
