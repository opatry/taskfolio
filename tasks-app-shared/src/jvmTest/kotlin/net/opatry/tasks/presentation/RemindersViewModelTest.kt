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

package net.opatry.tasks.presentation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.presentation.RemindersViewModel
import net.opatry.tasks.app.reminder.ReminderSettings
import net.opatry.tasks.app.reminder.ReminderSettingsStorage
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class InMemoryReminderSettingsStorage : ReminderSettingsStorage {
    override val settings = MutableStateFlow(ReminderSettings())

    override suspend fun update(transform: (ReminderSettings) -> ReminderSettings) = settings.update(transform)
}

class RemindersViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val storage = InMemoryReminderSettingsStorage()

    private fun runViewModelTest(hour: Int = 7, test: suspend (RemindersViewModel) -> Unit) = runTest(mainDispatcherRule.testDispatcher) {
        val now = LocalDateTime(2027, 1, 2, hour, 0).toInstant(TimeZone.currentSystemDefault())
        test(RemindersViewModel(storage, NowProvider { now }))
        advanceUntilIdle()
    }

    @Test
    fun `given a new user, then reminders are off and offered`() {
        lateinit var viewModel: RemindersViewModel
        runViewModelTest { viewModel = it }

        assertFalse(viewModel.isEnabled.value)
        assertTrue(viewModel.isOfferPending.value)
    }

    @Test
    fun `given an answered offer, then reminders stay off and aren't offered anymore`() {
        lateinit var viewModel: RemindersViewModel
        runViewModelTest { viewModel = it.apply { onOfferAnswered() } }

        assertFalse(viewModel.isEnabled.value)
        assertFalse(viewModel.isOfferPending.value)
    }

    @Test
    fun `given reminders enabled from the settings, then they aren't offered`() {
        lateinit var viewModel: RemindersViewModel
        runViewModelTest { viewModel = it.apply { enable() } }

        assertTrue(viewModel.isEnabled.value)
        assertFalse(viewModel.isOfferPending.value)
    }

    @Test
    fun `given reminders turned on then off, then they are off and aren't offered`() {
        lateinit var viewModel: RemindersViewModel
        runViewModelTest {
            viewModel = it
            it.enable()
            it.disable()
        }

        assertFalse(viewModel.isEnabled.value)
        assertFalse(viewModel.isOfferPending.value)
    }

    @Test
    fun `given the early morning, when enabling, then today is still to be reminded`() {
        runViewModelTest(hour = 7) { it.enable() }

        assertNull(storage.settings.value.lastReminderDate)
    }

    @Test
    fun `given the afternoon, when enabling, then reminders start tomorrow`() {
        runViewModelTest(hour = 15) { it.enable() }

        assertEquals(LocalDate(2027, 1, 2), storage.settings.value.lastReminderDate)
    }
}
