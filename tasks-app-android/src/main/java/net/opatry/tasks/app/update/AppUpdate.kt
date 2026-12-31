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

import kotlinx.coroutines.flow.Flow

/** Flexible: bottom sheet, downloads while the app is used. Immediate: full screen, blocks the app until installed. */
enum class AppUpdateKind { Flexible, Immediate }

/** InProgress: accepted by the user, and not finished. Downloaded: a flexible update waiting for a restart. */
enum class AppUpdateStatus { None, Available, InProgress, Downloaded }

/** What the store says about the update of this install. */
data class AppUpdateReport(
    val status: AppUpdateStatus,
    /** From 0 to 5, chosen when the version was published. */
    val priority: Int,
    val versionCode: Int,
    val allowedKinds: Set<AppUpdateKind>,
)

/** The updates of this install, as the store sees them. */
interface AppUpdates {
    /** Emits each time a flexible update finishes downloading. */
    val downloads: Flow<Unit>

    /** Fails when the store cannot answer. */
    suspend fun check(): AppUpdateReport
}

/** What the app has to do about an update. */
sealed interface AppUpdateStep {
    data object None : AppUpdateStep
    data class Offer(val kind: AppUpdateKind, val versionCode: Int) : AppUpdateStep
    data object Restart : AppUpdateStep
}
