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

package net.opatry.tasks.app.review

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

private const val MIN_ACTIVE_DAYS = 5
private const val MIN_DAYS_BETWEEN_REQUESTS = 90

sealed interface ReviewStatus {
    data object Due : ReviewStatus

    sealed interface NotDue : ReviewStatus {
        data class TooFewActiveDays(val count: Int, val required: Int) : NotDue
        data object ErrorToday : NotDue
        data class AskedRecently(val date: LocalDate) : NotDue
    }
}

/**
 * Decides whether it's a good day to ask for a review: the user knows the app enough to rate it, had no error that day,
 * and wasn't asked to recently.
 */
class ReviewSchedule(private val storage: ReviewStateStorage) {
    /** Counts [date] as a day of use, once whatever the number of calls. */
    suspend fun recordActiveDay(date: LocalDate) = storage.update { state ->
        if (state.lastActiveDate == date) {
            state
        } else {
            state.copy(activeDayCount = state.activeDayCount + 1, lastActiveDate = date)
        }
    }

    suspend fun recordError(date: LocalDate) = storage.update { it.copy(lastErrorDate = date) }

    /** The store doesn't tell whether its card was shown, so asking for it is what counts. */
    suspend fun recordRequest(date: LocalDate) = storage.update { it.copy(lastRequestDate = date) }

    suspend fun getStatus(date: LocalDate): ReviewStatus {
        val state = storage.get()
        val lastRequestDate = state.lastRequestDate
        return when {
            state.activeDayCount < MIN_ACTIVE_DAYS -> ReviewStatus.NotDue.TooFewActiveDays(state.activeDayCount, MIN_ACTIVE_DAYS)

            lastRequestDate != null && lastRequestDate.daysUntil(date) < MIN_DAYS_BETWEEN_REQUESTS ->
                ReviewStatus.NotDue.AskedRecently(lastRequestDate)

            state.lastErrorDate == date -> ReviewStatus.NotDue.ErrorToday
            else -> ReviewStatus.Due
        }
    }
}
