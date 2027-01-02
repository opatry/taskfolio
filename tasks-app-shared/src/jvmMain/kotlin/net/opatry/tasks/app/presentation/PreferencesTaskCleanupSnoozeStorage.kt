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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import java.util.prefs.Preferences

private const val SNOOZE_KEY_PREFIX = "task_cleanup_snoozed_"

class PreferencesTaskCleanupSnoozeStorage(private val preferences: Preferences) : TaskCleanupSnoozeStorage {
    private val state = MutableStateFlow(read())
    override val snoozeDates: Flow<Map<Long, LocalDate>> = state.asStateFlow()

    override suspend fun snooze(taskListId: Long, date: LocalDate) {
        preferences.put(SNOOZE_KEY_PREFIX + taskListId, date.toString())
        state.update { it + (taskListId to date) }
    }

    override suspend fun clear() {
        state.value.keys.forEach { preferences.remove(SNOOZE_KEY_PREFIX + it) }
        state.value = emptyMap()
    }

    private fun read(): Map<Long, LocalDate> = buildMap {
        preferences.keys()
            .filter { it.startsWith(SNOOZE_KEY_PREFIX) }
            .forEach { key ->
                val taskListId = key.removePrefix(SNOOZE_KEY_PREFIX).toLongOrNull()
                val date = preferences.get(key, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                if (taskListId != null && date != null) {
                    put(taskListId, date)
                }
            }
    }
}
