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
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.TokenCache
import net.opatry.tasks.app.di.networkModule
import net.opatry.tasks.data.TasksAppDatabase
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.io.File
import java.io.IOException
import java.security.ProviderException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

/** With the HTTP client of the app. */
class GoogleAccountConnectorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val database = Room.inMemoryDatabaseBuilder<TasksAppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .build()
    private val userDao = database.getUserDao()
    private val credentialsStorage by lazy {
        AccountCredentialsStorage(
            PrivateFileSecretStore(File(folder.root, "credentials")),
            LegacyCredentialsFile(File(folder.root, "legacy.json").absolutePath),
            userDao,
            mock(),
        )
    }
    private val connector by lazy { GoogleAccountConnector(mock(), userDao, credentialsStorage, createHttpClientFactory()) }

    private var isNetworkAvailable = true

    /** Each token is the name of its account, unless it starts with `expired`. All responses can be cached. */
    private val engineFactory = object : HttpClientEngineFactory<HttpClientEngineConfig> {
        override fun create(block: HttpClientEngineConfig.() -> Unit): HttpClientEngine = MockEngine { request ->
            if (!isNetworkAvailable) throw IOException("no network")
            val account = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
            when {
                account == null || account.startsWith("expired") -> respond(
                    """{"error": {"code": 401, "message": "", "errors": [{"message": "", "domain": "global", "reason": "authError"}]}}""",
                    HttpStatusCode.Unauthorized,
                    headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                        HttpHeaders.WWWAuthenticate to listOf("Bearer realm=\"https://accounts.google.com/\""),
                    ),
                )

                else -> respond(
                    if ("lists" in request.url.encodedPath) {
                        """{"kind": "tasks#taskLists", "etag": "", "items": [
                            {"kind": "tasks#taskList", "id": "id", "etag": "", "title": "$account", "updated": "2027-01-01T00:00:00Z", "selfLink": ""}
                        ]}"""
                    } else {
                        """{"id": "$account", "name": "$account"}"""
                    },
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                        HttpHeaders.CacheControl to listOf("max-age=3600"),
                    ),
                )
            }
        }
    }

    private val authenticator = mock<GoogleAuthenticator> {
        onBlocking { getToken(GoogleAuthenticator.Grant.RefreshToken("refresh alice")) } doReturn
                GoogleAuthenticator.OAuthToken(accessToken = "alice", expiresIn = 3600, scope = "", tokenType = GoogleAuthenticator.OAuthToken.TokenType.Bearer)
    }

    private fun createHttpClientFactory(): GoogleHttpClientFactory = koinApplication {
        modules(
            networkModule,
            module {
                single<HttpClientEngineFactory<*>> { engineFactory }
                single<Logger> { mock() }
                single<NowProvider> { NowProvider(Clock.System::now) }
                single<GoogleAuthenticator> { authenticator }
                single { SignInExpiration() }
            },
        )
    }.koin.get()

    @AfterTest
    fun tearDown() {
        database.close()
    }

    private suspend fun signIn(name: String, accessToken: String = name): Long {
        credentialsStorage.unidentified.store(TokenCache(accessToken, "refresh $name"))
        assertTrue(connector.isIdentificationNeeded())
        assertTrue(connector.identifyAccount())
        assertFalse(connector.isIdentificationNeeded())
        return checkNotNull(userDao.getActiveUser()).id
    }

    private suspend fun taskListTitle(accountId: Long) = connector.getTaskListsApi(accountId).list().items.single().title

    @Test
    fun `requests are made on behalf of their own account`() = runBlocking {
        val aliceId = signIn("alice")
        val bobId = signIn("bob")
        assertNotEquals(aliceId, bobId)

        assertEquals("alice", taskListTitle(aliceId))
        assertEquals("bob", taskListTitle(bobId))
    }

    @Test
    fun `refreshed token goes to the account of the request even if it isn't the active one`() = runBlocking {
        val aliceId = signIn("alice")
        credentialsStorage.ofAccount(aliceId).store(TokenCache("expired alice", "refresh alice"))
        val bobId = signIn("bob")

        assertEquals("alice", taskListTitle(aliceId))

        assertEquals("alice", credentialsStorage.ofAccount(aliceId).load()?.accessToken)
        assertEquals("bob", credentialsStorage.ofAccount(bobId).load()?.accessToken)
    }

    @Test
    fun `account is identified later when there is no network`() = runBlocking {
        isNetworkAvailable = false
        credentialsStorage.unidentified.store(TokenCache("alice", "refresh alice"))

        assertFalse(connector.identifyAccount())
        assertTrue(connector.isIdentificationNeeded())
        assertEquals(null, userDao.getActiveUser())

        isNetworkAvailable = true
        assertTrue(connector.identifyAccount())
        val user = checkNotNull(userDao.getActiveUser())
        assertEquals("alice", user.remoteId)
        assertTrue(user.isSignedIn)
        assertTrue(connector.isConnected(user.id))
    }

    @Test
    fun `account is connected as long as it has credentials`() = runBlocking {
        assertFalse(connector.isConnected(userDao.addLocalUser()))
        val accountId = signIn("alice")
        assertTrue(connector.isConnected(accountId))

        credentialsStorage.ofAccount(accountId).store(TokenCache())

        assertFalse(connector.isConnected(accountId))
    }

    @Test
    fun `signing out forgets the credentials and the data of the account only`() = runBlocking {
        val aliceId = signIn("alice")
        val bobId = signIn("bob")
        taskListTitle(bobId)

        connector.signOut(bobId)

        assertFalse(connector.isConnected(bobId))
        assertEquals(null, userDao.getById(bobId))
        assertEquals(listOf(aliceId.toString()), File(folder.root, "credentials").list()?.toList())
        assertEquals(aliceId, userDao.getActiveUser()?.id)
        assertEquals("alice", taskListTitle(aliceId))
    }

    @Test
    fun `account is identified later when its token can't be stored yet`() = runBlocking {
        var canStore = true
        val fileStore = PrivateFileSecretStore(File(folder.root, "other credentials"))
        val storage = AccountCredentialsStorage(
            object : SecretStore by fileStore {
                override suspend fun write(name: String, secret: String) {
                    if (!canStore) throw ProviderException("Keystore operation failed")
                    fileStore.write(name, secret)
                }
            },
            LegacyCredentialsFile(File(folder.root, "legacy.json").absolutePath),
            userDao,
            mock(),
        )
        val connector = GoogleAccountConnector(mock(), userDao, storage, createHttpClientFactory())
        storage.unidentified.store(TokenCache("alice", "refresh alice"))

        canStore = false
        assertFalse(connector.identifyAccount())
        assertTrue(connector.isIdentificationNeeded())

        canStore = true
        assertTrue(connector.identifyAccount())
        assertEquals("alice", connector.getTaskListsApi(checkNotNull(userDao.getActiveUser()).id).list().items.single().title)
    }
}
