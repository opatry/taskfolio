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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import net.opatry.logging.Logger
import net.opatry.tasks.app.presentation.ReviewViewModel
import net.opatry.tasks.app.presentation.model.SuccessfulAction
import net.opatry.tasks.app.presentation.model.SuccessfulAction.TaskCompleted
import net.opatry.tasks.app.review.InMemoryReviewStateStorage
import net.opatry.tasks.app.review.ReviewSchedule
import net.opatry.tasks.app.review.ReviewStatus.Due
import net.opatry.tasks.app.review.ReviewStatus.NotDue.AskedRecently
import net.opatry.tasks.app.review.ReviewStatus.NotDue.TooFewActiveDays
import net.opatry.tasks.app.review.StoreReviews
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import org.mockito.BDDMockito.mock
import org.mockito.BDDMockito.then
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.kotlin.any
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private class FakeStoreReviews(var onPrepare: suspend () -> Unit = {}) : StoreReviews {
    var prepareCount = 0

    override suspend fun prepare() {
        prepareCount++
        onPrepare()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private var now = Instant.parse("2026-12-21T12:00:00Z")
    private val today = LocalDate(2026, 12, 21)
    private val schedule = ReviewSchedule(InMemoryReviewStateStorage())
    private val store = FakeStoreReviews()
    private val logger = mock<Logger>()
    private var shownCards = 0

    private fun runReviewTest(
        pastActiveDays: Int = 4,
        test: suspend TestScope.(ReviewViewModel) -> Unit,
    ) = runTest {
        repeat(pastActiveDays) { schedule.recordActiveDay(LocalDate(2026, 12, 1 + it)) }
        val viewModel = ReviewViewModel(schedule, store, { now }, logger)
        val collectorJob = launch { viewModel.cardReady.collect { shownCards++ } }
        test(viewModel)
        collectorJob.cancel()
    }

    @Test
    fun `given a fifth day of use, when a task is completed, then the card comes once the UI has settled`() = runReviewTest { viewModel ->
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceTimeBy(1_900.milliseconds)
        assertEquals(0, shownCards)

        advanceUntilIdle()
        assertEquals(1, shownCards)
        assertEquals(AskedRecently(today), schedule.getStatus(today))
        then(logger).should().logInfo("Review requested")
    }

    @Test
    fun `given a series of completed tasks, then the card comes once`() = runReviewTest { viewModel ->
        repeat(3) {
            viewModel.recordSuccessfulAction(TaskCompleted)
            advanceTimeBy(1_000.milliseconds)
        }
        advanceUntilIdle()
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()

        assertEquals(1, shownCards)
        assertEquals(1, store.prepareCount)
    }

    @Test
    fun `given a new user, when a task is completed, then the day is counted and the store isn't asked`() = runReviewTest(pastActiveDays = 0) { viewModel ->
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()

        assertEquals(TooFewActiveDays(1, required = 5), schedule.getStatus(today))
        then(logger).should().logInfo("Review skipped: 1 of 5 days of use")
        assertEquals(0, store.prepareCount)
        assertEquals(0, shownCards)
    }

    @Test
    fun `given a dialog, when it closes, then the card waits for the next completed task`() = runReviewTest { viewModel ->
        viewModel.holdBack(true)
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()
        viewModel.holdBack(false)
        advanceUntilIdle()
        assertEquals(0, shownCards)
        then(logger).should().logInfo("Review skipped: an app update, a dialog or another app comes first")

        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()
        assertEquals(1, shownCards)
    }

    @Test
    fun `given a dialog opened while the store answers, then the card doesn't come and isn't counted`() = runReviewTest { viewModel ->
        val answer = CompletableDeferred<Unit>()
        store.onPrepare = answer::await
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()

        viewModel.holdBack(true)
        answer.complete(Unit)
        advanceUntilIdle()

        assertEquals(0, shownCards)
        assertEquals(Due, schedule.getStatus(today))
    }

    @Test
    fun `given an unreachable store, then the failure is logged once and the card comes when it is back`() = runReviewTest { viewModel ->
        store.onPrepare = { error("offline") }
        repeat(2) {
            viewModel.recordSuccessfulAction(TaskCompleted)
            advanceUntilIdle()
        }
        assertEquals(0, shownCards)
        assertEquals(Due, schedule.getStatus(today))
        then(logger).should(times(1)).logError(any<String>(), any())
        then(logger).should(times(2)).logInfo("Review skipped: the store is unavailable")

        store.onPrepare = {}
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()
        assertEquals(1, shownCards)
    }

    @Test
    fun `given a card shown, when a task is completed 90 days later, then it comes again`() = runReviewTest { viewModel ->
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()

        now += 90.days
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()

        assertEquals(2, shownCards)
        then(logger).should(never()).logError(any<String>(), any())
    }

    @Test
    fun `given tasks and lists created, then the day is counted but the card waits for a completed task`() = runReviewTest { viewModel ->
        viewModel.recordSuccessfulAction(SuccessfulAction.TaskCreated)
        viewModel.recordSuccessfulAction(SuccessfulAction.TaskListCreated)
        advanceUntilIdle()
        assertEquals(Due, schedule.getStatus(today))
        assertEquals(0, store.prepareCount)

        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()
        assertEquals(1, shownCards)
    }

    @Test
    fun `given an error, when a task is completed, then the card waits for the next day`() = runReviewTest { viewModel ->
        viewModel.recordError()
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()
        assertEquals(0, shownCards)
        then(logger).should().logInfo("Review skipped: an error occurred today")

        now += 1.days
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceUntilIdle()
        assertEquals(1, shownCards)
    }

    @Test
    fun `given a completed task, when an error comes while the UI settles, then the card doesn't come`() = runReviewTest { viewModel ->
        viewModel.recordSuccessfulAction(TaskCompleted)
        advanceTimeBy(1_000.milliseconds)
        viewModel.recordError()
        advanceUntilIdle()

        assertEquals(0, shownCards)
    }
}
