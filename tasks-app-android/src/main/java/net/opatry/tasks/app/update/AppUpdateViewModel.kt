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

package net.opatry.tasks.app.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.opatry.logging.Logger

class AppUpdateViewModel(
    private val updates: AppUpdates,
    private val offers: AppUpdateOffers,
    private val logger: Logger,
) : ViewModel() {
    private val _nextStep = MutableStateFlow<AppUpdateStep>(AppUpdateStep.None)
    val nextStep: StateFlow<AppUpdateStep> = _nextStep.asStateFlow()

    private val _isIdle = MutableStateFlow(false)

    /**
     * No update asks for attention, nor is about to: the store was asked first, and nothing was offered since the app
     * started. [nextStep] doesn't tell, there is nothing to do while the store shows its prompt or downloads.
     */
    val isIdle: StateFlow<Boolean> = _isIdle.asStateFlow()

    private var hasStoreAnswered = false

    init {
        viewModelScope.launch {
            updates.downloads.collect {
                _isIdle.value = false
                _nextStep.value = AppUpdateStep.Restart
            }
        }
    }

    /** Asks the store for an update. A failed check changes nothing on screen. */
    fun checkForUpdate() {
        viewModelScope.launch {
            try {
                val report = updates.check()
                val step = offers.nextStep(report)
                hasStoreAnswered = true
                _isIdle.value = step == AppUpdateStep.None && report.status != AppUpdateStatus.InProgress && !offers.hasOffered
                _nextStep.value = step
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Always so for an app that Google Play did not install.
                logger.logError("Can't check for an app update", e)
                if (!hasStoreAnswered) {
                    _isIdle.value = _nextStep.value == AppUpdateStep.None && !offers.hasOffered
                }
            }
        }
    }

    /** The store flow of [offer] is started: it is not made again for this version until the next launch. */
    fun acceptOffer(offer: AppUpdateStep.Offer) {
        offers.record(offer)
        _isIdle.value = false
        _nextStep.value = AppUpdateStep.None
    }
}
