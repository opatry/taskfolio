/*
 * Copyright (c) 2027 Olivier Patry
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

package net.opatry.tasks.app.development

import kotlinx.coroutines.flow.first
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.presentation.TaskCleanupSnoozeStorage
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.model.GoogleTasksLimits

/** Every list generated starts with it, which tells what [DevDataGenerator.deleteGeneratedLists] removes. */
const val DEV_LIST_PREFIX = "[DEV] "

enum class SpecialCase(val label: String, val description: String) {
    EmptyList("Empty list", "No task at all"),
    AllCompleted("All completed", "Only completed tasks"),
    StaleTasks("Stale tasks", "Old tasks, triggers the cleanup offer"),
    DueDates("Due dates", "Overdue, today, tomorrow, far ahead"),
    LengthLimits("Length limits", "Title and notes at the maximum length"),
    HugeList("Huge list", "200 tasks"),
}

private const val HUGE_LIST_SIZE = 200

/** Creates data hard to get by hand, the same way the user would: it is synced like any other. */
class DevDataGenerator(
    private val taskRepository: TaskRepository,
    private val snoozeStorage: TaskCleanupSnoozeStorage,
    private val nowProvider: NowProvider,
) {
    suspend fun generate(case: SpecialCase) {
        val listId = taskRepository.createTaskList(DEV_LIST_PREFIX + case.label)
        when (case) {
            SpecialCase.EmptyList -> Unit

            SpecialCase.AllCompleted -> {
                val taskIds = (1..3).map { taskRepository.createTask(listId, title = "Done $it") }
                taskRepository.completeTasks(taskIds)
            }

            SpecialCase.StaleTasks -> listOf(45, 90, 365).forEach { daysAgo ->
                createDueTask(listId, "Due $daysAgo days ago", -daysAgo)
            }

            SpecialCase.DueDates -> {
                createDueTask(listId, "Far ahead", 90)
                createDueTask(listId, "Tomorrow", 1)
                createDueTask(listId, "Today", 0)
                createDueTask(listId, "Overdue", -1)
            }

            SpecialCase.LengthLimits -> taskRepository.createTask(
                taskListId = listId,
                title = "Long title ".repeatUpTo(GoogleTasksLimits.TITLE_MAX_LENGTH),
                notes = "Long notes ".repeatUpTo(GoogleTasksLimits.NOTES_MAX_LENGTH),
            )

            SpecialCase.HugeList -> (HUGE_LIST_SIZE downTo 1).forEach {
                taskRepository.createTask(listId, title = "Task $it")
            }
        }
    }

    /**
     * Nests tasks one under the other, deeper than the subtasks Google Tasks allows.
     *
     * @param depth the indentation of the deepest task, 1 being a regular subtask.
     * @param taskListId the list to add them to, `null` for a new one.
     */
    suspend fun generateOverIndentedList(depth: Int, taskListId: Long? = null) {
        require(depth > 1) { "A depth of $depth isn't too deep" }
        val listId = taskListId ?: taskRepository.createTaskList(DEV_LIST_PREFIX + "Over-indented list")
        var parentTaskId: Long? = null
        (0..depth).forEach { level ->
            parentTaskId = taskRepository.createTask(listId, parentTaskId, title = "Level $level")
        }
    }

    suspend fun deleteGeneratedLists() {
        taskRepository.getTaskLists().first()
            .filter { it.title.startsWith(DEV_LIST_PREFIX) }
            .forEach { taskRepository.deleteTaskList(it.id) }
    }

    /** Offers again the cleanups the user asked to be offered later. */
    suspend fun resetCleanupSnoozes() = snoozeStorage.clear()

    private suspend fun createDueTask(taskListId: Long, title: String, daysFromToday: Int) {
        val today = nowProvider.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val date = if (daysFromToday < 0) {
            today.minus(DatePeriod(days = -daysFromToday))
        } else {
            today.plus(DatePeriod(days = daysFromToday))
        }
        taskRepository.createTask(taskListId, title = title, dueDate = date.atStartOfDayIn(TimeZone.UTC))
    }

    private fun String.repeatUpTo(length: Int) = repeat(length / this.length + 1).take(length)
}
