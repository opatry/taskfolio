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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.material3.ColorProviders
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import net.opatry.tasks.app.presentation.asTaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.ui.theme.DarkColorScheme
import net.opatry.tasks.app.ui.theme.LightColorScheme
import net.opatry.tasks.data.TaskRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

internal val TaskWidgetColors = ColorProviders(light = LightColorScheme, dark = DarkColorScheme)

/** Remaining tasks of a list on the home screen. Each widget remembers its own list. */
class TaskWidget : GlanceAppWidget(), KoinComponent {
    private val taskRepository: TaskRepository by inject()

    override val sizeMode = SizeMode.Exact

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val taskListsFlow = taskRepository.getTaskLists().map { taskLists -> taskLists.map { it.asTaskListUIModel() } }
        val initialTaskLists = taskListsFlow.first()
        provideContent {
            // provideGlance isn't called again while its session is alive, changes have to be collected
            val taskLists by taskListsFlow.collectAsState(initialTaskLists)
            val preferences = currentState<Preferences>()
            GlanceTheme(TaskWidgetColors) {
                TaskWidgetContent(
                    taskWidgetState(
                        taskLists = taskLists,
                        chosenTaskListId = preferences[ChosenTaskListId]?.let(::TaskListId),
                        isChoosingTaskList = preferences[IsChoosingTaskList] == true,
                    )
                )
            }
        }
    }

    internal companion object {
        val ChosenTaskListId = longPreferencesKey("chosen_task_list_id")
        val IsChoosingTaskList = booleanPreferencesKey("is_choosing_task_list")
    }
}
