/*
 * Copyright (c) 2025 Olivier Patry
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

package net.opatry.tasks.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.format
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import net.opatry.logging.Logger
import net.opatry.tasks.DoneTaskPosition
import net.opatry.tasks.TodoTaskPosition
import net.opatry.tasks.app.presentation.InMemoryTaskCleanupSnoozeStorage
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.presentation.model.DateRange
import net.opatry.tasks.app.presentation.model.SuccessfulAction
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.currentDay
import net.opatry.tasks.app.ui.TaskEvent
import net.opatry.tasks.data.SyncIssue
import net.opatry.tasks.data.TaskListSorting
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.model.TaskDataModel
import net.opatry.tasks.data.model.TaskListDataModel
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import org.junit.runner.RunWith
import org.mockito.BDDMockito.mock
import org.mockito.BDDMockito.then
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.given
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val Today = currentDay()
private val LastWeek = Today - DatePeriod(days = 7)
private val NextWeek = Today + DatePeriod(days = 7)
val ISO8601Formatter = LocalDate.Format {
    year()
    char('-')
    monthNumber(Padding.ZERO)
    char('-')
    day(Padding.ZERO)
}

private fun buildMoments(dateStr: String = LastWeek.format(ISO8601Formatter)): Pair<LocalDate, Instant> {
    val date = LocalDate.parse(dateStr)
    val instant = LocalDateTime.parse("${date}T00:00:00").toInstant(TimeZone.UTC)
    return date to instant
}

private fun task(id: Long, indent: Int = 0, isParentTask: Boolean = false) = TaskDataModel(
    id = id,
    title = "task$id",
    lastUpdateDate = LastWeek.atTime(0, 0, 0).toInstant(TimeZone.UTC),
    position = "00000000000000000000",
    indent = indent,
    isParentTask = isParentTask,
)

private fun taskList(vararg tasks: TaskDataModel) = TaskListDataModel(
    id = 1,
    title = "list",
    lastUpdate = LastWeek.atTime(0, 0, 0).toInstant(TimeZone.UTC),
    tasks = tasks.toList(),
    sorting = TaskListSorting.Manual,
    isDefault = true,
)

private fun TaskListUIModel.visibleTaskIds(): List<Long> = remainingTasks.values.flatten().map { it.id.value }

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(MockitoJUnitRunner::class)
class TaskListsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val taskListsFlow = MutableSharedFlow<List<TaskListDataModel>>()
    private val syncIssuesFlow = MutableSharedFlow<SyncIssue>()
    private val hasFetchedAllTasks = MutableStateFlow(false)
    private val activeAccountId = MutableStateFlow<Long?>(1)

    @Mock
    private lateinit var taskRepository: TaskRepository

    @Mock
    private lateinit var logger: Logger

    private val snoozeStorage = InMemoryTaskCleanupSnoozeStorage()
    private var now = Clock.System.now()
    private val clock = object : Clock {
        override fun now() = this@TaskListsViewModelTest.now
    }

    private lateinit var viewModel: TaskListsViewModel

    @BeforeTest
    fun setUp() {
        given(taskRepository.getTaskLists()).willReturn(taskListsFlow)
        given(taskRepository.syncIssues).willReturn(syncIssuesFlow)
        given(taskRepository.hasFetchedAllTasks).willReturn(hasFetchedAllTasks)
        given(taskRepository.activeAccountId).willReturn(activeAccountId)

        // ViewModel must be created **AFTER** `taskRepository.getTaskLists()` is mocked
        viewModel = TaskListsViewModel(logger, taskRepository, snoozeStorage, clock = clock)
    }

    @Test
    fun `last completed tasks are first whatever their position and the sorting`() = runTest {
        val completionDate = Today.atTime(12, 0, 0).toInstant(TimeZone.UTC)
        fun completedTask(id: Long, completionDate: Instant, position: String, indent: Int = 0) = TaskDataModel(
            id = id,
            title = "task$id",
            notes = "",
            isCompleted = true,
            dueDate = null,
            lastUpdateDate = completionDate,
            completionDate = completionDate,
            position = position,
            indent = indent,
            isParentTask = false,
        )
        val collectedTaskLists = mutableListOf<List<TaskListUIModel>>()
        val collectorJob = launch { viewModel.taskLists.toList(collectedTaskLists) }
        advanceUntilIdle()

        TaskListSorting.entries.forEach { sorting ->
            taskListsFlow.emit(
                listOf(
                    TaskListDataModel(
                        id = 1,
                        title = "list",
                        lastUpdate = completionDate,
                        tasks = listOf(
                            // position is only based on completion date for tasks hidden by Google Tasks (3 & 4)
                            completedTask(id = 1, completionDate - 2.days, position = "00000000000000000000"),
                            completedTask(id = 2, completionDate, position = "00000000000000000001"),
                            completedTask(id = 21, completionDate, position = "00000000000000000000", indent = 1),
                            completedTask(id = 3, completionDate - 1.days, position = "09999999999999999998"),
                            completedTask(id = 4, completionDate - 3.days, position = "09999999999999999999"),
                        ),
                        sorting = sorting,
                        isDefault = true,
                    )
                )
            )
            advanceUntilIdle()

            val completedTasks = collectedTaskLists.last().single().completedTasks
            assertEquals(listOf<Long>(2, 21, 3, 1, 4), completedTasks.map { it.id.value }, "sorted by $sorting")
        }

        collectorJob.cancel()
    }

    @Test
    fun `collecting task lists should be notified of new task list properly ordered when created in repository`() = runTest {
        // FIXME extracting a mockable UiModel mapper would simplify test
        //  and delegate the complex mapping of task lists testing to the mapper
        //  see #116
        val collectedTaskLists = mutableListOf<List<TaskListUIModel>>()
        val collectorJob = launch(coroutineContext) {
            viewModel.taskLists.toList(collectedTaskLists)
        }
        advanceUntilIdle()

        val pastInstant = LastWeek.atTime(0, 0, 0).toInstant(TimeZone.UTC)
        val futureInstant = NextWeek.atTime(0, 0, 0).toInstant(TimeZone.UTC)
        val yesterday = Today - DatePeriod(days = 1)
        val updateInstant = yesterday.atTime(0, 0, 0).toInstant(TimeZone.UTC)
        taskListsFlow.emit(
            listOf(
                TaskListDataModel(
                    id = 1,
                    title = "list1",
                    lastUpdate = updateInstant,
                    tasks = listOf(
                        TaskDataModel(
                            id = 101,
                            title = "task1",
                            notes = "notes1",
                            isCompleted = false,
                            dueDate = futureInstant,
                            lastUpdateDate = updateInstant,
                            completionDate = null,
                            position = "00000000000000000000",
                            indent = 0,
                            isParentTask = false,
                        ),
                        TaskDataModel(
                            id = 102,
                            title = "task2",
                            notes = "notes2",
                            isCompleted = false,
                            dueDate = pastInstant,
                            lastUpdateDate = updateInstant,
                            completionDate = null,
                            position = "00000000000000000001",
                            indent = 0,
                            isParentTask = false,
                        ),
                        TaskDataModel(
                            id = 103,
                            title = "task3",
                            notes = "notes3",
                            isCompleted = true,
                            dueDate = null,
                            lastUpdateDate = updateInstant,
                            completionDate = updateInstant,
                            position = "09999999999999999999",
                            indent = 0,
                            isParentTask = false,
                        ),
                    ),
                    sorting = TaskListSorting.DueDate,
                    isDefault = true,
                )
            )
        )
        advanceUntilIdle()

        assertEquals(1, collectedTaskLists.size)
        val taskLists = collectedTaskLists.last()
        assertEquals(1, taskLists.size)
        val taskList = taskLists.last()
        assertEquals(TaskListId(1), taskList.id)
        assertEquals("list1", taskList.title)
        assertEquals(
            mapOf<DateRange?, List<TaskUIModel>>(
                DateRange.Overdue(date = LocalDate(1970, 1, 1), numberOfDays = -1) to listOf(
                    TaskUIModel.Todo(
                        id = TaskId(value = 102),
                        title = "task2",
                        dueDate = LastWeek,
                        notes = "notes2",
                        position = TodoTaskPosition.fromPosition("00000000000000000001"),
                        indent = 0,
                        canMoveToTop = true,
                        canUnindent = false,
                        canIndent = true,
                        canCreateSubTask = true,
                    )
                ),
                DateRange.Later(date = NextWeek, numberOfDays = 7) to listOf(
                    TaskUIModel.Todo(
                        id = TaskId(value = 101),
                        title = "task1",
                        dueDate = NextWeek,
                        notes = "notes1",
                        position = TodoTaskPosition.fromPosition("00000000000000000000"),
                        indent = 0,
                        canMoveToTop = false,
                        canUnindent = false,
                        canIndent = false,
                        canCreateSubTask = true,
                    )
                ),

                ),
            taskList.remainingTasks
        )
        assertEquals(
            listOf(
                TaskUIModel.Done(
                    id = TaskId(value = 103),
                    title = "task3",
                    dueDate = null,
                    notes = "notes3",
                    completionDate = yesterday,
                    position = DoneTaskPosition.fromPosition("09999999999999999999"),
                )
            ),
            taskList.completedTasks
        )

        collectorJob.cancel()
    }

    @Test
    fun `no task list should be selected by default`() = runTest {
        advanceUntilIdle()
        assertNull(viewModel.selectedTaskListId.value)
    }

    @Test
    fun `open task list should be closed when switching to an account which doesn't have it`() = runTest {
        viewModel.openTask(TaskListId(1), TaskId(7))
        advanceUntilIdle()

        activeAccountId.value = 2
        advanceUntilIdle()
        taskListsFlow.emit(emptyList())
        advanceUntilIdle()

        assertNull(viewModel.selectedTaskListId.value)
        assertNull(viewModel.scrollToTaskId.value)
    }

    @Test
    fun `open task list should stay open when it joins the first account`() = runTest {
        viewModel.selectTaskList(TaskListId(1))
        advanceUntilIdle()

        activeAccountId.value = 2
        advanceUntilIdle()
        taskListsFlow.emit(listOf(taskList()))
        advanceUntilIdle()

        assertEquals(TaskListId(1), viewModel.selectedTaskListId.value)
    }

    @Test
    fun `openTask should select the task list of the task and ask to scroll to the task`() = runTest {
        viewModel.openTask(TaskListId(2), TaskId(7))
        advanceUntilIdle()

        assertEquals(TaskListId(2), viewModel.selectedTaskListId.value)
        assertEquals(TaskId(7), viewModel.scrollToTaskId.value)
    }

    @Test
    fun `onScrolledToTask should forget the task to scroll to`() = runTest {
        viewModel.openTask(TaskListId(2), TaskId(7))
        advanceUntilIdle()

        viewModel.onScrolledToTask()

        assertNull(viewModel.scrollToTaskId.value)
    }

    @Test
    fun `selectTaskList null should reset selected task list`() = runTest {
        val taskListId = TaskListId(1)
        viewModel.selectTaskList(taskListId)
        advanceUntilIdle()

        viewModel.selectTaskList(null)
        advanceUntilIdle()

        assertNull(viewModel.selectedTaskListId.value)
    }

    @Test
    fun `selectTaskList should update selected task list`() = runTest {
        val taskListId = TaskListId(1)

        viewModel.selectTaskList(taskListId)
        advanceUntilIdle()

        assertEquals(taskListId, viewModel.selectedTaskListId.value)
    }

    @Test
    fun `createTaskList should update repository`() = runTest {
        viewModel.createTaskList("tasks")
        advanceUntilIdle()

        then(taskRepository).should().createTaskList("tasks")
    }

    @Test
    fun `createTaskList should select created list`() = runTest {
        given(taskRepository.createTaskList("tasks"))
            .willReturn(100)

        viewModel.createTaskList("tasks")
        advanceUntilIdle()

        assertEquals(TaskListId(100), viewModel.selectedTaskListId.value)
    }

    @Test
    fun `createTaskList failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.createTaskList("tasks"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.createTaskList("tasks")
        advanceUntilIdle()

        then(logger).should().logError("Error while creating task list", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.Create, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `createTask should update repository`() = runTest {
        val taskListId = TaskListId(100)

        viewModel.createTask(taskListId, "task")
        advanceUntilIdle()

        then(taskRepository).should().createTask(100, null, "task")
    }

    @Test
    fun `createTask should select the task list of the created task`() = runTest {
        val taskListId = TaskListId(100)
        given(taskRepository.createTask(taskListId.value, null, "task"))
            .willReturn(1)

        viewModel.createTask(taskListId, "task")
        advanceUntilIdle()

        assertEquals(taskListId, viewModel.selectedTaskListId.value)
    }

    @Test
    fun `createTask failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.createTask(100, null, "task"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.createTask(TaskListId(100), "task")
        advanceUntilIdle()

        then(logger).should().logError("Error while creating task (TaskListId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Create, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `createTask with extra parameters should update repository accordingly`() = runTest {
        val (date, instant) = buildMoments()

        viewModel.createTask(TaskListId(100), "task", "notes", date)
        advanceUntilIdle()

        then(taskRepository).should().createTask(100, null, "task", "notes", instant)
    }

    @Test
    fun `createSubTask should update repository`() = runTest {
        viewModel.createSubTask(TaskListId(100), TaskId(1), "subtask")
        advanceUntilIdle()

        then(taskRepository).should().createTask(100, 1, "subtask")
    }

    @Test
    fun `createSubTask failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.createTask(100, 1, "subtask"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.createSubTask(TaskListId(100), TaskId(1), "subtask")
        advanceUntilIdle()

        then(logger).should().logError("Error while creating sub task (TaskListId(value=100) > TaskId(value=1))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.CreateChild, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `createSubTask with extra parameters should update repository accordingly`() = runTest {
        val (date, instant) = buildMoments()

        viewModel.createSubTask(TaskListId(100), TaskId(1), "subtask", "notes", date)
        advanceUntilIdle()

        then(taskRepository).should().createTask(100, 1, "subtask", "notes", instant)
    }

    @Test
    fun `deleteTask should hide the task without updating repository until confirmed`() = runTest {
        val collectedTaskLists = mutableListOf<List<TaskListUIModel>>()
        val collectorJob = launch { viewModel.taskLists.toList(collectedTaskLists) }
        advanceUntilIdle()
        taskListsFlow.emit(listOf(taskList(task(100), task(101))))
        advanceUntilIdle()

        viewModel.deleteTask(TaskId(100))
        runCurrent()

        assertEquals(listOf(101L), collectedTaskLists.last().single().visibleTaskIds())
        then(taskRepository).should(never()).deleteTask(100)
        collectorJob.cancel()
    }

    @Test
    fun `deleteTask should hide its subtasks along with it`() = runTest {
        val collectedTaskLists = mutableListOf<List<TaskListUIModel>>()
        val collectorJob = launch { viewModel.taskLists.toList(collectedTaskLists) }
        advanceUntilIdle()
        taskListsFlow.emit(
            listOf(taskList(task(100, isParentTask = true), task(101, indent = 1), task(102, indent = 1), task(103)))
        )
        advanceUntilIdle()

        viewModel.deleteTask(TaskId(100))
        runCurrent()

        assertEquals(listOf(103L), collectedTaskLists.last().single().visibleTaskIds())
        collectorJob.cancel()
    }

    @Test
    fun `confirmTaskDeletion should update repository`() = runTest {
        viewModel.deleteTask(TaskId(100))
        viewModel.confirmTaskDeletion(TaskId(100))
        advanceUntilIdle()

        then(taskRepository).should().deleteTask(100)
    }

    @Test
    fun `deleteTask should confirm the previous deletion when another task is deleted`() = runTest {
        viewModel.deleteTask(TaskId(100))
        viewModel.deleteTask(TaskId(101))
        runCurrent()

        then(taskRepository).should().deleteTask(100)
        then(taskRepository).should(never()).deleteTask(101)
    }

    @Test
    fun `deleteTask should be confirmed after undo delay when never confirmed`() = runTest {
        viewModel.deleteTask(TaskId(100))
        advanceTimeBy(4.seconds)
        runCurrent()
        then(taskRepository).should(never()).deleteTask(100)

        advanceTimeBy(1.seconds)
        runCurrent()
        then(taskRepository).should().deleteTask(100)
    }

    @Test
    fun `confirmTaskDeletion failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.deleteTask(100))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.deleteTask(TaskId(100))
        viewModel.confirmTaskDeletion(TaskId(100))
        advanceUntilIdle()

        then(logger).should().logError("Error while deleting task (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Delete, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `deleteTaskList should update repository`() = runTest {
        viewModel.deleteTaskList(TaskListId(1))
        advanceUntilIdle()

        then(taskRepository).should().deleteTaskList(1)
    }

    @Test
    fun `deleteTaskList when selected should reset selected task list`() = runTest {
        val taskListId = TaskListId(1)
        viewModel.selectTaskList(taskListId)

        viewModel.deleteTaskList(taskListId)
        advanceUntilIdle()

        assertNull(viewModel.selectedTaskListId.value)
    }

    @Test
    fun `deleteTaskList failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.deleteTaskList(1))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.deleteTaskList(TaskListId(1))
        advanceUntilIdle()

        then(logger).should().logError("Error while deleting task list (TaskListId(value=1))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.Delete, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `renameTaskList should update repository`() = runTest {
        viewModel.renameTaskList(TaskListId(1), "newTitle")
        advanceUntilIdle()

        then(taskRepository).should().renameTaskList(1, "newTitle")
    }

    @Test
    fun `renameTaskList failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.renameTaskList(1, "newTitle"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.renameTaskList(TaskListId(1), "newTitle")
        advanceUntilIdle()

        then(logger).should().logError("Error while renaming task list (TaskListId(value=1))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.Rename, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `repairTaskList should update repository`() = runTest {
        viewModel.repairTaskList(TaskListId(1))
        advanceUntilIdle()

        then(taskRepository).should().repairTaskList(1)
    }

    @Test
    fun `repairTaskList failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.repairTaskList(1))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.repairTaskList(TaskListId(1))
        advanceUntilIdle()

        then(logger).should().logError("Error while repairing task list (TaskListId(value=1))", e)
        assertEquals(listOf<TaskEvent>(TaskEvent.Error.TaskList.Repair), events)

        eventCollectorJob.cancel()
    }

    @Test
    fun `clearTaskListCompletedTasks should update repository`() = runTest {
        viewModel.clearTaskListCompletedTasks(TaskListId(1))
        advanceUntilIdle()

        then(taskRepository).should().clearTaskListCompletedTasks(1)
    }

    @Test
    fun `clearTaskListCompletedTasks failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.clearTaskListCompletedTasks(1))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.clearTaskListCompletedTasks(TaskListId(1))
        advanceUntilIdle()

        then(logger).should().logError("Error while clearing completed tasks (TaskListId(value=1))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.ClearCompletedTasks, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `sortBy(DueDate) should update repository by DueDate`() = runTest {
        val sorting = TaskListSorting.DueDate

        viewModel.sortBy(TaskListId(1), sorting)
        advanceUntilIdle()

        then(taskRepository).should().sortTasksBy(1, sorting)
    }

    @Test
    fun `sortBy(DueDate) failure when calling repository should log error`() = runTest {
        val sorting = TaskListSorting.DueDate
        val e = mock<RuntimeException>()
        given(taskRepository.sortTasksBy(1, sorting))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.sortBy(TaskListId(1), sorting)
        advanceUntilIdle()

        then(logger).should().logError("Error while sorting task list (TaskListId(value=1)) by DueDate", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.Sort, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `sortBy(Title) should update repository by Title`() = runTest {
        val sorting = TaskListSorting.Title

        viewModel.sortBy(TaskListId(1), sorting)
        advanceUntilIdle()

        then(taskRepository).should().sortTasksBy(1, sorting)
    }

    @Test
    fun `sortBy(Title) failure when calling repository should log error`() = runTest {
        val sorting = TaskListSorting.Title
        val e = mock<RuntimeException>()
        given(taskRepository.sortTasksBy(1, sorting))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.sortBy(TaskListId(1), sorting)
        advanceUntilIdle()

        then(logger).should().logError("Error while sorting task list (TaskListId(value=1)) by Title", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.Sort, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `sortBy(Manual) should update repository by DueDate`() = runTest {
        val sorting = TaskListSorting.Manual

        viewModel.sortBy(TaskListId(1), sorting)
        advanceUntilIdle()

        then(taskRepository).should().sortTasksBy(1, sorting)
    }

    @Test
    fun `sortBy(Manual) failure when calling repository should log error`() = runTest {
        val sorting = TaskListSorting.Manual
        val e = mock<RuntimeException>()
        given(taskRepository.sortTasksBy(1, sorting))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.sortBy(TaskListId(1), sorting)
        advanceUntilIdle()

        then(logger).should().logError("Error while sorting task list (TaskListId(value=1)) by Manual", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.TaskList.Sort, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `toggleTaskCompletionState should update repository`() = runTest {
        given(taskRepository.toggleTaskCompletionState(100)).willReturn(true)

        viewModel.toggleTaskCompletionState(TaskId(100))
        advanceUntilIdle()

        then(taskRepository).should().toggleTaskCompletionState(100)
    }

    @Test
    fun `toggleTaskCompletionState failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.toggleTaskCompletionState(100))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.toggleTaskCompletionState(TaskId(100))
        advanceUntilIdle()

        then(logger).should().logError("Error while toggling task completion state (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.ToggleCompletionState, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `updateTask should update repository`() = runTest {
        viewModel.updateTask(TaskId(100), "title2", "", null, null)
        advanceUntilIdle()

        then(taskRepository).should().updateTask(100, "title2", "", null, null)
    }

    @Test
    fun `updateTask with extra parameters should update repository accordingly`() = runTest {
        val (date, instant) = buildMoments()
        viewModel.updateTask(TaskId(100), "title2", "notes2", date, null)
        advanceUntilIdle()

        then(taskRepository).should().updateTask(100, "title2", "notes2", instant, null)
    }

    @Test
    fun `updateTask with dirty string parameters should update repository with strings cleaned`() = runTest {
        viewModel.updateTask(TaskId(100), "    title2    ", "    notes2    ", null, null)
        advanceUntilIdle()

        then(taskRepository).should().updateTask(100, "title2", "notes2", null, null)
    }

    @Test
    fun `updateTask failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.updateTask(100, "", "", null, null))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTask(TaskId(100), "", "", null, null)
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Update, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `updateTaskTitle should update repository`() = runTest {
        viewModel.updateTaskTitle(TaskId(100), "title2")
        advanceUntilIdle()

        then(taskRepository).should().updateTaskTitle(100, "title2")
    }

    @Test
    fun `updateTaskTitle failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.updateTaskTitle(100, "title2"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTaskTitle(TaskId(100), "title2")
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task title (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Update, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `updateTaskNotes should update repository`() = runTest {
        viewModel.updateTaskNotes(TaskId(100), "notes2")
        advanceUntilIdle()

        then(taskRepository).should().updateTaskNotes(100, "notes2")
    }

    @Test
    fun `updateTaskNotes failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.updateTaskNotes(100, "notes2"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTaskNotes(TaskId(100), "notes2")
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task notes (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Update, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `updateTaskDueDate should update repository`() = runTest {
        val (dueDate, instant) = buildMoments()
        viewModel.updateTaskDueDate(TaskId(100), dueDate)
        advanceUntilIdle()

        then(taskRepository).should().updateTaskDueDate(100, instant)
    }

    @Test
    fun `updateTaskDueDate failure when calling repository should log error`() = runTest {
        val (dueDate, instant) = buildMoments()
        val e = mock<RuntimeException>()
        given(taskRepository.updateTaskDueDate(100, instant))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTaskDueDate(TaskId(100), dueDate)
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task due date (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Update, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `unindentTask should update repository`() = runTest {
        viewModel.unindentTask(TaskId(100))
        advanceUntilIdle()

        then(taskRepository).should().unindentTask(100)
    }

    @Test
    fun `unindentTask failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.unindentTask(100))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.unindentTask(TaskId(100))
        advanceUntilIdle()

        then(logger).should().logError("Error while unindenting task (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Unindent, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `indentTask should update repository`() = runTest {
        viewModel.indentTask(TaskId(100))
        advanceUntilIdle()

        then(taskRepository).should().indentTask(100)
    }

    @Test
    fun `indentTask failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.indentTask(100))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.indentTask(TaskId(100))
        advanceUntilIdle()

        then(logger).should().logError("Error while indenting task (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Indent, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `moveToTop should update repository`() = runTest {
        viewModel.moveToTop(TaskId(100))
        advanceUntilIdle()

        then(taskRepository).should().moveToTop(100)
    }

    @Test
    fun `moveToTop failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.moveToTop(100))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.moveToTop(TaskId(100))
        advanceUntilIdle()

        then(logger).should().logError("Error while moving task to top (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Move, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `moveToList should update repository`() = runTest {
        viewModel.moveToList(TaskId(100), TaskListId(3))
        advanceUntilIdle()

        then(taskRepository).should().moveToList(100, 3)
    }

    @Test
    fun `moveToList failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.moveToList(100, 3))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.moveToList(TaskId(100), TaskListId(3))
        advanceUntilIdle()

        then(logger).should().logError("Error while moving task to list (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Move, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `moveToNewList should update repository`() = runTest {
        viewModel.moveToNewList(TaskId(100), "newList")
        advanceUntilIdle()

        then(taskRepository).should().moveToNewList(100, "newList")
    }

    @Test
    fun `moveToNewList failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.moveToNewList(100, "newList"))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.moveToNewList(TaskId(100), "newList")
        advanceUntilIdle()

        then(logger).should().logError("Error while moving task to new list (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Move, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `restoreTask of a task pending deletion should never update repository`() = runTest {
        viewModel.deleteTask(TaskId(100))
        viewModel.restoreTask(TaskId(100))
        advanceUntilIdle()

        then(taskRepository).should(never()).deleteTask(100)
    }

    @Test
    fun `restoreTask should bring back the task in the task lists`() = runTest {
        val collectedTaskLists = mutableListOf<List<TaskListUIModel>>()
        val collectorJob = launch { viewModel.taskLists.toList(collectedTaskLists) }
        advanceUntilIdle()
        taskListsFlow.emit(listOf(taskList(task(100), task(101))))
        advanceUntilIdle()

        viewModel.deleteTask(TaskId(100))
        runCurrent()
        viewModel.restoreTask(TaskId(100))
        runCurrent()

        assertEquals(listOf(100L, 101L), collectedTaskLists.last().single().visibleTaskIds())
        collectorJob.cancel()
    }

    @Test
    fun `updateTaskDueDate with null should update repository`() = runTest {
        viewModel.updateTaskDueDate(TaskId(100), null)
        advanceUntilIdle()

        then(taskRepository).should().updateTaskDueDate(100, null)
    }

    @Test
    fun `updateTaskDueDate with null failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.updateTaskDueDate(100, null))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTaskDueDate(TaskId(100), null)
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task due date (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Update, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `updateTaskDueDate with date should update repository with instant`() = runTest {
        val (dueDate, instant) = buildMoments()

        viewModel.updateTaskDueDate(TaskId(100), dueDate)
        advanceUntilIdle()

        then(taskRepository).should().updateTaskDueDate(100, instant)
    }

    @Test
    fun `updateTaskDueDate with date failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        val (dueDate, instant) = buildMoments()
        given(taskRepository.updateTaskDueDate(100, instant))
            .willThrow(e)

        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTaskDueDate(TaskId(100), dueDate)
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task due date (TaskId(value=100))", e)
        assertEquals(1, events.size)
        assertEquals(TaskEvent.Error.Task.Update, events.first())

        eventCollectorJob.cancel()
    }

    @Test
    fun `sync issues are notified`() = runTest {
        val events = mutableListOf<TaskEvent>()
        val collectorJob = launch(coroutineContext) {
            viewModel.eventFlow.toList(events)
        }
        advanceUntilIdle()

        syncIssuesFlow.emit(SyncIssue.ChangeRejected)
        syncIssuesFlow.emit(SyncIssue.ChangeDelayed)
        syncIssuesFlow.emit(SyncIssue.DeadlineRejected)
        advanceUntilIdle()

        assertEquals(
            listOf<TaskEvent>(
                TaskEvent.Error.Sync.ChangeRejected,
                TaskEvent.Error.Sync.ChangeDelayed,
                TaskEvent.Error.Sync.DeadlineRejected,
            ),
            events,
        )
        collectorJob.cancel()
    }

    private fun assertSuccessfulActions(vararg expected: SuccessfulAction, block: suspend () -> Unit) = runTest {
        val successfulActions = mutableListOf<SuccessfulAction>()
        val collectorJob = launch { viewModel.successfulActions.toList(successfulActions) }
        advanceUntilIdle()

        block()
        advanceUntilIdle()

        assertEquals(expected.toList(), successfulActions)
        collectorJob.cancel()
    }

    @Test
    fun `completing a task is a successful action`() = assertSuccessfulActions(SuccessfulAction.TaskCompleted) {
        given(taskRepository.toggleTaskCompletionState(100)).willReturn(true)
        viewModel.toggleTaskCompletionState(TaskId(100))
    }

    @Test
    fun `reopening a task is not a successful action`() = assertSuccessfulActions {
        given(taskRepository.toggleTaskCompletionState(100)).willReturn(false)
        viewModel.toggleTaskCompletionState(TaskId(100))
    }

    @Test
    fun `creating a list, a task and a subtask are successful actions`() = assertSuccessfulActions(
        SuccessfulAction.TaskListCreated,
        SuccessfulAction.TaskCreated,
        SuccessfulAction.TaskCreated,
    ) {
        given(taskRepository.createTaskList("list")).willReturn(1)
        given(taskRepository.createTask(1, null, "task", "", null)).willReturn(2)
        given(taskRepository.createTask(1, 2, "subtask", "", null)).willReturn(3)
        viewModel.createTaskList("list")
        viewModel.createTask(TaskListId(1), "task")
        viewModel.createSubTask(TaskListId(1), TaskId(2), "subtask")
    }

    @Test
    fun `failing to create a task is not a successful action`() = assertSuccessfulActions {
        given(taskRepository.createTask(1, null, "task", "", null)).willThrow(RuntimeException())
        viewModel.createTask(TaskListId(1), "task")
    }

    @Test
    fun `refresh is shown while tasks are fetched for the first time, and no longer once it failed`() = runTest {
        val syncResult = CompletableDeferred<Unit>()
        taskRepository.stub { onBlocking { sync(any()) } doSuspendableAnswer { syncResult.await() } }
        assertFalse(viewModel.isRefreshing.value, "Nothing is being fetched, such as when signed out")

        viewModel.enableAutoRefresh(true)
        viewModel.isRefreshing.first { it }

        syncResult.completeExceptionally(IllegalStateException("no network"))
        viewModel.isRefreshing.first { !it }

        viewModel.enableAutoRefresh(false)
    }

    @Test
    fun `refresh is no longer shown once tasks are available, while outdated ones are still being fetched`() = runTest {
        val areTasksAvailable = CompletableDeferred<Unit>()
        val syncResult = CompletableDeferred<Unit>()
        taskRepository.stub {
            onBlocking { sync(any()) } doSuspendableAnswer { invocation ->
                areTasksAvailable.await()
                invocation.getArgument<() -> Unit>(0).invoke()
                syncResult.await()
            }
        }
        viewModel.enableAutoRefresh(true)
        viewModel.isRefreshing.first { it }

        areTasksAvailable.complete(Unit)
        viewModel.isRefreshing.first { !it }

        // same when asked by the user
        viewModel.refresh()
        assertTrue(viewModel.isRefreshing.value)
        viewModel.isRefreshing.first { !it }

        assertFalse(syncResult.isCompleted)
        syncResult.complete(Unit)
        viewModel.enableAutoRefresh(false)
    }

    @Test
    fun `refresh is not shown for an automatic one once tasks were fetched`() = runTest {
        hasFetchedAllTasks.value = true
        val isSyncing = CompletableDeferred<Unit>()
        val syncResult = CompletableDeferred<Unit>()
        taskRepository.stub {
            onBlocking { sync(any()) } doSuspendableAnswer {
                isSyncing.complete(Unit)
                syncResult.await()
            }
        }

        viewModel.enableAutoRefresh(true)
        isSyncing.await()

        assertFalse(viewModel.isRefreshing.value)
        syncResult.complete(Unit)
        viewModel.enableAutoRefresh(false)
    }

    @Test
    fun `cleaning up a task list can be put off for 30 days`() = runTest {
        val oldTask = task(1).copy(dueDate = now - 40.days)
        val staleTaskIds = mutableListOf<List<TaskId>>()
        val collectorJob = launch { viewModel.taskLists.collect { staleTaskIds += it.single().staleTaskIds } }
        runCurrent()
        taskListsFlow.emit(listOf(taskList(oldTask)))
        runCurrent()
        assertEquals(listOf(TaskId(1)), staleTaskIds.last())

        viewModel.snoozeTaskCleanup(TaskListId(1))
        runCurrent()
        assertEquals(emptyList(), staleTaskIds.last())

        now += 29.days
        taskListsFlow.emit(listOf(taskList(oldTask)))
        runCurrent()
        assertEquals(emptyList(), staleTaskIds.last())

        now += 1.days
        taskListsFlow.emit(listOf(taskList(oldTask)))
        runCurrent()
        assertEquals(listOf(TaskId(1)), staleTaskIds.last())

        collectorJob.cancel()
    }

    @Test
    fun `undoing a cleanup reopens the tasks it completed`() = runTest {
        taskRepository.stub {
            onBlocking { completeTasks(listOf(1L)) }.doSuspendableAnswer { listOf(1L, 2L) }
        }

        viewModel.cleanUpTasks(listOf(TaskId(1)))
        runCurrent()
        assertEquals(listOf(TaskId(1), TaskId(2)), viewModel.cleanedUpTaskIds.value)

        viewModel.undoTaskCleanup()
        runCurrent()

        assertEquals(emptyList(), viewModel.cleanedUpTaskIds.value)
        then(taskRepository).should().reopenTasks(listOf(1L, 2L))
    }

    @Test
    fun `updateTaskDeadline should update repository`() = runTest {
        val (deadline, _) = buildMoments()
        viewModel.updateTaskDeadline(TaskId(100), deadline)
        viewModel.updateTaskDeadline(TaskId(101), null)
        advanceUntilIdle()

        then(taskRepository).should().updateTaskDeadline(100, deadline)
        then(taskRepository).should().updateTaskDeadline(101, null)
    }

    @Test
    fun `updateTaskDeadline failure when calling repository should log error`() = runTest {
        val e = mock<RuntimeException>()
        given(taskRepository.updateTaskDeadline(100, null)).willThrow(e)
        val events = mutableListOf<TaskEvent>()
        val eventCollectorJob = launch {
            viewModel.eventFlow.toList(events)
        }

        viewModel.updateTaskDeadline(TaskId(100), null)
        advanceUntilIdle()

        then(logger).should().logError("Error while updating task deadline (TaskId(value=100))", e)
        assertEquals(listOf<TaskEvent>(TaskEvent.Error.Task.Update), events)

        eventCollectorJob.cancel()
    }
}
