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

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.opatry.logging.Logger
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.data.util.InMemoryGoogleTasks
import net.opatry.tasks.data.util.assertState
import net.opatry.tasks.data.util.runTaskRepositoryTest
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import org.mockito.kotlin.mock
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
class TaskListsViewModelAutoRefreshTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    // a01 in `sync_checklist.md`
    @Test
    fun `disabling then enabling auto refresh does not run syncs in parallel`() {
        val connection = InMemoryGoogleTasks().connect()
        val pendingSyncs = AtomicInt(0)
        val firstSyncStarted = CompletableDeferred<Unit>()
        val secondSyncStarted = CompletableDeferred<Unit>()
        val syncResponse = CompletableDeferred<Unit>()
        connection.beforeRequest = { _, _ ->
            when (pendingSyncs.addAndFetch(1)) {
                1 -> firstSyncStarted.complete(Unit)
                2 -> secondSyncStarted.complete(Unit)
            }
            try {
                syncResponse.await()
            } finally {
                pendingSyncs.addAndFetch(-1)
            }
        }

        runTaskRepositoryTest(connection) { repository ->
            val viewModel = TaskListsViewModel(mock<Logger>(), repository)
            viewModel.enableAutoRefresh(true)
            firstSyncStarted.await()

            viewModel.enableAutoRefresh(false)
            viewModel.enableAutoRefresh(true)
            // real time, auto refresh doesn't run on test dispatcher
            val hasParallelSyncs = withContext(Dispatchers.Default) {
                withTimeoutOrNull(2.seconds) { secondSyncStarted.await() } != null
            }

            viewModel.enableAutoRefresh(false)
            syncResponse.complete(Unit)
            assertState(expected = false, currently = true, actual = hasParallelSyncs, name = "parallel syncs")
        }
    }
}
