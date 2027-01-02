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

package net.opatry.google.auth

import io.ktor.client.plugins.ResponseException
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.server.application.ApplicationCall
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveParameters
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import io.ktor.server.cio.CIO as ServerEngineCIO

private const val CLIENT_SECRET = "the-client-secret"
private const val REFRESH_TOKEN = "the-refresh-token"
private const val AUTH_CODE = "the-auth-code"

class HttpGoogleAuthenticatorTest {
    /** Runs [test] with an authenticator whose token requests are handled by [respond]. */
    private fun runAuthenticatorTest(
        respond: suspend ApplicationCall.() -> Unit,
        test: suspend (GoogleAuthenticator) -> Unit,
    ) = runBlocking {
        val server = embeddedServer(ServerEngineCIO, port = 0, host = "127.0.0.1") {
            routing {
                post("/token") { call.respond() }
            }
        }
        server.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val config = HttpGoogleAuthenticator.ApplicationConfig(
                redirectUrl = "http://localhost:1234/auth",
                clientId = "the-client-id",
                clientSecret = CLIENT_SECRET,
                authUri = "http://127.0.0.1:$port/auth",
                tokenUri = "http://127.0.0.1:$port/token",
            )
            test(HttpGoogleAuthenticator(config))
        } finally {
            server.stop(gracePeriodMillis = 0, timeoutMillis = 500)
        }
    }

    private fun checkNoSecretInFailure(grant: GoogleAuthenticator.Grant) = runAuthenticatorTest(
        respond = { respondText("""{"error": "invalid_grant"}""", ContentType.Application.Json, HttpStatusCode.BadRequest) },
    ) { authenticator ->
        val failure = assertFailsWith<ResponseException> { authenticator.getToken(grant) }

        val log = failure.stackTraceToString()
        listOf(CLIENT_SECRET, REFRESH_TOKEN, AUTH_CODE).forEach { secret ->
            assertFalse(secret in log, "'$secret' is part of the error")
        }
    }

    @Test
    fun `failed token refresh doesn't expose secrets in its error`() =
        checkNoSecretInFailure(GoogleAuthenticator.Grant.RefreshToken(REFRESH_TOKEN))

    @Test
    fun `failed authorization code exchange doesn't expose secrets in its error`() =
        checkNoSecretInFailure(GoogleAuthenticator.Grant.AuthorizationCode(AUTH_CODE))

    @Test
    fun `token refresh sends its parameters in the request body`() {
        var requestUri: String? = null
        var requestParameters: Parameters? = null
        runAuthenticatorTest(
            respond = {
                requestUri = request.uri
                requestParameters = receiveParameters()
                respondText(
                    """{"access_token": "new-token", "expires_in": 3599, "scope": "tasks", "token_type": "Bearer"}""",
                    ContentType.Application.Json,
                )
            },
        ) { authenticator ->
            val token = authenticator.getToken(GoogleAuthenticator.Grant.RefreshToken(REFRESH_TOKEN))

            assertEquals("new-token", token.accessToken)
            assertEquals("/token", requestUri)
            assertEquals(
                mapOf(
                    "client_id" to "the-client-id",
                    "client_secret" to CLIENT_SECRET,
                    "grant_type" to "refresh_token",
                    "refresh_token" to REFRESH_TOKEN,
                ),
                requestParameters?.entries()?.associate { (name, values) -> name to values.single() },
            )
        }
    }

    @Test
    fun `fields added to tokens by Google are ignored`() = runAuthenticatorTest(
        respond = {
            respondText(
                """{"access_token": "token", "expires_in": 3599, "refresh_token_expires_in": 604799, "scope": "tasks", "token_type": "Bearer"}""",
                ContentType.Application.Json,
            )
        },
    ) { authenticator ->
        assertEquals("token", authenticator.getToken(GoogleAuthenticator.Grant.RefreshToken(REFRESH_TOKEN)).accessToken)
    }

    @Test
    fun `forcing the authorization lets the user choose the account and gives a refresh token`() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val config = HttpGoogleAuthenticator.ApplicationConfig(
            redirectUrl = "http://localhost:$port",
            clientId = "the-client-id",
            clientSecret = CLIENT_SECRET,
            authUri = "https://auth",
            tokenUri = "https://token",
        )
        val requestedUrl = CompletableDeferred<Url>()
        val authorization = launch(Dispatchers.IO) {
            HttpGoogleAuthenticator(config).authorize(listOf(GoogleAuthenticator.Scope.Email), force = true) {
                requestedUrl.complete(Url(it as String))
            }
        }

        val parameters = requestedUrl.await().parameters
        authorization.cancelAndJoin()

        assertEquals("select_account consent", parameters["prompt"])
        assertEquals("offline", parameters["access_type"])
    }
}
