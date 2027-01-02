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

package net.opatry.tasks.presentation.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import net.opatry.tasks.TodoTaskPosition
import net.opatry.tasks.app.presentation.asTaskUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.data.model.TaskDataModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private fun buildMoments(dateStr: String = "2024-10-16"): Pair<LocalDate, Instant> {
    val date = LocalDate.parse(dateStr)
    val instant = LocalDateTime.parse("${date}T00:00:00").toInstant(TimeZone.UTC)
    return date to instant
}

class TaskUIModelMapperTest {

    @Test
    fun basic_properties_should_be_mapped() {
        val (date, instant) = buildMoments()

        val task = TaskDataModel(
            id = 42L,
            title = "title",
            notes = "notes",
            isCompleted = false,
            dueDate = instant,
            lastUpdateDate = instant,
            completionDate = null,
            position = "00000000000000000042",
            indent = 1,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertEquals(42L, taskUIModel.id.value)
        assertEquals("title", taskUIModel.title)
        assertEquals("notes", taskUIModel.notes)
        assertEquals(date, taskUIModel.dueDate)
        assertEquals(TodoTaskPosition.fromPosition("00000000000000000042"), taskUIModel.position)
        assertEquals(1, taskUIModel.indent)
    }

    @Test
    fun no_due_date_is_mapped_to_null() {
        val task = TaskDataModel(
            id = 42L,
            title = "title",
            dueDate = null,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertEquals(null, taskUIModel.dueDate)
    }

    @Test
    fun no_completion_date_should_throw_for_completed_task() {
        val task = TaskDataModel(
            id = 42L,
            title = "title",
            isCompleted = true,
            completionDate = null,
            lastUpdateDate = Clock.System.now(),
            position = "09999999999999999999",
            indent = 0,
            isParentTask = false,
        )

        assertFailsWith<IllegalArgumentException> {
            task.asTaskUIModel()
        }
    }

    @Test
    fun completion_date_is_mapped_to_LocalDate() {
        val completionDate = LocalDate.parse("2024-10-16")
        val instant = completionDate.atTime(12, 0).toInstant(TimeZoneContext.System.currentTimeZone())
        val task = TaskDataModel(
            id = 42L,
            title = "title",
            isCompleted = true,
            completionDate = instant,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Done>(taskUIModel)
        assertEquals(completionDate, taskUIModel.completionDate)
    }

    @Test
    fun canMoveToTop_when_not_first_task_and_not_indented_should_be_true() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000001",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertTrue(taskUIModel.canMoveToTop)
    }

    @Test
    fun canMoveToTop_when_first_task_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canMoveToTop)
    }

    @Test
    fun canMoveToTop_when_indented_task_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000001",
            indent = 1,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canMoveToTop)
    }

    @Test
    fun canIndent_when_not_already_indented_and_not_first_task_should_be_true() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000001",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertTrue(taskUIModel.canIndent)
    }

    @Test
    fun canIndent_when_first_task_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canIndent)
    }

    @Test
    fun canIndent_when_already_indented_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000001",
            indent = 1,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canIndent)
    }

    @Test
    fun canIndent_when_a_parent_task_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000001",
            indent = 0,
            isParentTask = true,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canIndent)
    }

    @Test
    fun canUnindent_when_already_indented_should_be_true() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 1,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertTrue(taskUIModel.canUnindent)
    }

    @Test
    fun canUnindent_when_first_subtask_should_be_true() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 1,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertTrue(taskUIModel.canUnindent)
    }

    @Test
    fun canUnindent_when_not_indented_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canUnindent)
    }

    @Test
    fun canCreateSubTask_for_unindented_task_should_be_true() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 0,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertTrue(taskUIModel.canCreateSubTask)
    }

    @Test
    fun canCreateSubTask_for_indented_task_should_be_false() {
        val task = TaskDataModel(
            id = 0L,
            title = "title",
            isCompleted = false,
            lastUpdateDate = Clock.System.now(),
            position = "00000000000000000000",
            indent = 1,
            isParentTask = false,
        )

        val taskUIModel = task.asTaskUIModel()

        assertIs<TaskUIModel.Todo>(taskUIModel)
        assertFalse(taskUIModel.canCreateSubTask)
    }
}