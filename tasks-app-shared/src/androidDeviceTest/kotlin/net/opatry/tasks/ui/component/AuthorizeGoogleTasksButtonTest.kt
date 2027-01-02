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

package net.opatry.tasks.ui.component

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.auth.api.identity.AuthorizationResult
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.LogcatLogger
import net.opatry.logging.Logger
import net.opatry.tasks.app.ui.component.AuthorizeGoogleTasksButton
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Google asks for the consent of the user. */
private class ConsentAuthenticator : GoogleAuthenticator {
    override suspend fun authorize(
        scopes: List<GoogleAuthenticator.Scope>,
        force: Boolean,
        requestUserAuthorization: (authorizationRequest: Any) -> Unit,
    ): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent("consent").setPackage(context.packageName)
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        requestUserAuthorization(AuthorizationResult(null, null, null, emptyList(), null, pendingIntent))
        return ""
    }

    override suspend fun getToken(grant: GoogleAuthenticator.Grant) = error("No consent")
}

/** The user leaves the consent screen right away. */
private class CancellingRegistryOwner : ActivityResultRegistryOwner {
    var launchCount = 0
        private set

    override val activityResultRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            launchCount++
            dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
        }
    }
}

@OptIn(ExperimentalTestApi::class)
class AuthorizeGoogleTasksButtonTest {
    @BeforeTest
    fun setUp() {
        startKoin {
            modules(
                module {
                    single<GoogleAuthenticator> { ConsentAuthenticator() }
                    single<Logger> { LogcatLogger() }
                }
            )
        }
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun when_consent_is_cancelled_then_user_can_try_again() = runComposeUiTest {
        val registryOwner = CancellingRegistryOwner()
        setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                AuthorizeGoogleTasksButton(Modifier, onSuccess = { true })
            }
        }

        onNode(hasClickAction()).performClick()
        waitForIdle()
        assertEquals(1, registryOwner.launchCount)

        onNode(hasClickAction()).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(2, registryOwner.launchCount)
    }
}
