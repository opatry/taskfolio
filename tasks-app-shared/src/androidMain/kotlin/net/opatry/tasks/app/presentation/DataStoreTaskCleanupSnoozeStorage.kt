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

package net.opatry.tasks.app.presentation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

private const val SNOOZE_KEY_PREFIX = "snoozed_"

class DataStoreTaskCleanupSnoozeStorage(private val dataStore: DataStore<Preferences>) : TaskCleanupSnoozeStorage {
    override val snoozeDates: Flow<Map<Long, LocalDate>> = dataStore.data.map { preferences ->
        buildMap {
            preferences.asMap().forEach { (key, value) ->
                val taskListId = key.name.removePrefix(SNOOZE_KEY_PREFIX).toLongOrNull()
                val date = runCatching { LocalDate.parse(value.toString()) }.getOrNull()
                if (taskListId != null && date != null) {
                    put(taskListId, date)
                }
            }
        }
    }

    override suspend fun snooze(taskListId: Long, date: LocalDate) {
        dataStore.edit { it[stringPreferencesKey(SNOOZE_KEY_PREFIX + taskListId)] = date.toString() }
    }

    override suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.asMap().keys
                .filter { it.name.startsWith(SNOOZE_KEY_PREFIX) }
                .forEach { preferences.remove(it) }
        }
    }
}
