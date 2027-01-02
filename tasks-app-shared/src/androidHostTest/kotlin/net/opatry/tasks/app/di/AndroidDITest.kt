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

import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.development.FakeRemoteErrors
import net.opatry.tasks.app.development.DevDataGenerator
import android.content.Context
import com.google.android.play.core.review.ReviewManager
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import kotlin.test.Test
import kotlin.time.Duration
import net.opatry.logging.Logger
import net.opatry.logging.PrintLogger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.auth.AccountCredentialsStorage
import net.opatry.tasks.app.auth.GoogleAccountConnector
import net.opatry.tasks.app.auth.GoogleHttpClientFactory
import net.opatry.tasks.app.auth.LegacyCredentialsFile
import net.opatry.tasks.app.auth.SecretStore
import net.opatry.tasks.app.presentation.AppLanguageRepository
import net.opatry.tasks.app.presentation.CreditsSource
import net.opatry.tasks.app.presentation.CreditsViewModel
import net.opatry.tasks.app.presentation.LanguageViewModel
import net.opatry.tasks.app.presentation.ReviewViewModel
import net.opatry.tasks.app.presentation.TaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeModeStorage
import net.opatry.tasks.app.presentation.ThemeViewModel
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.review.PlayReviews
import net.opatry.tasks.data.PendingChangeDao
import net.opatry.tasks.data.PendingChangeRecorder
import net.opatry.tasks.data.TaskDao
import net.opatry.tasks.data.TaskListDao
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.TaskSynchronizer
import net.opatry.tasks.data.TransactionRunner
import net.opatry.tasks.data.UserDao
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.test.verify.definition
import org.koin.test.verify.injectedParameters
import org.koin.test.verify.verify

@OptIn(KoinExperimentalAPI::class)
class AndroidDITest {
    @Test
    fun `verify all modules`() {
        val allModules = module {
            includes(
                utilModule,
                loggingModule,
                platformModule("platform"),
                dataModule,
                authModule("some_id"),
                networkModule,
                tasksAppModule,
                reviewModule,
            )
        }
        allModules.verify(
            injections = injectedParameters(
                definition<HttpClient>(HttpClientEngine::class, HttpClientConfig::class),
                definition<TaskListsViewModel>(Duration::class),
                definition<TaskRepository>(NowProvider::class),
                definition<UserViewModel>(UserDao::class, NowProvider::class),
                definition<CreditsViewModel>(CreditsSource::class),
            )
        )
    }

    @Test
    fun `verify logging module`() {
        loggingModule.verify(
            injections = injectedParameters(
                definition<PrintLogger>(NowProvider::class),
            )
        )
    }

    @Test
    fun `verify platform module`() {
        platformModule("platform").verify()
    }

    @Test
    fun `verify data module`() {
        dataModule.verify()
    }

    @Test
    fun `verify auth module`() {
        authModule("some_id").verify()
    }

    @Test
    fun `verify network module`() {
        networkModule.verify(
            injections = injectedParameters(
                definition<HttpClient>(HttpClientEngine::class, HttpClientConfig::class),
            )
        )
    }

    @Test
    fun `verify app module`() {
        tasksAppModule.verify(
            injections = injectedParameters(
                definition<DevDataGenerator>(TaskRepository::class, TaskCleanupSnoozeStorage::class, NowProvider::class),
                definition<DevelopmentViewModel>(Logger::class, FakeRemoteErrors::class),
                definition<AccountCredentialsStorage>(SecretStore::class, LegacyCredentialsFile::class, UserDao::class, Logger::class),
                definition<GoogleAccountConnector>(Logger::class, UserDao::class, GoogleHttpClientFactory::class),
                definition<PendingChangeRecorder>(TaskListDao::class, TaskDao::class, PendingChangeDao::class),
                definition<CreditsViewModel>(CreditsSource::class),
                definition<ThemeViewModel>(ThemeModeStorage::class),
                definition<LanguageViewModel>(AppLanguageRepository::class),
                definition<TaskRepository>(UserDao::class, TaskListDao::class, TaskDao::class, TransactionRunner::class, NowProvider::class),
                definition<TaskSynchronizer>(
                    Logger::class,
                    UserDao::class,
                    TaskListDao::class,
                    TaskDao::class,
                    PendingChangeDao::class,
                    TransactionRunner::class,
                    NowProvider::class,
                ),
                definition<TaskListsViewModel>(Duration::class, Logger::class, TaskCleanupSnoozeStorage::class),
                definition<UserViewModel>(Logger::class, UserDao::class, NowProvider::class),
            )
        )
    }

    @Test
    fun `verify review module`() {
        reviewModule.verify(
            injections = injectedParameters(
                definition<ReviewManager>(Context::class),
                definition<PlayReviews>(Logger::class),
                definition<ReviewViewModel>(NowProvider::class, Logger::class),
            )
        )
    }
}
