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

import android.app.Activity
import android.content.Context
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.VectorDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.core.splashscreen.SplashScreenViewProvider
import net.opatry.tasks.app.R
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
class SplashScreenExitTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    /** On screen, otherwise the view never runs its animations. */
    private val splashScreenView = View(context).also {
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(it)
    }

    private fun splashScreen() = mock<SplashScreenViewProvider> {
        on { view } doReturn splashScreenView
        on { iconView } doReturn View(context)
        on { iconAnimationStartMillis } doReturn System.currentTimeMillis()
        on { iconAnimationDurationMillis } doReturn 60_000
    }

    @Test
    fun `given an app ready early, then the rest of the animation is waited for`() {
        assertEquals(600.milliseconds, remainingAnimation(startMillis = 1_000, duration = 900.milliseconds, nowMillis = 1_300))
    }

    @Test
    fun `given an app ready after the animation, then there is no wait`() {
        assertEquals(Duration.ZERO, remainingAnimation(startMillis = 1_000, duration = 900.milliseconds, nowMillis = 5_000))
    }

    @Test
    fun `given no animation, then there is no wait`() {
        assertEquals(Duration.ZERO, remainingAnimation(startMillis = 0, duration = 900.milliseconds, nowMillis = 5_000))
    }

    @Test
    fun `given a clock set back meanwhile, then the wait is never longer than the animation`() {
        assertEquals(900.milliseconds, remainingAnimation(startMillis = 9_000, duration = 900.milliseconds, nowMillis = 1_000))
    }

    /** Robolectric moves the clock forward while animations run. */
    private fun timeToUncoverApp(waitForAnimation: Boolean): Duration {
        val splashScreen = splashScreen()
        var isEnded = false
        val start = SystemClock.uptimeMillis()

        splashScreen.fadeOut(waitForAnimation) { isEnded = true }
        shadowOf(Looper.getMainLooper()).idle()

        verify(splashScreen).remove()
        assertTrue(isEnded)
        return (SystemClock.uptimeMillis() - start).milliseconds
    }

    @Test
    fun `given a running animation, when waiting for it, then the app is uncovered after it`() {
        // less than the 60 s of the animation: the time that really went by since its start is deducted
        assertTrue(timeToUncoverApp(waitForAnimation = true) > 30.seconds)
    }

    @Test
    fun `given a running animation, when not waiting for it, then the app is uncovered at once`() {
        assertTrue(timeToUncoverApp(waitForAnimation = false) < 1.seconds)
    }

    @Test
    @Config(sdk = [31])
    fun `from Android 12, the icon is animated`() {
        assertIs<AnimatedVectorDrawable>(context.getDrawable(R.drawable.ic_splash))
    }

    @Test
    @Config(sdk = [30])
    fun `before Android 12, the icon is still`() {
        assertIs<VectorDrawable>(context.getDrawable(R.drawable.ic_splash))
    }
}
