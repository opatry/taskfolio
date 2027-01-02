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

package net.opatry.tasks.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.reminder.ReminderSettingsStorage
import net.opatry.tasks.app.reminder.nextReminderDate

class RemindersViewModel(
    private val storage: ReminderSettingsStorage,
    private val nowProvider: NowProvider,
) : ViewModel() {
    val isEnabled: StateFlow<Boolean> = storage.settings
        .map { it.isEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The reminders should be offered, `false` until it is known. */
    val isOfferPending: StateFlow<Boolean> = storage.settings
        .map { !it.isOfferAnswered && !it.isEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun enable() {
        val now = nowProvider.now()
        val timeZone = TimeZone.currentSystemDefault()
        viewModelScope.launch {
            storage.update { settings ->
                // the reminder of the day isn't late, it wasn't wanted yet
                val isTooLateToday = nextReminderDate(now, timeZone, settings.lastReminderDate) <= now
                settings.copy(
                    isEnabled = true,
                    isOfferAnswered = true,
                    lastReminderDate = if (isTooLateToday) now.toLocalDateTime(timeZone).date else settings.lastReminderDate,
                )
            }
        }
    }

    fun disable() {
        viewModelScope.launch {
            storage.update { it.copy(isEnabled = false, isOfferAnswered = true) }
        }
    }

    /** Whatever the answer is, the reminders aren't offered again. */
    fun onOfferAnswered() {
        viewModelScope.launch {
            storage.update { it.copy(isOfferAnswered = true) }
        }
    }
}
