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

import android.app.Activity
import com.google.android.play.core.review.ReviewInfo
import com.google.android.play.core.review.ReviewManager
import kotlinx.coroutines.tasks.await
import net.opatry.logging.Logger

/** The in-app rating card of Google Play. */
class PlayReviews(
    private val reviewManager: ReviewManager,
    private val logger: Logger,
) : StoreReviews {
    private var reviewInfo: ReviewInfo? = null

    override suspend fun prepare() {
        reviewInfo = reviewManager.requestReviewFlow().await()
    }

    /** Shows the card got by the last [prepare]. Google Play may decide to show nothing, and doesn't tell. */
    fun show(activity: Activity) {
        val reviewInfo = reviewInfo ?: return
        this.reviewInfo = null
        reviewManager.launchReviewFlow(activity, reviewInfo).addOnFailureListener { e ->
            logger.logError("Error while showing the store review", e)
        }
    }
}
