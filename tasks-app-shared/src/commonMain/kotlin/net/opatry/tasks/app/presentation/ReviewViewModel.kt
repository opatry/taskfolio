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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.presentation.model.SuccessfulAction
import net.opatry.tasks.app.review.ReviewSchedule
import net.opatry.tasks.app.review.ReviewStatus
import net.opatry.tasks.app.review.StoreReviews
import kotlin.time.Duration.Companion.seconds

/** Lets the UI settle, and waits for the last action of a series. */
private val ReviewDelay = 2.seconds

/** Asks for the rating card of the store once the user completes a task. */
class ReviewViewModel(
    private val reviewSchedule: ReviewSchedule,
    private val storeReviews: StoreReviews,
    private val nowProvider: NowProvider,
    private val logger: Logger,
) : ViewModel() {
    private val _cardReady = Channel<Unit>(Channel.CONFLATED)

    /** The card has to be shown now. */
    val cardReady = _cardReady.receiveAsFlow()

    private var requestJob: Job? = null
    private var isHeldBack = false
    private var isStoreFailureLogged = false

    /** While held back, an occasion is skipped, not postponed: the card must not come with another prompt or over another app. */
    fun holdBack(isHeldBack: Boolean) {
        this.isHeldBack = isHeldBack
    }

    /** Any action makes the day count, but only completing a task is a good time to ask. */
    fun recordSuccessfulAction(action: SuccessfulAction) {
        val today = today()
        launchLoggingErrors { reviewSchedule.recordActiveDay(today) }
        when (action) {
            SuccessfulAction.TaskCompleted -> {
                requestJob?.cancel()
                requestJob = launchLoggingErrors { requestReview(today) }
            }

            SuccessfulAction.TaskListCreated,
            SuccessfulAction.TaskCreated -> Unit
        }
    }

    /** The user was told about an error, it isn't the day to ask for a review. */
    fun recordError() {
        val today = today()
        launchLoggingErrors { reviewSchedule.recordError(today) }
    }

    private suspend fun requestReview(today: LocalDate) {
        delay(ReviewDelay)
        // checked again after the store answered, a dialog may have been opened or an error occurred meanwhile
        val skipReason = getSkipReason(today) ?: prepareCard() ?: getSkipReason(today)
        if (skipReason != null) {
            logger.logInfo("Review skipped: $skipReason")
            return
        }
        reviewSchedule.recordRequest(today)
        logger.logInfo("Review requested")
        _cardReady.send(Unit)
    }

    private suspend fun getSkipReason(today: LocalDate): String? = when (val status = reviewSchedule.getStatus(today)) {
        ReviewStatus.Due -> if (isHeldBack) "an app update, a dialog or another app comes first" else null
        is ReviewStatus.NotDue.TooFewActiveDays -> "${status.count} of ${status.required} days of use"
        is ReviewStatus.NotDue.AskedRecently -> "already requested on ${status.date}"
        ReviewStatus.NotDue.ErrorToday -> "an error occurred today"
    }

    private fun today(): LocalDate = nowProvider.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

    private fun launchLoggingErrors(block: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.logError("Error while handling the store review", e)
        }
    }

    /** @return the reason why the card isn't ready, if any. */
    private suspend fun prepareCard(): String? = try {
        storeReviews.prepare()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // fails after each action when offline or without the store, the details once are enough
        if (!isStoreFailureLogged) {
            isStoreFailureLogged = true
            logger.logError("Error while preparing the store review", e)
        }
        "the store is unavailable"
    }
}
