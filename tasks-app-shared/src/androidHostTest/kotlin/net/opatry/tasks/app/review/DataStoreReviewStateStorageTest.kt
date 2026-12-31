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

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

class DataStoreReviewStateStorageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun runStorageTest(test: suspend (ReviewStateStorage) -> Unit) = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            temporaryFolder.root.resolve("review.preferences_pb")
        }
        test(DataStoreReviewStateStorage(dataStore))
    }

    @Test
    fun `given nothing stored, then state is the default one`() = runStorageTest { storage ->
        assertEquals(ReviewState(), storage.get())
    }

    @Test
    fun `given an updated state, then it is stored`() = runStorageTest { storage ->
        val state = ReviewState(
            activeDayCount = 5,
            lastActiveDate = LocalDate(2026, 12, 31),
            lastErrorDate = LocalDate(2026, 12, 30),
            lastRequestDate = LocalDate(2026, 9, 1),
        )

        storage.update { state }

        assertEquals(state, storage.get())
    }

    @Test
    fun `given a stored state, when updating it, then the update starts from it`() = runStorageTest { storage ->
        storage.update { it.copy(activeDayCount = 4, lastErrorDate = LocalDate(2026, 12, 30)) }

        storage.update { it.copy(activeDayCount = it.activeDayCount + 1, lastErrorDate = null) }

        assertEquals(ReviewState(activeDayCount = 5), storage.get())
    }
}
