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

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.GZipEncoder
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.toByteArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.tasks.app.di.authModule
import net.opatry.tasks.app.di.dataModule
import net.opatry.tasks.app.di.loggingModule
import net.opatry.tasks.app.di.networkModule
import net.opatry.tasks.app.di.platformModule
import net.opatry.tasks.app.di.tasksAppModule
import net.opatry.tasks.app.di.utilModule
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.data.TasksAppDatabase
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val VALID_TOKEN = "valid"

/** With all the modules of the desktop app, only Google is replaced. See [#34](https://github.com/opatry/taskfolio/issues/34). */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstSignInTest {
    @get:Rule
    val home = TemporaryFolder()

    private lateinit var previousHome: String
    private val runningApps = mutableListOf<App>()

    private val refusedRequests = CopyOnWriteArrayList<String>()
    private val remoteTaskLists = CopyOnWriteArrayList(listOf("Remote list"))
    private val remoteTasks = CopyOnWriteArrayList<String>()

    private fun taskListJson(title: String) =
        """{"kind": "tasks#taskList", "id": "id of $title", "etag": "", "title": "$title", "updated": "2027-01-01T00:00:00Z", "selfLink": ""}"""

    private fun taskJson(title: String) =
        """{"kind": "tasks#task", "id": "id of $title", "etag": "", "title": "$title", "updated": "2027-01-01T00:00:00Z", "selfLink": "", "position": "00000000000000000000", "status": "needsAction"}"""

    private val google = object : HttpClientEngineFactory<HttpClientEngineConfig> {
        override fun create(block: HttpClientEngineConfig.() -> Unit): HttpClientEngine = MockEngine { request ->
            val path = request.url.encodedPath
            val isCreation = request.method == HttpMethod.Post
            suspend fun createdTitle(): String {
                val bytes = request.body.toByteArray()
                val isCompressed = bytes.size > 1 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
                val json = if (isCompressed) GZipEncoder.decode(ByteReadChannel(bytes)).toByteArray() else bytes
                return Json.parseToJsonElement(json.decodeToString()).jsonObject.getValue("title").jsonPrimitive.content
            }

            val isAuthorized = request.headers[HttpHeaders.Authorization] == "Bearer $VALID_TOKEN"
            if (!isAuthorized) refusedRequests += "${request.method.value} $path"
            respond(
                content = when {
                    !isAuthorized -> """{"error": {"code": 401, "message": "", "errors": [{"message": "", "domain": "global", "reason": "authError"}]}}"""
                    path.endsWith("/userinfo") -> """{"id": "alice", "name": "Alice", "picture": "https://localhost/alice.png"}"""
                    path.endsWith("/lists") && isCreation -> taskListJson(createdTitle().also(remoteTaskLists::add))
                    path.endsWith("/lists") -> """{"kind": "tasks#taskLists", "etag": "", "items": [${remoteTaskLists.joinToString(transform = ::taskListJson)}]}"""
                    path.endsWith("/tasks") && isCreation -> taskJson(createdTitle().also(remoteTasks::add))
                    path.endsWith("/tasks") && "Local" in path -> """{"kind": "tasks#tasks", "etag": "", "items": [${remoteTasks.joinToString(transform = ::taskJson)}]}"""
                    path.endsWith("/tasks") -> """{"kind": "tasks#tasks", "etag": "", "items": []}"""
                    else -> taskListJson("Remote list")
                },
                status = if (isAuthorized) HttpStatusCode.OK else HttpStatusCode.Unauthorized,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    HttpHeaders.WWWAuthenticate to listOf("Bearer realm=\"https://accounts.google.com/\""),
                ),
            )
        }
    }

    private val authenticator = object : GoogleAuthenticator {
        override suspend fun authorize(scopes: List<GoogleAuthenticator.Scope>, force: Boolean, requestUserAuthorization: (data: Any) -> Unit) = "code"

        override suspend fun getToken(grant: GoogleAuthenticator.Grant) =
            if (grant == GoogleAuthenticator.Grant.RefreshToken("refresh")) token else error("invalid grant")
    }

    private val token = GoogleAuthenticator.OAuthToken(
        accessToken = VALID_TOKEN,
        expiresIn = 3600,
        refreshToken = "refresh",
        scope = "",
        tokenType = GoogleAuthenticator.OAuthToken.TokenType.Bearer,
    )

    private inner class App {
        private val application = koinApplication {
            modules(
                utilModule,
                loggingModule,
                platformModule("desktop"),
                dataModule,
                authModule("unused"),
                networkModule,
                tasksAppModule,
                module {
                    single<HttpClientEngineFactory<*>> { google }
                    single<GoogleAuthenticator> { authenticator }
                },
            )
        }
        val userViewModel: UserViewModel = application.koin.get()
        val taskListsViewModel: TaskListsViewModel = application.koin.get()

        suspend fun taskListTitles() = taskListsViewModel.taskLists.first().map { it.title }.toSet()

        /** Same as the UI, which only refreshes once signed in. */
        suspend fun signIn() {
            userViewModel.signIn(token)
            waitUntil { userViewModel.state.value is UserState.SignedIn }
            taskListsViewModel.enableAutoRefresh(userViewModel.state.value is UserState.SignedIn)
        }

        suspend fun skipOnboarding() {
            userViewModel.refreshUserState()
            waitUntil { userViewModel.state.value != null }
            assertEquals(UserState.Newcomer, userViewModel.state.value)
            userViewModel.skipSignIn()
            waitUntil { userViewModel.state.value == UserState.Unsigned }
        }

        init {
            runningApps += this
        }

        fun close() {
            runningApps -= this
            taskListsViewModel.enableAutoRefresh(false)
            application.koin.get<TasksAppDatabase>().close()
            application.close()
        }
    }

    private suspend fun waitUntil(timeout: Duration = 5.seconds, condition: suspend () -> Boolean): Boolean = withTimeoutOrNull(timeout) {
        while (!condition()) delay(20.milliseconds)
        true
    } ?: false

    @BeforeTest
    fun setUp() {
        previousHome = System.getProperty("user.home")
        System.setProperty("user.home", home.root.absolutePath)
        listOf(".taskfolio", ".taskfolio_dev").forEach { home.newFolder(it) }
        Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    }

    @AfterTest
    fun tearDown() {
        // modules keep their instances until closed
        runningApps.toList().forEach(App::close)
        Dispatchers.resetMain()
        System.setProperty("user.home", previousHome)
    }

    private suspend fun assertSignedInWithRemoteData(app: App) {
        assertEquals(UserState.SignedIn("Alice", null, "https://localhost/alice.png"), app.userViewModel.state.value)
        waitUntil { "Remote list" in app.taskListTitles() && remoteTasks.isNotEmpty() }
        assertEquals(setOf("Remote list", "Local list"), app.taskListTitles())
        assertEquals(listOf("Remote list", "Local list"), remoteTaskLists)
        assertEquals(listOf("Local task"), remoteTasks)
    }

    private suspend fun App.createTaskListAndTask() {
        taskListsViewModel.createTaskList("Local list")
        assertTrue(waitUntil { taskListsViewModel.taskLists.first().isNotEmpty() })
        taskListsViewModel.createTask(taskListsViewModel.taskLists.first().single().id, "Local task")
        assertTrue(waitUntil { taskListsViewModel.taskLists.first().single().allRemainingTasks.isNotEmpty() })
        // requests are sent in background if any
        waitUntil(timeout = 1.seconds) { refusedRequests.isNotEmpty() }
    }

    @Test
    fun `user is signed in the first time even if tasks were created without account`() = runBlocking {
        val app = App()
        app.skipOnboarding()
        app.createTaskListAndTask()

        app.signIn()

        assertSignedInWithRemoteData(app)
    }

    @Test
    fun `user is signed in from the onboarding`() = runBlocking {
        val app = App()
        app.signIn()
        assertTrue(app.userViewModel.state.value is UserState.SignedIn)
        assertTrue(waitUntil { "Remote list" in app.taskListTitles() })
    }
}
