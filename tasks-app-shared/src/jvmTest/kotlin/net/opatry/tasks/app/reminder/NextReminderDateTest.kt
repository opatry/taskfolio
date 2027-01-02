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

package net.opatry.tasks.app.reminder

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class NextReminderDateTest {
    private val paris = TimeZone.of("Europe/Paris")
    private val today = LocalDate(2027, 1, 2)
    private val yesterday = LocalDate(2027, 1, 1)

    private fun assertNext(expected: String, now: String, timeZone: TimeZone = paris, last: LocalDate? = yesterday) {
        assertEquals(Instant.parse(expected), nextReminderDate(Instant.parse(now), timeZone, last))
    }

    @Test
    fun `given the early morning, then it is today at 8 in the time zone of the user`() {
        assertNext("2027-01-02T08:00:00+01:00", now = "2027-01-02T06:30:00+01:00")
    }

    @Test
    fun `given a reminder already done today, then it is tomorrow`() {
        assertNext("2027-01-03T08:00:00+01:00", now = "2027-01-02T08:01:00+01:00", last = today)
    }

    @Test
    fun `given a late reminder, then it is now`() {
        assertNext("2027-01-02T11:00:00+01:00", now = "2027-01-02T11:00:00+01:00")
    }

    @Test
    fun `given a far east time zone, then the day is the one of the user, not the UTC one`() {
        // still January 1st in UTC
        assertNext("2027-01-02T08:00:00+09:00", now = "2027-01-02T07:00:00+09:00", timeZone = TimeZone.of("Asia/Tokyo"))
    }

    @Test
    fun `given the clock change, then it stays at 8`() {
        assertNext("2027-03-28T08:00:00+02:00", now = "2027-03-27T09:00:00+01:00", last = LocalDate(2027, 3, 27))
    }
}
