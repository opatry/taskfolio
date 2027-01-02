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

import androidx.room.Room
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.cio.CIO
import net.opatry.tasks.app.auth.LegacyCredentialsFile
import net.opatry.tasks.app.auth.PrivateFileSecretStore
import net.opatry.tasks.app.auth.SecretStore
import net.opatry.tasks.app.presentation.AppLanguageRepository
import net.opatry.tasks.app.presentation.PreferencesAppLanguageRepository
import net.opatry.tasks.app.presentation.PreferencesTaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.TaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.PreferencesThemeModeStorage
import net.opatry.tasks.app.presentation.ThemeModeStorage
import net.opatry.tasks.data.TasksAppDatabase
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.File
import java.util.prefs.Preferences

actual fun platformModule(target: String): Module = module {
    val profile = DesktopProfile()

    single<HttpClientEngineFactory<*>> {
        CIO
    }

    single<AppLanguageRepository> {
        PreferencesAppLanguageRepository(Preferences.userRoot().node(profile.preferencesNode))
    }

    single<ThemeModeStorage> {
        PreferencesThemeModeStorage(Preferences.userRoot().node(profile.preferencesNode))
    }

    single<TaskCleanupSnoozeStorage> {
        PreferencesTaskCleanupSnoozeStorage(Preferences.userRoot().node(profile.preferencesNode))
    }

    single(named("app_root_dir")) {
        profile.rootDir
    }

    single {
        val dbFile = File(get<File>(named("app_root_dir")), "tasks.db")
        Room.databaseBuilder<TasksAppDatabase>(dbFile.absolutePath)
    }

    single<SecretStore> {
        PrivateFileSecretStore(File(get<File>(named("app_root_dir")), "credentials"))
    }

    single {
        LegacyCredentialsFile(File(get<File>(named("app_root_dir")), "google_auth_token_cache.json").absolutePath)
    }
}