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

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.util.network.UnresolvedAddressException
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import net.opatry.google.tasks.TasksApiException
import net.opatry.google.tasks.model.ErrorResponse
import kotlin.time.Duration.Companion.seconds

private fun apiError(code: Int, message: String, reason: String? = null) = TasksApiException(
    ErrorResponse(
        ErrorResponse.Error(
            code = code,
            message = message,
            errors = listOfNotNull(reason?.let { ErrorResponse.Error.ErrorDetail(message, "global", it) }),
        )
    )
)

/** Makes requests fail the way the app would see it, without sending them. */
fun fakeRemoteErrorsPlugin(errors: FakeRemoteErrors) = createClientPlugin("FakeRemoteErrors") {
    on(Send) { request ->
        val state = errors.state.value
        val error = state.error
        if (error != null && TasksEndpoint.of(request.method, request.url.build().encodedPath) in state.endpoints) {
            when (error) {
                FakeRemoteError.Offline -> throw UnresolvedAddressException()
                FakeRemoteError.Timeout -> throw IOException("Fake timeout")
                FakeRemoteError.Unauthorized -> throw apiError(401, "Fake unauthorized")
                FakeRemoteError.RateLimit -> throw apiError(403, "Fake rate limit", "rateLimitExceeded")
                FakeRemoteError.NotFound -> throw apiError(404, "Fake not found")
                FakeRemoteError.ServerError -> throw apiError(500, "Fake server error")
                FakeRemoteError.Unavailable -> throw apiError(503, "Fake unavailable")
                FakeRemoteError.Slow -> delay(5.seconds)
            }
        }
        proceed(request)
    }
}
