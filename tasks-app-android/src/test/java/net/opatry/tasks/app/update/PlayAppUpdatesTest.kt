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

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.tasks.Tasks
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallState
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class PlayAppUpdatesTest {
    private val manager = mock<AppUpdateManager>()
    private val updates = PlayAppUpdates(manager, mock())

    private fun playSays(availability: Int, installStatus: Int = InstallStatus.UNKNOWN) {
        val info = mock<AppUpdateInfo> {
            on { updateAvailability() } doReturn availability
            on { installStatus() } doReturn installStatus
            on { updatePriority() } doReturn 5
            on { availableVersionCode() } doReturn 105
            on { isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) } doReturn false
            on { isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) } doReturn true
        }
        whenever(manager.appUpdateInfo) doReturn Tasks.forResult(info)
    }

    @Test
    fun `given an available update, when checking, then it is reported`() = runTest {
        playSays(UpdateAvailability.UPDATE_AVAILABLE)

        assertEquals(
            AppUpdateReport(AppUpdateStatus.Available, 5, 105, setOf(AppUpdateKind.Immediate)),
            updates.check(),
        )
    }

    @Test
    fun `given each state of an update, when checking, then its status is reported`() = runTest {
        playSays(UpdateAvailability.UPDATE_NOT_AVAILABLE)
        assertEquals(AppUpdateStatus.None, updates.check().status)

        playSays(UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS, InstallStatus.DOWNLOADING)
        assertEquals(AppUpdateStatus.InProgress, updates.check().status)

        playSays(UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS, InstallStatus.DOWNLOADED)
        assertEquals(AppUpdateStatus.Downloaded, updates.check().status)
    }

    @Test
    fun `when an update starts, then Google Play opens the prompt of its kind`() = runTest {
        val launcher = mock<ActivityResultLauncher<IntentSenderRequest>>()
        val options = argumentCaptor<AppUpdateOptions>()
        playSays(UpdateAvailability.UPDATE_AVAILABLE)
        updates.check()

        updates.start(AppUpdateKind.Immediate, launcher)
        updates.start(AppUpdateKind.Flexible, launcher)

        verify(manager, times(2))
            .startUpdateFlowForResult(any<AppUpdateInfo>(), eq(launcher), options.capture())
        assertEquals(
            listOf(AppUpdateType.IMMEDIATE, AppUpdateType.FLEXIBLE),
            options.allValues.map(AppUpdateOptions::appUpdateType),
        )
    }

    @Test
    fun `when a download ends, then it is told once and nobody listens afterwards`() = runTest {
        var count = 0
        val following = launch(UnconfinedTestDispatcher(testScheduler)) {
            updates.downloads.collect { count++ }
        }
        val listener = argumentCaptor<InstallStateUpdatedListener>()
        verify(manager).registerListener(listener.capture())

        listOf(InstallStatus.DOWNLOADING, InstallStatus.DOWNLOADED).forEach { status ->
            val state = mock<InstallState> { on { installStatus() } doReturn status }
            listener.firstValue.onStateUpdate(state)
        }
        assertEquals(1, count)

        following.cancel()
        testScheduler.advanceUntilIdle()
        verify(manager).unregisterListener(listener.firstValue)
    }
}
