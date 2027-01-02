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

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.cio.CIO
import net.opatry.tasks.app.auth.EncryptedFileSecretStore
import net.opatry.tasks.app.auth.LegacyCredentialsFile
import net.opatry.tasks.app.auth.SecretStore
import net.opatry.tasks.app.auth.getOrCreateKeystoreKey
import net.opatry.tasks.app.presentation.AppCompatLanguageRepository
import net.opatry.tasks.app.presentation.AppLanguageRepository
import net.opatry.tasks.app.presentation.DataStoreTaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.DataStoreThemeModeStorage
import net.opatry.tasks.app.presentation.TaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.ThemeModeStorage
import net.opatry.tasks.data.TasksAppDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import java.io.File

private const val THEME_DATA_STORE = "theme"
private const val TASK_CLEANUP_DATA_STORE = "task_cleanup"

actual fun platformModule(target: String): Module = module {
    single<HttpClientEngineFactory<*>> {
        CIO
    }

    single<AppLanguageRepository> {
        AppCompatLanguageRepository()
    }

    single<ThemeModeStorage> {
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) {
            get<Context>().preferencesDataStoreFile(THEME_DATA_STORE)
        }
        DataStoreThemeModeStorage(dataStore)
    }

    single<TaskCleanupSnoozeStorage> {
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) {
            get<Context>().preferencesDataStoreFile(TASK_CLEANUP_DATA_STORE)
        }
        DataStoreTaskCleanupSnoozeStorage(dataStore)
    }

    single {
        // tests have their own database, deleted at each launch, to keep the one of the app
        val dbName = if (target == "test") "tasks_test.db" else "tasks.db"
        val context = get<Context>()
        val appContext = context.applicationContext
        val dbFile = appContext.getDatabasePath(dbName)
        if (target == "test" && dbFile.exists()) {
            dbFile.delete()
        }
        Room.databaseBuilder<TasksAppDatabase>(appContext, dbFile.absolutePath)
    }

    single<SecretStore> {
        // as for the database, tests have their own credentials
        val directory = File(get<Context>().noBackupFilesDir, if (target == "test") "credentials_test" else "credentials")
        if (target == "test") {
            directory.deleteRecursively()
        }
        EncryptedFileSecretStore(directory, get()) { getOrCreateKeystoreKey("credentials") }
    }

    single {
        val filename = if (target == "test") "google_auth_token_cache_test.json" else "google_auth_token_cache.json"
        LegacyCredentialsFile(File(get<Context>().cacheDir, filename).absolutePath)
    }
}