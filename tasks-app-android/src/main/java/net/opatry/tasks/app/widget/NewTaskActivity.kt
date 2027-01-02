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
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.opatry.tasks.app.MainActivity
import net.opatry.tasks.app.R
import net.opatry.tasks.app.presentation.asTaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.ui.component.TaskEditMode
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheet
import net.opatry.tasks.app.ui.theme.TaskfolioTheme
import net.opatry.tasks.data.TaskRepository
import org.koin.android.ext.android.inject

/**
 * Only the task editor, over the home screen. The widget tells which list to add the task to, the launcher shortcut
 * doesn't: it goes to the default list.
 */
class NewTaskActivity : AppCompatActivity() {
    private val taskRepository: TaskRepository by inject()
    private val taskEditor: WidgetTaskEditor by inject()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        val taskListId = if (intent.hasExtra(EXTRA_TASK_LIST_ID)) {
            TaskListId(intent.getLongExtra(EXTRA_TASK_LIST_ID, -1))
        } else {
            null
        }

        setContent {
            val taskListsFlow = remember {
                taskRepository.getTaskLists().map { taskLists -> taskLists.map { it.asTaskListUIModel() } }
            }
            val taskLists by taskListsFlow.collectAsStateWithLifecycle(null)
            val loadedTaskLists = taskLists ?: return@setContent
            val taskList = if (taskListId == null) {
                loadedTaskLists.defaultTaskList()
            } else {
                loadedTaskLists.find { it.id == taskListId }
            }
            if (taskList == null) {
                LaunchedEffect(Unit) {
                    // no list yet, the app tells how to get started; otherwise, it was deleted since the widget was drawn
                    if (taskListId == null) {
                        startActivity(
                            Intent(this@NewTaskActivity, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    finish()
                }
                return@setContent
            }

            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val coroutineScope = rememberCoroutineScope()
            fun close() {
                coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { finish() }
            }

            TaskfolioTheme {
                TaskEditorBottomSheet(
                    editMode = TaskEditMode.NewTask,
                    task = null,
                    allTaskLists = loadedTaskLists,
                    selectedTaskList = taskList,
                    // the widget already shows it
                    showTaskListTitle = taskListId == null,
                    sheetState = sheetState,
                    onDismiss = ::close,
                    onValidate = { edition ->
                        taskEditor.createTask(
                            edition.taskList.id,
                            edition.title,
                            edition.notes,
                            edition.dueDate,
                            edition.deadline,
                            onError = ::showError,
                        )
                        close()
                    },
                )
            }
        }
    }

    private fun showError() {
        val appContext = applicationContext
        mainExecutor.execute {
            Toast.makeText(appContext, R.string.widget_new_task_error, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val EXTRA_TASK_LIST_ID = "task_list_id"

        fun intent(context: Context, taskListId: TaskListId): Intent =
            Intent(context, NewTaskActivity::class.java)
                .putExtra(EXTRA_TASK_LIST_ID, taskListId.value)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
