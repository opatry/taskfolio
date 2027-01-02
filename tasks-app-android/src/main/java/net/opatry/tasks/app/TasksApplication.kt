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

package net.opatry.tasks.app

import android.app.Application
import net.opatry.network.initNetworkMonitor
import net.opatry.tasks.app.di.androidLoggingModule
import net.opatry.tasks.app.di.appUpdateModule
import net.opatry.tasks.app.di.authModule
import net.opatry.tasks.app.di.creditsModule
import net.opatry.tasks.app.di.dataModule
import net.opatry.tasks.app.di.networkModule
import net.opatry.tasks.app.di.platformModule
import net.opatry.tasks.app.di.reviewModule
import net.opatry.tasks.app.di.tasksAppModule
import net.opatry.tasks.app.di.utilModule
import net.opatry.tasks.app.reminder.Reminders
import net.opatry.tasks.app.reminder.remindersModule
import net.opatry.tasks.app.widget.TaskWidgetUpdater
import net.opatry.tasks.app.widget.widgetModule
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.androix.startup.KoinStartup
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinConfiguration

private const val GCP_CLIENT_ID = "191682949161-esokhlfh7uugqptqnu3su9vgqmvltv95.apps.googleusercontent.com"

@OptIn(KoinExperimentalAPI::class)
open class TasksApplication : Application(), KoinStartup {

    protected open val target: String
        get() = "app"

    override fun onKoinStartup() = koinConfiguration {
        androidContext(this@TasksApplication)
        modules(
            utilModule,
            androidLoggingModule(BuildConfig.DEBUG),
            platformModule(target),
            dataModule,
            authModule(GCP_CLIENT_ID),
            networkModule,
            tasksAppModule,
            creditsModule,
            appUpdateModule,
            reviewModule,
            widgetModule,
            remindersModule(target),
        )
    }

    override fun onCreate() {
        super.onCreate()

        initNetworkMonitor(this)
        get<TaskWidgetUpdater>().start()
        get<Reminders>().start()
    }
}