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

package net.opatry.tasks.app.reminder

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.widget.WidgetTaskEditor
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.UserDao
import kotlin.time.Duration.Companion.seconds

/** An idle device only gives about 10 seconds of network to an alarm. */
private val SyncPatience = 10.seconds

/** Reminds of the tasks due today, once a day. Tasks don't change much once reminded: notifications follow them as long as the app runs. */
class Reminders(
    private val settingsStorage: ReminderSettingsStorage,
    private val notifications: ReminderNotifications,
    private val alarm: ReminderAlarm,
    /** Lazy, their database and network dependencies would slow down the start of the app. */
    private val taskRepository: Lazy<TaskRepository>,
    private val userDao: Lazy<UserDao>,
    private val taskEditor: Lazy<WidgetTaskEditor>,
    private val nowProvider: NowProvider,
    private val logger: Logger,
    private val scope: CoroutineScope,
) {
    private val reminderMutex = Mutex()

    /** Notifications are shown and removed according to the same tasks. */
    private val notificationsMutex = Mutex()

    private val timeZone: TimeZone
        get() = TimeZone.currentSystemDefault()

    fun start() {
        scope.launch {
            settingsStorage.settings.map { it.isEnabled }.distinctUntilChanged().collectLatest { isEnabled ->
                try {
                    if (isEnabled) {
                        scheduleNext()
                        removeOutdatedNotifications()
                    } else {
                        alarm.cancel()
                        notificationsMutex.withLock { notifications.cancelAll() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.logError("Error while updating reminders", e)
                }
            }
        }
    }

    /** Be it from the app, the widget or a sync. */
    private suspend fun removeOutdatedNotifications() {
        taskRepository.value.getRemainingDatedTasks().conflate().collect {
            notificationsMutex.withLock {
                if (notifications.areShown) {
                    // might have changed while waiting
                    notifications.cancelOutdated(taskRepository.value.getRemainingDatedTasks().first())
                }
            }
        }
    }

    suspend fun scheduleNext() {
        val settings = settingsStorage.settings.first()
        if (settings.isEnabled) {
            alarm.schedule(nextReminderDate(nowProvider.now(), timeZone, settings.lastReminderDate))
        }
    }

    /** Shows the reminders of the day if it's time to, then schedules the next ones. */
    suspend fun remind() = reminderMutex.withLock {
        val settings = settingsStorage.settings.first()
        val now = nowProvider.now()
        if (settings.isEnabled && nextReminderDate(now, timeZone, settings.lastReminderDate) <= now) {
            try {
                sync()
                showTodayTasks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.logError("Error while reminding tasks", e)
            }
        }
        scheduleNext()
    }

    /** Local tasks are used when it fails or takes too long. It then goes on, as an interrupted request could be applied remotely. */
    private suspend fun sync() {
        val sync = scope.launch {
            try {
                taskRepository.value.syncAllAccounts()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.logError("Error while syncing before reminding tasks", e)
            }
        }
        withTimeoutOrNull(SyncPatience) { sync.join() }
    }

    private suspend fun showTodayTasks() = notificationsMutex.withLock {
        // the day of the user, whereas due dates are days in UTC
        val today = nowProvider.now().toLocalDateTime(timeZone).date
        var isEnabled = false
        // first, a failure would otherwise be tried again right away, for ever
        settingsStorage.update { settings ->
            isEnabled = settings.isEnabled
            if (isEnabled) settings.copy(lastReminderDate = today) else settings
        }
        // might have been disabled during the sync
        if (isEnabled) {
            val tasks = taskRepository.value.getRemainingDatedTasks().first()
                .filter { it.dueDate.toLocalDateTime(TimeZone.UTC).date == today }
            val accounts = userDao.value.getAccountsAsFlow().first()
            notifications.show(tasks, isAccountShown = accounts.size > 1)
        }
    }

    suspend fun complete(taskId: Long) {
        notifications.cancel(taskId)
        taskEditor.value.completeTask(TaskId(taskId))
    }

    suspend fun postponeToTomorrow(taskId: Long) {
        notifications.cancel(taskId)
        val tomorrow = nowProvider.now().toLocalDateTime(timeZone).date.plus(DatePeriod(days = 1))
        taskEditor.value.postponeTask(TaskId(taskId), tomorrow)
    }
}
