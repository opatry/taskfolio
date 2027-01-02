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

import io.ktor.http.HttpMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class FakeRemoteError(val label: String) {
    Offline("Offline"),
    Timeout("Timeout"),
    Unauthorized("401 Unauthorized"),
    RateLimit("403 Rate limit"),
    NotFound("404 Not found"),
    ServerError("500 Server error"),
    Unavailable("503 Unavailable"),
    Slow("Slow (5 s)"),
}

enum class TasksEndpointFamily(val label: String) {
    TaskLists("Task lists"),
    Tasks("Tasks"),
}

/** The operations of the Google Tasks API the app calls. */
enum class TasksEndpoint(val family: TasksEndpointFamily, val label: String) {
    ListTaskLists(TasksEndpointFamily.TaskLists, "list"),
    GetTaskList(TasksEndpointFamily.TaskLists, "get"),
    InsertTaskList(TasksEndpointFamily.TaskLists, "insert"),
    UpdateTaskList(TasksEndpointFamily.TaskLists, "update"),
    DeleteTaskList(TasksEndpointFamily.TaskLists, "delete"),
    ListTasks(TasksEndpointFamily.Tasks, "list"),
    GetTask(TasksEndpointFamily.Tasks, "get"),
    InsertTask(TasksEndpointFamily.Tasks, "insert"),
    UpdateTask(TasksEndpointFamily.Tasks, "update"),
    DeleteTask(TasksEndpointFamily.Tasks, "delete"),
    MoveTask(TasksEndpointFamily.Tasks, "move"),
    ;

    companion object {
        /** @return The operation a request is about, `null` if it isn't one of Google Tasks. */
        fun of(method: HttpMethod, path: String): TasksEndpoint? {
            val segments = path.substringAfter("tasks/v1/", "").split('/').filter(String::isNotEmpty)
            val isTaskList = segments.take(3) == listOf("users", "@me", "lists") && segments.size <= 4
            val isTask = segments.firstOrNull() == "lists" && segments.getOrNull(2) == "tasks"
            return when {
                isTaskList -> when (method) {
                    HttpMethod.Get -> if (segments.size == 3) ListTaskLists else GetTaskList
                    HttpMethod.Post -> InsertTaskList
                    HttpMethod.Put, HttpMethod.Patch -> UpdateTaskList
                    HttpMethod.Delete -> DeleteTaskList
                    else -> null
                }

                isTask -> when (method) {
                    HttpMethod.Get -> if (segments.size == 3) ListTasks else GetTask
                    HttpMethod.Post -> if (segments.lastOrNull() == "move") MoveTask else InsertTask
                    HttpMethod.Put, HttpMethod.Patch -> UpdateTask
                    HttpMethod.Delete -> DeleteTask
                    else -> null
                }

                else -> null
            }
        }
    }
}

/**
 * The errors the developer asked to fake, none by default. Kept in memory only, so that they don't survive a restart.
 *
 * @property error the error answered, `null` when nothing is faked.
 * @property endpoints the operations which fail.
 * @property isBannerDismissed whether the warning was closed since the last change.
 */
data class FakeRemoteErrorsState(
    val error: FakeRemoteError? = null,
    val endpoints: Set<TasksEndpoint> = TasksEndpoint.entries.toSet(),
    val isBannerDismissed: Boolean = false,
)

class FakeRemoteErrors {
    private val _state = MutableStateFlow(FakeRemoteErrorsState())
    val state = _state.asStateFlow()

    /** Fakes [error], or stops if it's already the one faked. */
    fun toggle(error: FakeRemoteError) {
        _state.update { it.copy(error = error.takeUnless { _ -> it.error == error }, isBannerDismissed = false) }
    }

    fun setEndpoints(endpoints: Collection<TasksEndpoint>, isFailing: Boolean) {
        _state.update {
            val updated = if (isFailing) it.endpoints + endpoints else it.endpoints - endpoints.toSet()
            it.copy(endpoints = updated, isBannerDismissed = false)
        }
    }

    fun dismissBanner() {
        _state.update { it.copy(isBannerDismissed = true) }
    }
}
