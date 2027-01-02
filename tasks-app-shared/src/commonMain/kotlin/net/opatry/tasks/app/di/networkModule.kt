/*
 * Copyright (c) 2025 Olivier Patry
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

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.CurlUserAgent
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.cache.HttpCache
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.encodedPath
import io.ktor.http.takeFrom
import io.ktor.serialization.kotlinx.json.DefaultJson
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import net.opatry.google.tasks.TasksApiHttpResponseValidator
import net.opatry.tasks.app.auth.GoogleHttpClientFactory
import net.opatry.tasks.app.auth.StoredTokenAuthProvider
import net.opatry.tasks.app.development.FakeRemoteErrors
import net.opatry.tasks.app.development.fakeRemoteErrorsPlugin
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import ro.cosminmihu.ktor.monitor.ContentLength
import ro.cosminmihu.ktor.monitor.KtorMonitorLogging
import kotlin.time.Duration.Companion.hours
import net.opatry.logging.Logger as TaskfolioLogger

val networkModule = module {
    // inert unless the developer asks for errors, from a screen of debug builds only
    singleOf(::FakeRemoteErrors)

    factory {
        GoogleHttpClientFactory { accountId, credentialsStorage ->
            HttpClient(get<HttpClientEngineFactory<*>>()) {
                // It appears Google Tasks require the user agent to contain the "gzip" string
                // to accept gzip encoding in combination of `Accept-Encoding: gzip`.
                // see https://developers.google.com/tasks/performance#gzip
                // When tried without, keeping original user agent, it works, so stick to standard.
                CurlUserAgent()
                install(ContentNegotiation) {
                    // Google adds new fields from time to time
                    json(Json(DefaultJson) { ignoreUnknownKeys = true })
                }
                expectSuccess = true
                HttpResponseValidator(TasksApiHttpResponseValidator("tasks.googleapis.com"))
                install(ContentEncoding) {
                    gzip()
                }
                install(Logging) {
                    level = LogLevel.INFO
                    logger = object : Logger {
                        val taskfolioLogger = get<TaskfolioLogger>()
                        override fun log(message: String) {
                            taskfolioLogger.logInfo(message)
                        }
                    }
                }
                install(KtorMonitorLogging) {
                    sanitizeHeader { header -> header == HttpHeaders.Authorization }
                    showNotification = true
                    retentionPeriod = 1.hours
                    maxContentLength = ContentLength.Default
                }
                install(HttpCache)
                install(fakeRemoteErrorsPlugin(get()))
                install(Auth) {
                    providers += StoredTokenAuthProvider(
                        accountId = accountId,
                        credentialsStorage = credentialsStorage,
                        nowProvider = get(),
                        logger = get(),
                        signInExpiration = get(),
                        getAuthenticator = { get() },
                    )
                }
                defaultRequest {
                    if (url.host.isEmpty()) {
                        val defaultUrl = URLBuilder().takeFrom("https://tasks.googleapis.com")
                        url.host = defaultUrl.host
                        url.port = defaultUrl.port
                        url.protocol = defaultUrl.protocol
                        if (!url.encodedPath.startsWith('/')) {
                            val basePath = defaultUrl.encodedPath
                            url.encodedPath = "$basePath/${url.encodedPath}"
                        }
                    }
                }
            }
        }
    }
}
