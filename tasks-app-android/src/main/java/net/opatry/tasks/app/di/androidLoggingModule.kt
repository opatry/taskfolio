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

import com.google.firebase.crashlytics.FirebaseCrashlytics
import net.opatry.logging.CrashlyticsLogger
import net.opatry.logging.LogcatLogger
import net.opatry.logging.Logger
import org.koin.dsl.module

/** Logcat on debug builds, Crashlytics on release ones. Replaces `loggingModule` on Android. */
fun androidLoggingModule(isDebug: Boolean) = module {
    single<Logger> {
        if (isDebug) {
            LogcatLogger()
        } else {
            val crashlytics = FirebaseCrashlytics.getInstance()
            CrashlyticsLogger(crashlytics::log, crashlytics::recordException)
        }
    }
}
