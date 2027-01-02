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

import net.opatry.tasks.app.development.DevDataGenerator
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.auth.AccountCredentialsStorage
import net.opatry.tasks.app.auth.GoogleAccountConnector
import net.opatry.tasks.app.auth.SignInExpiration
import net.opatry.tasks.app.presentation.CreditsViewModel
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.ThemeViewModel
import net.opatry.tasks.app.presentation.LanguageViewModel
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.PendingChangeRecorder
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.TaskSynchronizer
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module


val tasksAppModule = module {
    singleOf(::SignInExpiration)
    singleOf(::AccountCredentialsStorage)
    singleOf(::GoogleAccountConnector) bind AccountConnector::class
    singleOf(::PendingChangeRecorder)
    singleOf(::TaskSynchronizer)
    singleOf(::TaskRepository)
    singleOf(::DevDataGenerator)

    viewModel {
        TaskListsViewModel(get(), get(), get())
    }

    viewModelOf(::UserViewModel)
    viewModelOf(::ThemeViewModel)
    viewModelOf(::LanguageViewModel)
    viewModelOf(::CreditsViewModel)
    viewModelOf(::DevelopmentViewModel)
}