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

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.runBlocking
import net.opatry.tasks.TokenCache
import net.opatry.tasks.data.TasksAppDatabase
import net.opatry.tasks.data.entity.UserEntity
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val TokenA = TokenCache("accessA", "refreshA", 1)
private val TokenB = TokenCache("accessB", "refreshB", 2)
private const val LEGACY_TOKEN_A = """{"access_token": "accessA", "refresh_token": "refreshA", "expiration_time_millis": 1}"""

class AccountCredentialsStorageTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val database = Room.inMemoryDatabaseBuilder<TasksAppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .build()
    private val userDao = database.getUserDao()

    private val directory by lazy { File(folder.root, "credentials") }
    private val secretStore by lazy { PrivateFileSecretStore(directory) }
    private val legacyFile by lazy { File(folder.root, "legacy.json") }

    @AfterTest
    fun tearDown() {
        database.close()
    }

    /** As when the app starts. */
    private fun createStorage(secretStore: SecretStore = this.secretStore) =
        AccountCredentialsStorage(secretStore, LegacyCredentialsFile(legacyFile.absolutePath), userDao, mock())

    private suspend fun signInUser(remoteId: String): Long =
        userDao.setSignedInUser(UserEntity(remoteId = remoteId, name = remoteId))

    private suspend fun AccountCredentialsStorage.signIn(remoteId: String, tokenCache: TokenCache): Long {
        unidentified.store(tokenCache)
        return signInUser(remoteId).also { assignUnidentifiedTo(it) }
    }

    private suspend fun AccountCredentialsStorage.load(remoteId: String): TokenCache? =
        ofAccount(checkNotNull(userDao.getByRemoteId(remoteId)).id).load()

    @Test
    fun `there are no credentials before signing in`() = runBlocking {
        val userId = signInUser("a")

        assertNull(createStorage().unidentified.load())
        assertNull(createStorage().ofAccount(userId).load())
    }

    @Test
    fun `credentials are kept after a restart`() = runBlocking {
        createStorage().signIn("a", TokenA)

        assertEquals(TokenA, createStorage().load("a"))
        assertNull(createStorage().unidentified.load())
    }

    @Test
    fun `credentials of a new sign in aren't the ones of the signed in account until it's identified`() = runBlocking {
        createStorage().signIn("a", TokenA)

        createStorage().unidentified.store(TokenB)

        assertEquals(TokenA, createStorage().load("a"))
        assertEquals(TokenB, createStorage().unidentified.load())
    }

    @Test
    fun `each account keeps its own credentials`() = runBlocking {
        val storage = createStorage()
        storage.signIn("a", TokenA)
        storage.signIn("b", TokenB)

        assertEquals(TokenA, storage.load("a"))
        assertEquals(TokenB, storage.load("b"))
    }

    @Test
    fun `signing out leaves other accounts alone`() = runBlocking {
        val storage = createStorage()
        val userId = storage.signIn("a", TokenA)
        storage.signIn("b", TokenB)

        storage.ofAccount(userId).store(TokenCache())

        assertNull(storage.load("a"))
        assertEquals(TokenB, storage.load("b"))
        assertEquals(1, directory.listFiles().orEmpty().size)
    }

    @Test
    fun `legacy credentials go to the signed in account`() = runBlocking {
        legacyFile.writeText(LEGACY_TOKEN_A)
        val userId = signInUser("a")

        assertEquals(TokenA, createStorage().load("a"))

        assertFalse(legacyFile.exists())
        assertTrue(File(directory, userId.toString()).isFile)
    }

    @Test
    fun `legacy credentials are still used when their account is unknown`() = runBlocking {
        legacyFile.writeText(LEGACY_TOKEN_A)

        assertEquals(TokenA, createStorage().unidentified.load())

        assertFalse(legacyFile.exists())
        assertEquals(TokenA, createStorage().unidentified.load())
    }

    @Test
    fun `legacy file of a signed out user is removed`() = runBlocking {
        legacyFile.writeText("""{}""")

        assertNull(createStorage().unidentified.load())

        assertFalse(legacyFile.exists())
    }

    @Test
    fun `unreadable legacy file is removed`() = runBlocking {
        legacyFile.writeText("""{"access_token": "acc""")

        assertNull(createStorage().unidentified.load())

        assertFalse(legacyFile.exists())
    }

    private inner class FailingSecretStore : SecretStore by secretStore {
        override suspend fun write(name: String, secret: String) = throw IOException("disk full")
    }

    @Test
    fun `legacy credentials are kept until they can be moved`() = runBlocking {
        legacyFile.writeText(LEGACY_TOKEN_A)
        signInUser("a")

        assertNull(createStorage(FailingSecretStore()).load("a"))
        assertTrue(legacyFile.exists())

        assertEquals(TokenA, createStorage().load("a"))
        assertFalse(legacyFile.exists())
    }

    @Test
    fun `interrupted move of legacy credentials doesn't replace newer ones`() = runBlocking {
        createStorage().signIn("a", TokenB)
        legacyFile.writeText(LEGACY_TOKEN_A)

        assertEquals(TokenB, createStorage().load("a"))
        assertFalse(legacyFile.exists())
    }

    @Test
    fun `signing out removes legacy credentials which couldn't be moved`() = runBlocking {
        legacyFile.writeText(LEGACY_TOKEN_A)

        createStorage(FailingSecretStore()).unidentified.store(TokenCache())

        assertNull(createStorage().unidentified.load())
    }
}
