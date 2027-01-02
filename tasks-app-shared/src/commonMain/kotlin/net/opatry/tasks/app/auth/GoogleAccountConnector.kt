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

package net.opatry.tasks.app.auth

import io.ktor.client.HttpClient
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.updateAndGet
import net.opatry.google.profile.HttpUserInfoApi
import net.opatry.google.profile.model.UserInfo
import net.opatry.google.tasks.HttpTaskListsApi
import net.opatry.google.tasks.HttpTasksApi
import net.opatry.google.tasks.TaskListsApi
import net.opatry.google.tasks.TasksApi
import net.opatry.logging.Logger
import net.opatry.tasks.CredentialsStorage
import net.opatry.tasks.TokenCache
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.UserDao
import net.opatry.tasks.data.entity.UserEntity

private fun UserInfo.asUserEntity() = UserEntity(
    remoteId = id,
    name = name,
    email = email,
    avatarUrl = picture,
    isSignedIn = true,
)

/** Creates a client to request Google APIs on behalf of an account. */
fun interface GoogleHttpClientFactory {
    /** @param accountId local id of the user, `null` when it's still unknown. */
    fun create(accountId: Long?, credentialsStorage: CredentialsStorage): HttpClient
}

/** Each account has its own client: requests are the same for all of them, their cached responses must not be mixed up. */
class GoogleAccountConnector(
    private val logger: Logger,
    private val userDao: UserDao,
    private val credentialsStorage: AccountCredentialsStorage,
    private val httpClientFactory: GoogleHttpClientFactory,
) : AccountConnector {
    private val httpClients = MutableStateFlow(emptyMap<Long, Lazy<HttpClient>>())

    private fun getHttpClient(accountId: Long): HttpClient = httpClients.updateAndGet { httpClients ->
        if (accountId in httpClients) {
            httpClients
        } else {
            httpClients + (accountId to lazy { httpClientFactory.create(accountId, credentialsStorage.ofAccount(accountId)) })
        }
    }.getValue(accountId).value

    override fun getTaskListsApi(accountId: Long): TaskListsApi = HttpTaskListsApi(getHttpClient(accountId))

    override fun getTasksApi(accountId: Long): TasksApi = HttpTasksApi(getHttpClient(accountId))

    override suspend fun isConnected(accountId: Long): Boolean = credentialsStorage.ofAccount(accountId).hasCredentials()

    override suspend fun isIdentificationNeeded(): Boolean = credentialsStorage.unidentified.hasCredentials()

    private suspend fun CredentialsStorage.hasCredentials() = load()?.isEmpty == false

    override suspend fun identifyAccount(): Boolean {
        val userInfo = fetchUserInfo() ?: return false
        val accountId = userDao.setSignedInUser(userInfo.asUserEntity())
        return try {
            credentialsStorage.assignUnidentifiedTo(accountId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // tried again at next identification
            logger.logError("Can't store the credentials of the account", e)
            false
        }
    }

    override suspend fun signOut(accountId: Long) {
        // first, for the account to never be used again even if interrupted
        credentialsStorage.ofAccount(accountId).store(TokenCache())
        // responses are cached by the client
        httpClients.getAndUpdate { it - accountId }[accountId]
            ?.takeIf(Lazy<HttpClient>::isInitialized)
            ?.value
            ?.close()
        userDao.removeAccount(accountId)
    }

    private suspend fun fetchUserInfo(): UserInfo? = try {
        // not kept, the next one to identify might be another account
        httpClientFactory.create(accountId = null, credentialsStorage.unidentified).use { httpClient ->
            HttpUserInfoApi(httpClient).getUserInfo()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: ResponseException) {
        // don't assume we can read response accurately (see https://github.com/opatry/taskfolio/issues/262)
        // API is poorly documented and 401 & 400 do not return the same data for sure
        logger.logError("Web Service error while fetching user info", e)
        null
    } catch (e: Exception) {
        // most likely no network
        logger.logError("Error while fetching user info", e)
        null
    }
}
