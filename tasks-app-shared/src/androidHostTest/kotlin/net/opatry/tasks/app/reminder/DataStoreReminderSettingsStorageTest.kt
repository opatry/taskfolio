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

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

class DataStoreReminderSettingsStorageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun runStorageTest(test: suspend (ReminderSettingsStorage) -> Unit) = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            temporaryFolder.root.resolve("reminders.preferences_pb")
        }
        test(DataStoreReminderSettingsStorage(dataStore))
    }

    @Test
    fun `given nothing stored, then reminders are off and not offered yet`() = runStorageTest { storage ->
        assertEquals(ReminderSettings(isEnabled = false, isOfferAnswered = false, lastReminderDate = null), storage.settings.first())
    }

    @Test
    fun `given updated settings, then they are stored`() = runStorageTest { storage ->
        val settings = ReminderSettings(isEnabled = true, isOfferAnswered = true, lastReminderDate = LocalDate(2027, 1, 2))
        storage.update { settings }
        assertEquals(settings, storage.settings.first())

        storage.update { it.copy(lastReminderDate = null) }
        assertEquals(settings.copy(lastReminderDate = null), storage.settings.first())
    }
}
