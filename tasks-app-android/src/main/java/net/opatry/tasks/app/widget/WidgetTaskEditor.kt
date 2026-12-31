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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import net.opatry.logging.Logger
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.data.TaskRepository
import kotlin.time.Duration.Companion.seconds

/** A broadcast receiver has 10 seconds to answer. */
private val BroadcastPatience = 8.seconds

/**
 * Changes made from the widget or the launcher shortcut. They are also sent to Google Tasks, which can outlive what asked for them: they run in
 * [scope], as an interrupted request could have been applied remotely without its response being known.
 */
class WidgetTaskEditor(
    private val taskRepository: TaskRepository,
    private val logger: Logger,
    private val scope: CoroutineScope,
) {
    /** Returns once done, or when it takes too long because of the network: the task is already completed locally. */
    suspend fun completeTask(taskId: TaskId) {
        val completion = scope.launch {
            try {
                taskRepository.completeTask(taskId.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // the task could have been deleted since the widget was drawn
                logger.logError("Error while completing task from widget ($taskId)", e)
            }
        }
        withTimeoutOrNull(BroadcastPatience) { completion.join() }
    }

    fun createTask(
        taskListId: TaskListId,
        title: String,
        notes: String,
        dueDate: LocalDate?,
        onError: () -> Unit,
    ): Job = scope.launch {
        try {
            taskRepository.createTask(
                taskListId = taskListId.value,
                title = title,
                notes = notes,
                dueDate = dueDate?.atStartOfDayIn(TimeZone.UTC),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.logError("Error while creating task from home screen ($taskListId)", e)
            onError()
        }
    }
}
