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

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import net.opatry.tasks.app.MainActivity
import net.opatry.tasks.app.R
import net.opatry.tasks.app.widget.OPEN_TASK_ID_EXTRA
import net.opatry.tasks.app.widget.OPEN_TASK_LIST_ID_EXTRA
import net.opatry.tasks.app.widget.OPEN_TASK_URI_SCHEME
import net.opatry.tasks.data.model.DatedTask

internal const val OPEN_TASK_ACCOUNT_ID_EXTRA = "net.opatry.tasks.app.extra.OPEN_TASK_ACCOUNT_ID"

private const val CHANNEL_ID = "task_reminders"
private const val GROUP_KEY = "task_reminders"
private const val TASK_TAG = "task_reminder"
private const val SUMMARY_TAG = "task_reminders_summary"
private const val DUE_DATE_EXTRA = "due_date"

/** Android ignores the notifications of an app above 50. */
private const val MAX_SHOWN_TASKS = 40

/** A notification by task, all of them in a group. */
class ReminderNotifications(private val context: Context) {
    private val manager: NotificationManagerCompat
        get() = NotificationManagerCompat.from(context)

    /** Android 13 and above asks the user, who can also block them in the system settings at any time. */
    val areAllowed: Boolean
        get() = manager.areNotificationsEnabled() &&
                manager.getNotificationChannelCompat(CHANNEL_ID)?.importance != NotificationManagerCompat.IMPORTANCE_NONE

    private val shownTasks: List<StatusBarNotification>
        get() = manager.activeNotifications.filter { it.tag == TASK_TAG }

    val areShown: Boolean
        get() = shownTasks.isNotEmpty()

    /**
     * Replaces the reminders of the previous days.
     *
     * @param isAccountShown tells which account each task belongs to.
     */
    @SuppressLint("MissingPermission") // part of areAllowed
    fun show(tasks: List<DatedTask>, isAccountShown: Boolean) {
        cancelOutdated(tasks)
        if (tasks.isEmpty() || !areAllowed) return
        val hasSummary = tasks.size > 1

        // the language picked in the app, which older versions of Android don't know
        val localizedContext = ContextCompat.getContextForLanguage(context)
        // also renames it when the language changes
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(localizedContext.getString(R.string.reminder_channel_name))
                .build()
        )
        // the last one is displayed first
        tasks.take(MAX_SHOWN_TASKS).asReversed().forEach { task ->
            manager.notify(TASK_TAG, task.id.toInt(), localizedContext.taskNotification(task, isAccountShown, isSilent = hasSummary))
        }
        if (hasSummary) {
            manager.notify(SUMMARY_TAG, 0, localizedContext.summaryNotification(tasks))
        }
    }

    /** Removes the reminders of the tasks which aren't in [tasks], or whose due date changed. */
    fun cancelOutdated(tasks: List<DatedTask>) {
        val dueDates = tasks.associate { it.id.toInt() to it.dueDate.toEpochMilliseconds() }
        cancelTasks { dueDates[it.id] != it.notification.extras.getLong(DUE_DATE_EXTRA) }
    }

    fun cancel(taskId: Long) {
        cancelTasks { it.id == taskId.toInt() }
    }

    fun cancelAll() {
        cancelTasks { true }
    }

    /** The summary leaves along with the last task. */
    private fun cancelTasks(isCancelled: (StatusBarNotification) -> Boolean) {
        val (cancelledTasks, remainingTasks) = shownTasks.partition(isCancelled)
        cancelledTasks.forEach { manager.cancel(TASK_TAG, it.id) }
        if (remainingTasks.isEmpty()) {
            manager.cancel(SUMMARY_TAG, 0)
        }
    }

    private fun Context.reminderBuilder() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setGroup(GROUP_KEY)
        .setOnlyAlertOnce(true)
        .setAutoCancel(true)

    /** @param isSilent the summary makes a single sound for the whole group. */
    private fun Context.taskNotification(
        task: DatedTask,
        isAccountShown: Boolean,
        isSilent: Boolean,
    ): Notification = reminderBuilder()
        .setGroupAlertBehavior(if (isSilent) NotificationCompat.GROUP_ALERT_SUMMARY else NotificationCompat.GROUP_ALERT_ALL)
        .setContentTitle(task.title)
        .setContentText(task.notes.ifBlank { task.taskListTitle })
        .setStyle(NotificationCompat.BigTextStyle().bigText(task.notes.ifBlank { task.taskListTitle }))
        .setSubText(task.accountEmail.takeIf { isAccountShown })
        .setContentIntent(openTaskIntent(task))
        .addAction(0, getString(R.string.reminder_complete_action), actionIntent(ReminderActionReceiver.COMPLETE_ACTION, task))
        .addAction(0, getString(R.string.reminder_postpone_action), actionIntent(ReminderActionReceiver.POSTPONE_ACTION, task))
        .addExtras(bundleOf(DUE_DATE_EXTRA to task.dueDate.toEpochMilliseconds()))
        .build()

    private fun Context.summaryNotification(tasks: List<DatedTask>): Notification {
        val title = resources.getQuantityString(R.plurals.reminder_summary, tasks.size, tasks.size)
        return reminderBuilder()
            .setContentTitle(title)
            .setStyle(NotificationCompat.InboxStyle().setBigContentTitle(title).also { style -> tasks.forEach { style.addLine(it.title) } })
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    appIntent(),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .setGroupSummary(true)
            .build()
    }

    /** Opens the app as it was left. */
    private fun Context.appIntent() = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun Context.openTaskIntent(task: DatedTask): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        appIntent()
            // tells the tasks apart, extras alone would share one PendingIntent between them
            .setData(Uri.parse("$OPEN_TASK_URI_SCHEME://reminder/${task.id}"))
            .putExtra(OPEN_TASK_ACCOUNT_ID_EXTRA, task.accountId)
            .putExtra(OPEN_TASK_LIST_ID_EXTRA, task.taskListId)
            .putExtra(OPEN_TASK_ID_EXTRA, task.id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun Context.actionIntent(action: String, task: DatedTask): PendingIntent = PendingIntent.getBroadcast(
        this,
        0,
        Intent(this, ReminderActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("$OPEN_TASK_URI_SCHEME://reminder/${task.id}"))
            .putExtra(ReminderActionReceiver.TASK_ID_EXTRA, task.id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
