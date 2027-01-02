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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import net.opatry.logging.Logger
import net.opatry.tasks.CredentialsStorage
import net.opatry.tasks.TokenCache
import net.opatry.tasks.data.UserDao

private const val UNIDENTIFIED_ACCOUNT = "unidentified"

internal val TokenCache.isEmpty: Boolean
    get() = accessToken.isNullOrEmpty() && refreshToken.isNullOrEmpty()

/** Stores credentials of each account on their own. */
class AccountCredentialsStorage(
    private val secretStore: SecretStore,
    private val legacyFile: LegacyCredentialsFile,
    private val userDao: UserDao,
    private val logger: Logger,
) {
    private val mutex = Mutex()
    private var isLegacyFileHandled = false

    /** Credentials of the latest sign in, until [assignUnidentifiedTo] tells whose they are. */
    val unidentified: CredentialsStorage = SingleAccountStorage(UNIDENTIFIED_ACCOUNT)

    /** @param userId local id of the user. */
    fun ofAccount(userId: Long): CredentialsStorage = SingleAccountStorage(userId.toString())

    /** Gives [unidentified] credentials to a user, in place of previous ones if any. */
    suspend fun assignUnidentifiedTo(userId: Long) = withStore {
        val tokenCache = read(UNIDENTIFIED_ACCOUNT)
        if (tokenCache != null) {
            write(userId.toString(), tokenCache)
            secretStore.delete(UNIDENTIFIED_ACCOUNT)
        }
    }

    private inner class SingleAccountStorage(private val account: String) : CredentialsStorage {
        override suspend fun load(): TokenCache? = withStore { read(account) }

        override suspend fun store(tokenCache: TokenCache) = withStore {
            if (tokenCache.isEmpty) {
                secretStore.delete(account)
                // in case it couldn't be moved
                legacyFile.delete()
            } else {
                write(account, tokenCache)
            }
        }
    }

    private suspend fun <T> withStore(block: suspend () -> T): T = mutex.withLock {
        if (!isLegacyFileHandled) {
            try {
                moveLegacyFile()
                isLegacyFileHandled = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // tried again next time
                logger.logError("Can't move legacy credentials", e)
            }
        }
        block()
    }

    /** Can be interrupted at any time, the legacy file is only deleted once its content is stored elsewhere. */
    private suspend fun moveLegacyFile() {
        val tokenCache = legacyFile.read()?.let(::decode)
        if (tokenCache != null && !tokenCache.isEmpty) {
            val account = getSignedInAccount() ?: UNIDENTIFIED_ACCOUNT
            // otherwise user signed in again after a failed move
            if (read(account) == null && read(UNIDENTIFIED_ACCOUNT) == null) {
                write(account, tokenCache)
            }
        }
        legacyFile.delete()
    }

    private suspend fun getSignedInAccount(): String? =
        userDao.getCurrentUser()?.takeIf { it.isSignedIn }?.id?.toString()

    private suspend fun read(account: String): TokenCache? = secretStore.read(account)?.let(::decode)

    private suspend fun write(account: String, tokenCache: TokenCache) =
        secretStore.write(account, Json.encodeToString(tokenCache))

    private fun decode(json: String): TokenCache? = try {
        Json.decodeFromString<TokenCache>(json)
    } catch (_: SerializationException) {
        // the error contains the tokens
        logger.logError("Can't read stored credentials")
        null
    }
}
