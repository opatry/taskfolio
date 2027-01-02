/*
 * Copyright (c) 2024 Olivier Patry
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

package net.opatry.tasks.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Declared in the manifest. */
class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()

    // Also called when a widget is added, and after a reboot or an update of the app.
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        context.planNextDay(ExistingWorkPolicy.REPLACE)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WorkManager.getInstance(context).cancelUniqueWork(NEW_DAY_WORK)
    }
}

/** "Today" is "Yesterday" the next day, even when no task changes. */
class NewDayWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.planNextDay(ExistingWorkPolicy.APPEND_OR_REPLACE)
        TaskWidget().updateAll(applicationContext)
        return Result.success()
    }
}

private const val NEW_DAY_WORK = "widget_new_day"

private fun Context.planNextDay(policy: ExistingWorkPolicy) {
    val request = OneTimeWorkRequestBuilder<NewDayWorker>()
        .setInitialDelay(delayUntilNextDay(Clock.System.now()).inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .build()
    WorkManager.getInstance(this).enqueueUniqueWork(NEW_DAY_WORK, policy, request)
}

/** Due dates are compared to the current day of the user. The minute is a safety margin. */
internal fun delayUntilNextDay(now: Instant, timeZone: TimeZone = TimeZoneContext.System.currentTimeZone()): Duration {
    val tomorrow = now.toLocalDateTime(timeZone).date.plus(DatePeriod(days = 1))
    return tomorrow.atStartOfDayIn(timeZone) - now + 1.minutes
}
