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

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/**
 * @property isEnabled whether the user wants to be reminded of the tasks due today.
 * @property isOfferAnswered whether the user already accepted or declined the reminders, they aren't offered again.
 * @property lastReminderDate the last day whose tasks were reminded, or didn't have to be.
 */
data class ReminderSettings(
    val isEnabled: Boolean = false,
    val isOfferAnswered: Boolean = false,
    val lastReminderDate: LocalDate? = null,
)

interface ReminderSettingsStorage {
    val settings: Flow<ReminderSettings>
    suspend fun update(transform: (ReminderSettings) -> ReminderSettings)
}
