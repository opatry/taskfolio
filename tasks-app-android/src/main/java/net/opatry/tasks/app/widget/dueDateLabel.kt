/*
 * Copyright (c) 2024 Olivier Patry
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

package net.opatry.tasks.app.widget

import android.content.Context
import android.text.format.DateFormat
import kotlinx.datetime.toJavaLocalDate
import net.opatry.tasks.app.R
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.currentDay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** Same wording as in the app, which relies on Compose resources: a widget can't use them. Months are shortened, for lack of room. */
internal fun Context.dueDateLabel(dateRange: DateRange): String? = when (dateRange) {
    DateRange.None -> null

    is DateRange.Overdue -> {
        val numberOfDays = abs(dateRange.numberOfDays)
        val numberOfWeeks = numberOfDays / 7
        when {
            numberOfDays == 1 -> getString(R.string.widget_due_date_yesterday)
            numberOfWeeks == 0 -> resources.getQuantityString(R.plurals.widget_due_date_days_ago, numberOfDays, numberOfDays)
            else -> resources.getQuantityString(R.plurals.widget_due_date_weeks_ago, numberOfWeeks, numberOfWeeks)
        }
    }

    is DateRange.Today -> getString(R.string.widget_due_date_today)

    is DateRange.Later -> when (dateRange.numberOfDays) {
        1 -> getString(R.string.widget_due_date_tomorrow)
        else -> formatDate(dateRange.date.toJavaLocalDate())
    }
}

/** Same as [dueDateLabel], told apart from the due date of the task. */
internal fun Context.deadlineLabel(dateRange: DateRange): String? {
    val label = dueDateLabel(dateRange) ?: return null
    // "today" in the middle of a sentence, contrary to the name of a day or of a month
    val isDate = dateRange is DateRange.Later && dateRange.numberOfDays != 1
    return getString(R.string.widget_deadline, if (isDate) label else label.replaceFirstChar(Char::lowercase))
}

private fun Context.formatDate(date: LocalDate): String {
    val locale = resources.configuration.locales[0]
    val skeleton = if (date.year == currentDay().year) "EEEMMMd" else "yMMMd"
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}
