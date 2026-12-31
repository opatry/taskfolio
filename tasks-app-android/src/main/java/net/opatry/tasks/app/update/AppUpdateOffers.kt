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

// The levels of the publish workflow, see _ci/playstore.sh
private const val FEATURE_PRIORITY = 1
private const val BUGFIX_PRIORITY = 3
private const val HOTFIX_PRIORITY = 5

/**
 * Decides what to do about an update, and remembers the offers made since the app started: the store reports an update
 * until it is installed, so each return to the app would offer it again. A dismissed one comes back at the next launch.
 */
class AppUpdateOffers {
    private val offeredVersions = mutableSetOf<Int>()

    // The store does not say which kind is in progress, and only an immediate one has a flow to go back to.
    private var startedKind: AppUpdateKind? = null

    val hasOffered: Boolean
        get() = startedKind != null

    fun nextStep(report: AppUpdateReport): AppUpdateStep = when (report.status) {
        AppUpdateStatus.None -> AppUpdateStep.None
        AppUpdateStatus.Downloaded -> AppUpdateStep.Restart
        AppUpdateStatus.Available -> {
            val kind = preferredKinds(report.priority).firstOrNull { it in report.allowedKinds }
            if (kind == null || report.versionCode in offeredVersions) {
                AppUpdateStep.None
            } else {
                AppUpdateStep.Offer(kind, report.versionCode)
            }
        }

        AppUpdateStatus.InProgress -> when (startedKind) {
            null, AppUpdateKind.Flexible -> AppUpdateStep.None
            AppUpdateKind.Immediate -> AppUpdateStep.Offer(AppUpdateKind.Immediate, report.versionCode)
        }
    }

    fun record(offer: AppUpdateStep.Offer) {
        offeredVersions += offer.versionCode
        startedKind = offer.kind
    }

    private fun preferredKinds(priority: Int): List<AppUpdateKind> = when (priority) {
        // A hotfix the store does not let block the app is still offered.
        HOTFIX_PRIORITY -> listOf(AppUpdateKind.Immediate, AppUpdateKind.Flexible)
        FEATURE_PRIORITY, BUGFIX_PRIORITY -> listOf(AppUpdateKind.Flexible)
        else -> emptyList()
    }
}
