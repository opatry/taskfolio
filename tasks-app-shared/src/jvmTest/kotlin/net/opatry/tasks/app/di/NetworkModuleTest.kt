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

package net.opatry.tasks.app.di

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.google.tasks.HttpTasksApi
import net.opatry.google.tasks.TasksApi
import net.opatry.google.tasks.model.Task
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.auth.GoogleHttpClientFactory
import net.opatry.tasks.app.auth.SignInExpiration
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.mockito.kotlin.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

class NetworkModuleTest {
    /** Tasks API as set up in the app, always answering with [response]. */
    private fun createTasksApi(response: String): TasksApi {
        val engineFactory = object : HttpClientEngineFactory<HttpClientEngineConfig> {
            override fun create(block: HttpClientEngineConfig.() -> Unit): HttpClientEngine = MockEngine {
                respond(response, headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
            }
        }
        return koinApplication {
            allowOverride(true)
            modules(
                networkModule,
                module {
                    single<HttpClientEngineFactory<*>> { engineFactory }
                    single<Logger> { mock() }
                    single<NowProvider> { NowProvider(Clock.System::now) }
                    single<GoogleAuthenticator> { mock() }
                    single { SignInExpiration() }
                },
            )
        }.koin.get<GoogleHttpClientFactory>().create(accountId = 1, mock()).let(::HttpTasksApi)
    }

    @Test
    fun `fields added to tasks by Google are ignored`() = runBlocking {
        val tasksApi = createTasksApi(
            """
            {
              "kind": "tasks#tasks",
              "etag": "etag",
              "somethingNew": true,
              "items": [
                {
                  "kind": "tasks#task",
                  "id": "id1",
                  "etag": "etag1",
                  "title": "with a deadline",
                  "updated": "2026-12-31T10:00:00.000Z",
                  "position": "00000000000000000000",
                  "status": "needsAction",
                  "links": [],
                  "deadline": { "date": { "year": 2027, "month": 1, "day": 7 } }
                },
                {
                  "kind": "tasks#task",
                  "id": "id2",
                  "etag": "etag2",
                  "title": "without deadline",
                  "updated": "2026-12-31T10:00:00.000Z",
                  "position": "00000000000000000001",
                  "status": "needsAction",
                  "links": []
                }
              ]
            }
            """.trimIndent()
        )

        val tasks = tasksApi.list("list").items

        assertEquals(listOf("with a deadline", "without deadline"), tasks.map { it.title })
        assertEquals(listOf(Task.Deadline.Date(2027, 1, 7), null), tasks.map { it.deadline.date })
    }
}
