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

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import net.opatry.tasks.app.review.ReviewStatus.Due
import net.opatry.tasks.app.review.ReviewStatus.NotDue.AskedRecently
import net.opatry.tasks.app.review.ReviewStatus.NotDue.ErrorToday
import net.opatry.tasks.app.review.ReviewStatus.NotDue.TooFewActiveDays
import kotlin.test.Test
import kotlin.test.assertEquals

private fun december(day: Int) = LocalDate(2026, 12, day)

class ReviewScheduleTest {
    private fun runReviewScheduleTest(test: suspend (ReviewSchedule) -> Unit) = runTest {
        test(ReviewSchedule(InMemoryReviewStateStorage()))
    }

    @Test
    fun `given a new user, then review is not due`() = runReviewScheduleTest { schedule ->
        assertEquals(TooFewActiveDays(0, required = 5), schedule.getStatus(december(1)))
    }

    @Test
    fun `given several actions the same day, then it counts as a single day`() = runReviewScheduleTest { schedule ->
        repeat(10) { schedule.recordActiveDay(december(1)) }

        assertEquals(TooFewActiveDays(1, required = 5), schedule.getStatus(december(1)))
    }

    @Test
    fun `given days of use, even apart, then review is due from the fifth`() = runReviewScheduleTest { schedule ->
        listOf(1, 2, 8, 15).forEach { schedule.recordActiveDay(december(it)) }
        assertEquals(TooFewActiveDays(4, required = 5), schedule.getStatus(december(15)))

        schedule.recordActiveDay(december(20))
        assertEquals(Due, schedule.getStatus(december(20)))
    }

    @Test
    fun `given a request, then review is due again after 90 days`() = runReviewScheduleTest { schedule ->
        (1..5).forEach { schedule.recordActiveDay(december(it)) }

        schedule.recordRequest(december(5))

        assertEquals(AskedRecently(december(5)), schedule.getStatus(december(5)))
        assertEquals(AskedRecently(december(5)), schedule.getStatus(LocalDate(2027, 3, 4)))
        assertEquals(Due, schedule.getStatus(LocalDate(2027, 3, 5)))
    }

    @Test
    fun `given an error, then review is not due until the next day`() = runReviewScheduleTest { schedule ->
        (1..5).forEach { schedule.recordActiveDay(december(it)) }

        schedule.recordError(december(5))

        assertEquals(ErrorToday, schedule.getStatus(december(5)))
        assertEquals(Due, schedule.getStatus(december(6)))
    }
}
