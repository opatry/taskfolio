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

package net.opatry.tasks.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.development.DevDataGenerator
import net.opatry.tasks.app.development.SpecialCase
import net.opatry.tasks.app.presentation.TaskCleanupSnoozeStorage
import net.opatry.tasks.data.model.staleTaskIds
import net.opatry.tasks.data.util.runTaskRepositoryTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

private object NoSnoozes : TaskCleanupSnoozeStorage {
    override val snoozeDates: Flow<Map<Long, LocalDate>> = flowOf(emptyMap())
    override suspend fun snooze(taskListId: Long, date: LocalDate) = Unit
    override suspend fun clear() = Unit
}

private fun generator(repository: TaskRepository) = DevDataGenerator(repository, NoSnoozes, NowProvider(Clock.System::now))

class DevDataGeneratorTest {
    @Test
    fun an_over_indented_list_reaches_the_asked_depth() = runTaskRepositoryTest { repository ->
        generator(repository).generateOverIndentedList(depth = 3)

        val tasks = repository.getTaskLists().first().single().tasks
        assertEquals(listOf(0, 1, 2, 3), tasks.map { it.indent })
    }

    @Test
    fun stale_tasks_are_offered_for_cleanup() = runTaskRepositoryTest { repository ->
        generator(repository).generate(SpecialCase.StaleTasks)

        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        assertEquals(3, repository.getTaskLists().first().single().staleTaskIds(today).size)
    }

    @Test
    fun only_generated_lists_are_deleted() = runTaskRepositoryTest { repository ->
        repository.createTaskList("Groceries")
        val generator = generator(repository)
        SpecialCase.entries.filterNot { it == SpecialCase.HugeList }.forEach { generator.generate(it) }

        generator.deleteGeneratedLists()

        assertEquals(listOf("Groceries"), repository.getTaskLists().first().map { it.title })
    }
}
