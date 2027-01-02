/*
 * Copyright (c) 2024 Olivier Patry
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

package net.opatry.tasks

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable


@Serializable
data class TokenCache(

    @SerialName("access_token")
    val accessToken: String? = null,

    @SerialName("refresh_token")
    val refreshToken: String? = null,

    @SerialName("expiration_time_millis")
    val expirationTimeMillis: Long = 0,
)


/** Credentials of the account in use. */
interface CredentialsStorage {
    suspend fun load(): TokenCache?

    /** Removes what is stored when [tokenCache] is empty. */
    suspend fun store(tokenCache: TokenCache)

    /** Stores credentials of an account which isn't identified yet, they are used until [assignTo] tells whose they are. */
    suspend fun storeForNewSignIn(tokenCache: TokenCache) = store(tokenCache)

    /** Tells that credentials given to [storeForNewSignIn] are the ones of a user, identified by its local id. */
    suspend fun assignTo(userId: Long) = Unit
}
