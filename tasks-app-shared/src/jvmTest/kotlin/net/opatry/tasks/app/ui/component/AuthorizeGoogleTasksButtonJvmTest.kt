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

package net.opatry.tasks.app.ui.component

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.runBlocking
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.google.auth.GoogleAuthenticator.Scope
import net.opatry.google.tasks.TasksScopes
import net.opatry.logging.Logger
import net.opatry.tasks.data.util.RecordingLogger
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.sign_in_not_stored
import org.jetbrains.compose.resources.getString
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class RecordingAuthenticator : GoogleAuthenticator {
    var requestedScopes = emptyList<Scope>()
        private set

    override suspend fun authorize(
        scopes: List<Scope>,
        force: Boolean,
        requestUserAuthorization: (data: Any) -> Unit,
    ): String {
        requestedScopes = scopes
        return "code"
    }

    override suspend fun getToken(grant: GoogleAuthenticator.Grant) =
        GoogleAuthenticator.OAuthToken(accessToken = "token", expiresIn = 3600, scope = "", tokenType = GoogleAuthenticator.OAuthToken.TokenType.Bearer)
}

@OptIn(ExperimentalTestApi::class)
class AuthorizeGoogleTasksButtonJvmTest {
    private val authenticator = RecordingAuthenticator()

    @BeforeTest
    fun setUp() {
        startKoin {
            modules(
                module {
                    single<GoogleAuthenticator> { authenticator }
                    single<Logger> { RecordingLogger() }
                }
            )
        }
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `signing in asks for the profile, the email and the tasks`() = runComposeUiTest {
        setContent { AuthorizeGoogleTasksButton(onSuccess = { true }) }

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(
            setOf(Scope.Profile, Scope.Email, Scope(TasksScopes.Tasks)),
            authenticator.requestedScopes.toSet(),
        )
    }

    @Test
    fun `user is told when the account can't be stored, and can try again`() = runComposeUiTest {
        var isStored = false
        setContent { AuthorizeGoogleTasksButton(onSuccess = { isStored }) }
        val message = runBlocking { getString(Res.string.sign_in_not_stored) }

        onNode(hasClickAction()).performClick()
        waitForIdle()
        onNodeWithText(message).assertExists()

        isStored = true
        onNode(hasClickAction()).assertIsEnabled().performClick()
        waitForIdle()
        onNodeWithText(message).assertDoesNotExist()
    }
}
