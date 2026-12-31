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

import kotlin.test.Test
import kotlin.test.assertEquals

class AppUpdateOffersTest {
    private val offers = AppUpdateOffers()
    private val flexible = AppUpdateStep.Offer(AppUpdateKind.Flexible, 42)
    private val immediate = AppUpdateStep.Offer(AppUpdateKind.Immediate, 42)

    @Test
    fun `a hotfix is offered full screen`() {
        assertEquals(immediate, offers.nextStep(appUpdateReport(priority = 5)))
    }

    @Test
    fun `a hotfix that can not block the app is still offered`() {
        val report = appUpdateReport(priority = 5, allowedKinds = setOf(AppUpdateKind.Flexible))

        assertEquals(flexible, offers.nextStep(report))
    }

    @Test
    fun `a feature or a bugfix is offered in a bottom sheet`() {
        assertEquals(flexible, offers.nextStep(appUpdateReport(priority = 1)))
        assertEquals(flexible, offers.nextStep(appUpdateReport(priority = 3)))
    }

    @Test
    fun `a feature or a bugfix never blocks the app`() {
        val allowedKinds = setOf(AppUpdateKind.Immediate)

        assertEquals(AppUpdateStep.None, offers.nextStep(appUpdateReport(priority = 1, allowedKinds = allowedKinds)))
        assertEquals(AppUpdateStep.None, offers.nextStep(appUpdateReport(priority = 3, allowedKinds = allowedKinds)))
    }

    @Test
    fun `any other priority is ignored`() {
        listOf(0, 2, 4).forEach { priority ->
            assertEquals(AppUpdateStep.None, offers.nextStep(appUpdateReport(priority = priority)), "priority $priority")
        }
    }

    @Test
    fun `nothing is offered without an update`() {
        assertEquals(AppUpdateStep.None, offers.nextStep(appUpdateReport(AppUpdateStatus.None, priority = 5)))
    }

    @Test
    fun `given an offer already made, then only a newer version is offered`() {
        offers.record(immediate)

        assertEquals(AppUpdateStep.None, offers.nextStep(appUpdateReport(priority = 5, versionCode = 42)))
        assertEquals(
            AppUpdateStep.Offer(AppUpdateKind.Immediate, 43),
            offers.nextStep(appUpdateReport(priority = 5, versionCode = 43)),
        )
    }

    @Test
    fun `given a full screen update left before the end, then it goes on`() {
        offers.record(immediate)

        assertEquals(immediate, offers.nextStep(appUpdateReport(AppUpdateStatus.InProgress)))
    }

    @Test
    fun `given a flexible update downloading, then it is not interrupted`() {
        offers.record(flexible)

        assertEquals(AppUpdateStep.None, offers.nextStep(appUpdateReport(AppUpdateStatus.InProgress)))
    }

    @Test
    fun `given a downloaded update, then the app has to restart whatever the priority`() {
        assertEquals(AppUpdateStep.Restart, offers.nextStep(appUpdateReport(AppUpdateStatus.Downloaded, priority = 0)))
    }
}
