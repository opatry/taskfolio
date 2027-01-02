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

package net.opatry.tasks.app.development

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import net.opatry.google.tasks.TasksApiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FakeRemoteErrorsPluginTest {
    private var sentRequests = 0
    private val errors = FakeRemoteErrors()
    private val client = HttpClient(MockEngine { sentRequests++; respond("") }) {
        install(fakeRemoteErrorsPlugin(errors))
    }

    @Test
    fun `nothing is faked by default`() = runBlocking {
        client.get("https://tasks.googleapis.com/tasks/v1/users/@me/lists")

        assertEquals(1, sentRequests)
    }

    @Test
    fun `only the selected operations fail, without being sent`() = runBlocking {
        errors.toggle(FakeRemoteError.ServerError)
        errors.setEndpoints(TasksEndpoint.entries - TasksEndpoint.MoveTask, isFailing = false)

        val failure = assertFailsWith<TasksApiException> {
            client.post("https://tasks.googleapis.com/tasks/v1/lists/list/tasks/task/move")
        }
        client.delete("https://tasks.googleapis.com/tasks/v1/lists/list/tasks/task")

        assertEquals(500, failure.errorResponse.error.code)
        assertEquals(1, sentRequests)
    }

    @Test
    fun `picking the faked error again stops faking it`() {
        errors.toggle(FakeRemoteError.Offline)
        errors.toggle(FakeRemoteError.Offline)

        assertEquals(null, errors.state.value.error)
    }

    @Test
    fun `operations are told apart by their request`() {
        val requests = listOf(
            HttpMethod.Get to "/tasks/v1/users/@me/lists",
            HttpMethod.Get to "/tasks/v1/users/@me/lists/list",
            HttpMethod.Get to "/tasks/v1/lists/list/tasks",
            HttpMethod.Post to "/tasks/v1/lists/list/tasks",
            HttpMethod.Patch to "/tasks/v1/lists/list/tasks/task",
            HttpMethod.Get to "/oauth2/v2/userinfo",
        )

        assertEquals(
            listOf(
                TasksEndpoint.ListTaskLists,
                TasksEndpoint.GetTaskList,
                TasksEndpoint.ListTasks,
                TasksEndpoint.InsertTask,
                TasksEndpoint.UpdateTask,
                null,
            ),
            requests.map { (method, path) -> TasksEndpoint.of(method, path) },
        )
    }
}
