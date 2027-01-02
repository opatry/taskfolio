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

package net.opatry.tasks.app.auth

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.google.tasks.HttpTasksApi
import net.opatry.google.tasks.TasksApi
import net.opatry.google.tasks.TasksApiException
import net.opatry.google.tasks.TasksApiHttpResponseValidator
import net.opatry.tasks.CredentialsStorage
import net.opatry.tasks.TokenCache
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock

private const val UNAUTHORIZED_BODY =
    """{"error": {"code": 401, "message": "Invalid Credentials", "errors": [{"message": "Invalid Credentials", "domain": "global", "reason": "authError"}]}}"""

private const val ACCOUNT_ID = 42L

class StoredTokenAuthProviderTest {
    private var tokenCache: TokenCache? = null
    private val signInExpiration = SignInExpiration()
    private val credentialsStorage = object : CredentialsStorage {
        override suspend fun load(): TokenCache? = tokenCache
        override suspend fun store(tokenCache: TokenCache) {
            this@StoredTokenAuthProviderTest.tokenCache = tokenCache
        }
    }

    /** Only accepts requests with the `valid` token. */
    private fun createTasksApi(tokenCache: TokenCache, authenticator: GoogleAuthenticator): TasksApi {
        this.tokenCache = tokenCache
        val engine = MockEngine { request ->
            val isAuthorized = request.headers[HttpHeaders.Authorization] == "Bearer valid"
            respond(
                content = if (isAuthorized) "" else UNAUTHORIZED_BODY,
                status = if (isAuthorized) HttpStatusCode.NoContent else HttpStatusCode.Unauthorized,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    HttpHeaders.WWWAuthenticate to listOf("Bearer realm=\"https://accounts.google.com/\""),
                ),
            )
        }
        val httpClient = HttpClient(engine) {
            install(ContentNegotiation) { json() }
            expectSuccess = true
            HttpResponseValidator(TasksApiHttpResponseValidator("localhost"))
            install(Auth) {
                providers += StoredTokenAuthProvider(ACCOUNT_ID, credentialsStorage, Clock.System::now, mock(), signInExpiration) { authenticator }
            }
        }
        return HttpTasksApi(httpClient)
    }

    @Test
    fun `expired token is refreshed`() = runBlocking {
        val authenticator = mock<GoogleAuthenticator> {
            onBlocking { getToken(GoogleAuthenticator.Grant.RefreshToken("refresh")) } doReturn
                    GoogleAuthenticator.OAuthToken(accessToken = "valid", expiresIn = 3600, scope = "", tokenType = GoogleAuthenticator.OAuthToken.TokenType.Bearer)
        }
        val tasksApi = createTasksApi(TokenCache("expired", "refresh"), authenticator)

        tasksApi.delete("list", "task")

        assertEquals("valid", tokenCache?.accessToken)
        assertEquals("refresh", tokenCache?.refreshToken)
    }

    @Test
    fun `request refused for its credentials is reported as such when token refresh fails`() = runBlocking<Unit> {
        val authenticator = mock<GoogleAuthenticator> {
            onBlocking { getToken(any()) } doSuspendableAnswer { error("refresh token expired") }
        }
        val tasksApi = createTasksApi(TokenCache("access", "refresh"), authenticator)

        val failure = assertFailsWith<TasksApiException> { tasksApi.delete("list", "task") }

        // it tells the request had no effect for sure
        assertEquals(401, failure.errorResponse.error.code)
    }

    @Test
    fun `token is used once signed in even if a request was refused before`() = runBlocking<Unit> {
        val tasksApi = createTasksApi(TokenCache(), mock())
        assertFailsWith<TasksApiException> { tasksApi.delete("list", "task") }

        credentialsStorage.store(TokenCache("valid", "refresh"))

        tasksApi.delete("list", "task")
    }

    @Test
    fun `previous token isn't used anymore once signed out`() = runBlocking<Unit> {
        val tasksApi = createTasksApi(TokenCache("valid", "refresh"), mock())
        tasksApi.delete("list", "task")

        credentialsStorage.store(TokenCache())

        val failure = assertFailsWith<TasksApiException> { tasksApi.delete("list", "task") }
        assertEquals(401, failure.errorResponse.error.code)
    }

    @Test
    fun `token isn't refreshed when signed out`() = runBlocking<Unit> {
        val authenticator = mock<GoogleAuthenticator>()
        val tasksApi = createTasksApi(TokenCache(), authenticator)

        val failure = assertFailsWith<TasksApiException> { tasksApi.delete("list", "task") }

        assertEquals(401, failure.errorResponse.error.code)
        verifyBlocking(authenticator, never()) { getToken(any()) }
    }

    @Test
    fun `token refreshed while signing out isn't stored`() = runBlocking<Unit> {
        val authenticator = mock<GoogleAuthenticator> {
            onBlocking { getToken(any()) } doSuspendableAnswer {
                credentialsStorage.store(TokenCache())
                GoogleAuthenticator.OAuthToken(accessToken = "valid", expiresIn = 3600, scope = "", tokenType = GoogleAuthenticator.OAuthToken.TokenType.Bearer)
            }
        }
        val tasksApi = createTasksApi(TokenCache("expired", "refresh"), authenticator)

        assertFailsWith<TasksApiException> { tasksApi.delete("list", "task") }

        assertEquals(TokenCache(), tokenCache)
    }

    /** Fails the same way as real ones, with the response of a token request. */
    private suspend fun createFailingAuthenticator(status: HttpStatusCode, body: String): GoogleAuthenticator {
        val httpClient = HttpClient(MockEngine { respond(body, status) }) { expectSuccess = true }
        return mock {
            onBlocking { getToken(any()) } doSuspendableAnswer { httpClient.get("https://localhost/token").body() }
        }
    }

    /** @return `true` if user has to sign in again after a request. */
    private suspend fun isSignInExpiredAfterRequest(tasksApi: TasksApi): Boolean = coroutineScope {
        val isExpired = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(200.milliseconds) { signInExpiration.events.first() } == ACCOUNT_ID }
        assertFailsWith<TasksApiException> { tasksApi.delete("list", "task") }
        isExpired.await()
    }

    @Test
    fun `user has to sign in again when the refresh token is refused`() = runBlocking {
        val authenticator = createFailingAuthenticator(HttpStatusCode.BadRequest, """{"error": "invalid_grant"}""")
        val tasksApi = createTasksApi(TokenCache("expired", "revoked"), authenticator)

        assertTrue(isSignInExpiredAfterRequest(tasksApi))

        assertEquals(TokenCache(), tokenCache)
    }

    @Test
    fun `user stays signed in when token refresh fails for another reason`() = runBlocking {
        listOf(
            createFailingAuthenticator(HttpStatusCode.InternalServerError, ""),
            createFailingAuthenticator(HttpStatusCode.BadRequest, """{"error": "invalid_request"}"""),
            mock { onBlocking { getToken(any()) } doSuspendableAnswer { error("no network") } },
        ).forEach { authenticator ->
            val tasksApi = createTasksApi(TokenCache("expired", "refresh"), authenticator)

            assertFalse(isSignInExpiredAfterRequest(tasksApi))

            assertEquals(TokenCache("expired", "refresh"), tokenCache)
        }
    }
}
