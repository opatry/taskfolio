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

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate

private val ActiveDayCount = intPreferencesKey("active_day_count")

// ISO 8601 dates, such as 2026-12-31
private val LastActiveDate = stringPreferencesKey("last_active_date")
private val LastErrorDate = stringPreferencesKey("last_error_date")
private val LastRequestDate = stringPreferencesKey("last_request_date")

class DataStoreReviewStateStorage(private val dataStore: DataStore<Preferences>) : ReviewStateStorage {
    override suspend fun get(): ReviewState = dataStore.data.first().toReviewState()

    override suspend fun update(transform: (ReviewState) -> ReviewState) {
        dataStore.edit { preferences ->
            val state = transform(preferences.toReviewState())
            preferences[ActiveDayCount] = state.activeDayCount
            preferences.setDate(LastActiveDate, state.lastActiveDate)
            preferences.setDate(LastErrorDate, state.lastErrorDate)
            preferences.setDate(LastRequestDate, state.lastRequestDate)
        }
    }

    private fun Preferences.toReviewState() = ReviewState(
        activeDayCount = this[ActiveDayCount] ?: 0,
        lastActiveDate = this[LastActiveDate]?.let(LocalDate::parse),
        lastErrorDate = this[LastErrorDate]?.let(LocalDate::parse),
        lastRequestDate = this[LastRequestDate]?.let(LocalDate::parse),
    )

    private fun MutablePreferences.setDate(key: Preferences.Key<String>, date: LocalDate?) {
        if (date == null) remove(key) else this[key] = date.toString()
    }
}
