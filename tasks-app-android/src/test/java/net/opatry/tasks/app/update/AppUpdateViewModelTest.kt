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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.opatry.logging.Logger
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {
    private val updates = FakeAppUpdates { appUpdateReport(priority = 5) }
    private val offers = AppUpdateOffers()
    private val logger = mock<Logger>()
    private val failures = AppUpdateFailures(logger)
    private val hotfix = AppUpdateStep.Offer(AppUpdateKind.Immediate, 42)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AppUpdateViewModel(updates, offers, failures)

    @Test
    fun `given a hotfix, when checking, then it is offered`() {
        val viewModel = viewModel()

        viewModel.checkForUpdate()

        assertEquals(hotfix, viewModel.nextStep.value)
    }

    @Test
    fun `given a dismissed hotfix, when the app is back, then it is not offered again`() {
        val viewModel = viewModel()
        viewModel.checkForUpdate()
        viewModel.acceptOffer(hotfix)
        assertEquals(AppUpdateStep.None, viewModel.nextStep.value)

        viewModel.checkForUpdate()
        assertEquals(AppUpdateStep.None, viewModel.nextStep.value)

        // the activity was closed and opened again
        val newViewModel = viewModel()
        newViewModel.checkForUpdate()
        assertEquals(AppUpdateStep.None, newViewModel.nextStep.value)
    }

    @Test
    fun `when a download finishes, then the app has to restart`() = runTest {
        val viewModel = viewModel()

        updates.downloads.emit(Unit)

        assertEquals(AppUpdateStep.Restart, viewModel.nextStep.value)
    }

    @Test
    fun `given a downloaded update, when a later check fails, then the app still has to restart`() {
        updates.answer = { appUpdateReport(AppUpdateStatus.Downloaded) }
        val viewModel = viewModel()
        viewModel.checkForUpdate()

        updates.answer = { throw IOException("offline") }
        viewModel.checkForUpdate()

        assertEquals(AppUpdateStep.Restart, viewModel.nextStep.value)
        verify(logger).logError(any(), any<IOException>())
    }

    @Test
    fun `given no answer from the store yet, then it isn't idle`() {
        assertEquals(false, viewModel().isIdle.value)
    }

    @Test
    fun `given no update, when checking, then it is idle`() {
        updates.answer = { appUpdateReport(AppUpdateStatus.None) }
        val viewModel = viewModel()

        viewModel.checkForUpdate()

        assertEquals(true, viewModel.isIdle.value)
    }

    @Test
    fun `given a store that can't answer, when checking, then it is idle`() {
        updates.answer = { throw IOException("offline") }
        val viewModel = viewModel()

        viewModel.checkForUpdate()

        assertEquals(true, viewModel.isIdle.value)
    }

    @Test
    fun `given an offer, then it isn't idle until the app starts again`() {
        val viewModel = viewModel()
        viewModel.checkForUpdate()
        assertEquals(false, viewModel.isIdle.value, "offered")

        viewModel.acceptOffer(hotfix)
        assertEquals(false, viewModel.isIdle.value, "prompt of the store")

        viewModel.checkForUpdate()
        assertEquals(false, viewModel.isIdle.value, "dismissed")

        // the activity was closed and opened again, offline
        updates.answer = { throw IOException("offline") }
        val newViewModel = viewModel()
        newViewModel.checkForUpdate()
        assertEquals(false, newViewModel.isIdle.value, "activity opened again")
    }

    @Test
    fun `given an update downloading since a previous launch, when checking, then it isn't idle`() {
        updates.answer = { appUpdateReport(AppUpdateStatus.InProgress) }
        val viewModel = viewModel()

        viewModel.checkForUpdate()
        assertEquals(false, viewModel.isIdle.value)

        updates.answer = { throw IOException("offline") }
        viewModel.checkForUpdate()
        assertEquals(false, viewModel.isIdle.value, "later check failed")
    }

    @Test
    fun `given an idle app, when a download finishes, then it isn't idle until restarted`() = runTest {
        updates.answer = { appUpdateReport(AppUpdateStatus.None) }
        val viewModel = viewModel()
        viewModel.checkForUpdate()

        updates.downloads.emit(Unit)
        assertEquals(false, viewModel.isIdle.value)

        updates.answer = { appUpdateReport(AppUpdateStatus.Downloaded) }
        viewModel.checkForUpdate()
        assertEquals(false, viewModel.isIdle.value)
    }

    @Test
    fun `given checks that keep failing, then only the first one of the launch is reported as an error`() {
        val error = IllegalStateException("not installed from Google Play")
        updates.answer = { throw error }

        val viewModel = viewModel()
        viewModel.checkForUpdate()
        viewModel.checkForUpdate()
        // the activity was closed and opened again
        viewModel().checkForUpdate()

        verify(logger, times(1)).logError(any(), eq(error))
        verify(logger, times(2)).logInfo(any())
    }
}
