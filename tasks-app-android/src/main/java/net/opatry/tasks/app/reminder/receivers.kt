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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Time for reminders. */
class ReminderAlarmReceiver : BroadcastReceiver(), KoinComponent {
    private val reminders: Reminders by inject()
    private val scope: CoroutineScope by inject(ReminderScope)

    override fun onReceive(context: Context, intent: Intent) = runAsync(scope) { reminders.remind() }
}

/** Alarms are lost when the device restarts. */
class ReminderBootReceiver : BroadcastReceiver(), KoinComponent {
    private val reminders: Reminders by inject()
    private val scope: CoroutineScope by inject(ReminderScope)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> runAsync(scope) { reminders.scheduleNext() }
        }
    }
}

/** A button of a notification. */
class ReminderActionReceiver : BroadcastReceiver(), KoinComponent {
    private val reminders: Reminders by inject()
    private val scope: CoroutineScope by inject(ReminderScope)

    override fun onReceive(context: Context, intent: Intent) {
        if (!intent.hasExtra(TASK_ID_EXTRA)) return
        val taskId = intent.getLongExtra(TASK_ID_EXTRA, -1)
        when (intent.action) {
            COMPLETE_ACTION -> runAsync(scope) { reminders.complete(taskId) }
            POSTPONE_ACTION -> runAsync(scope) { reminders.postponeToTomorrow(taskId) }
        }
    }

    internal companion object {
        const val COMPLETE_ACTION = "net.opatry.tasks.app.action.COMPLETE_TASK"
        const val POSTPONE_ACTION = "net.opatry.tasks.app.action.POSTPONE_TASK"
        const val TASK_ID_EXTRA = "net.opatry.tasks.app.extra.TASK_ID"
    }
}

/** Keeps the process alive until [block] is done. */
private fun BroadcastReceiver.runAsync(scope: CoroutineScope, block: suspend () -> Unit) {
    val pendingResult = goAsync()
    scope.launch {
        try {
            block()
        } finally {
            // there is none when it isn't called by the system
            pendingResult?.finish()
        }
    }
}
