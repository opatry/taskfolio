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

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import net.opatry.tasks.app.presentation.model.TaskId
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Unfolds the task lists, or folds them back. */
class ToggleTaskListsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { preferences ->
            preferences[TaskWidget.IsChoosingTaskList] = preferences[TaskWidget.IsChoosingTaskList] != true
        }
        TaskWidget().update(context, glanceId)
    }
}

class ChooseTaskListAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val taskListId = parameters[TaskListIdKey] ?: return
        updateAppWidgetState(context, glanceId) { preferences ->
            preferences[TaskWidget.ChosenTaskListId] = taskListId
            preferences[TaskWidget.IsChoosingTaskList] = false
        }
        TaskWidget().update(context, glanceId)
    }

    internal companion object {
        val TaskListIdKey = ActionParameters.Key<Long>("task_list_id")
    }
}

class CompleteTaskAction : ActionCallback, KoinComponent {
    private val taskEditor: WidgetTaskEditor by inject()

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val taskId = parameters[TaskIdKey] ?: return
        taskEditor.completeTask(TaskId(taskId))
        TaskWidget().update(context, glanceId)
    }

    internal companion object {
        val TaskIdKey = ActionParameters.Key<Long>("task_id")
    }
}
