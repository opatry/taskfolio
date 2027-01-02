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

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

private val IsEnabled = booleanPreferencesKey("is_enabled")
private val IsOfferAnswered = booleanPreferencesKey("is_offer_answered")

// ISO 8601 date, such as 2026-12-31
private val LastReminderDate = stringPreferencesKey("last_reminder_date")

fun createReminderSettingsStorage(context: Context, target: String): ReminderSettingsStorage {
    // as for the database, tests have their own settings, deleted at each launch
    val file = context.preferencesDataStoreFile(if (target == "test") "reminders_test" else "reminders")
    if (target == "test") {
        file.delete()
    }
    val dataStore = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { file }
    return DataStoreReminderSettingsStorage(dataStore)
}

class DataStoreReminderSettingsStorage(private val dataStore: DataStore<Preferences>) : ReminderSettingsStorage {
    override val settings: Flow<ReminderSettings> = dataStore.data.map { it.toReminderSettings() }

    override suspend fun update(transform: (ReminderSettings) -> ReminderSettings) {
        dataStore.edit { preferences ->
            val settings = transform(preferences.toReminderSettings())
            preferences[IsEnabled] = settings.isEnabled
            preferences[IsOfferAnswered] = settings.isOfferAnswered
            val lastReminderDate = settings.lastReminderDate
            if (lastReminderDate == null) {
                preferences.remove(LastReminderDate)
            } else {
                preferences[LastReminderDate] = lastReminderDate.toString()
            }
        }
    }

    private fun Preferences.toReminderSettings() = ReminderSettings(
        isEnabled = this[IsEnabled] ?: false,
        isOfferAnswered = this[IsOfferAnswered] ?: false,
        lastReminderDate = this[LastReminderDate]?.let(LocalDate::parse),
    )
}
