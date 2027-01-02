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

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.auth.AuthProvider
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.headers
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.auth.AuthScheme
import io.ktor.http.auth.HttpAuthHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.CredentialsStorage
import net.opatry.tasks.NowProvider
import net.opatry.tasks.TokenCache
import kotlin.time.Duration.Companion.seconds

private fun TokenCache.asAuthorization(): String? = accessToken?.takeIf(String::isNotEmpty)?.let { "${AuthScheme.Bearer} $it" }

/** The refresh token is expired or revoked, unlike other failures (no network, server error…), trying again is useless. */
private suspend fun Exception.isGrantRefused(): Boolean =
    this is ClientRequestException && response.status == HttpStatusCode.BadRequest && "invalid_grant" in response.bodyAsText()

/**
 * Authenticates requests of an account with its token being stored, refreshing it when needed.
 *
 * Contrary to Ktor bearer provider, the token isn't kept in memory: signing out or in again applies to
 * the very next request.
 * It's cleared once Google refuses to refresh it.
 *
 * @param accountId local id of the user, `null` when it's still unknown.
 */
class StoredTokenAuthProvider(
    private val accountId: Long?,
    private val credentialsStorage: CredentialsStorage,
    private val nowProvider: NowProvider,
    private val logger: Logger,
    private val signInExpiration: SignInExpiration,
    private val getAuthenticator: () -> GoogleAuthenticator,
) : AuthProvider {
    private val refreshMutex = Mutex()

    @Deprecated("Please use sendWithoutRequest function instead", level = DeprecationLevel.ERROR)
    override val sendWithoutRequest: Boolean
        get() = true

    override fun sendWithoutRequest(request: HttpRequestBuilder): Boolean = true

    override fun isApplicable(auth: HttpAuthHeader): Boolean = auth.authScheme == AuthScheme.Bearer

    override suspend fun addRequestHeaders(request: HttpRequestBuilder, authHeader: HttpAuthHeader?) {
        val authorization = credentialsStorage.load()?.asAuthorization()
        request.headers {
            remove(HttpHeaders.Authorization)
            if (authorization != null) {
                append(HttpHeaders.Authorization, authorization)
            }
        }
    }

    /** @return `false` if there is no new token, the request then fails with [response], meaning it had no effect. */
    override suspend fun refreshToken(response: HttpResponse): Boolean = refreshMutex.withLock {
        val credentials = credentialsStorage.load() ?: return false
        // there is none when signed out
        val refreshToken = credentials.refreshToken?.takeIf(String::isNotEmpty) ?: return false
        if (credentials.asAuthorization() != response.request.headers[HttpHeaders.Authorization]) {
            // already refreshed by another request
            return true
        }

        val t0 = nowProvider.now()
        val token = try {
            getAuthenticator().getToken(GoogleAuthenticator.Grant.RefreshToken(refreshToken))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.logError("Can't refresh token", e)
            if (e.isGrantRefused() && credentialsStorage.load() == credentials) {
                credentialsStorage.store(TokenCache())
                signInExpiration.notifyExpired(accountId)
            }
            return false
        }
        if (credentialsStorage.load() != credentials) {
            // signed out in the meantime
            return false
        }
        credentialsStorage.store(
            TokenCache(
                accessToken = token.accessToken,
                // there might be no new one, reuse previous one in such a case
                refreshToken = token.refreshToken ?: refreshToken,
                expirationTimeMillis = (t0 + token.expiresIn.seconds).toEpochMilliseconds(),
            )
        )
        true
    }
}
