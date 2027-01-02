/*
 * Copyright (c) 2027 Olivier Patry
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

package net.opatry.tasks.app.splash

import androidx.core.splashscreen.SplashScreenViewProvider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val FADE_DURATION = 160.milliseconds

/** Uncovers the app. [waitForAnimation] lets the animation of the icon finish first. */
internal fun SplashScreenViewProvider.fadeOut(waitForAnimation: Boolean, onEnd: () -> Unit) {
    val delay = if (waitForAnimation) {
        remainingAnimation(
            startMillis = iconAnimationStartMillis,
            duration = iconAnimationDurationMillis.milliseconds,
            nowMillis = System.currentTimeMillis(),
        )
    } else {
        Duration.ZERO
    }
    // the app is already there, but must not be touched before it is seen
    view.isClickable = true
    val icon = iconView
    view.animate()
        .alpha(0f)
        .setStartDelay(delay.inWholeMilliseconds)
        .setDuration(FADE_DURATION.inWholeMilliseconds)
        // an animated icon has a surface of its own, which doesn't fade with the view that holds it
        .setUpdateListener { icon.alpha = view.alpha }
        .withEndAction {
            remove()
            onEnd()
        }
}

/** [startMillis] is 0 when nothing is animated: before Android 12, or when the system shows no icon. */
internal fun remainingAnimation(
    startMillis: Long,
    duration: Duration,
    nowMillis: Long,
): Duration {
    if (startMillis <= 0) return Duration.ZERO
    // the clock of the device may change meanwhile
    return (duration - (nowMillis - startMillis).milliseconds).coerceIn(Duration.ZERO, duration)
}
