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

package net.opatry.tasks.data

import net.opatry.tasks.data.entity.PendingChangeEntity
import net.opatry.tasks.data.entity.PendingChangeEntity.Type
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class PendingChangesTest {
    private fun change(id: Long, type: Type, taskId: Long, parentId: Long? = null, previousId: Long? = null) = PendingChangeEntity(
        id = id,
        accountId = 1,
        type = type,
        date = Instant.fromEpochSeconds(id),
        taskListLocalId = 1,
        taskLocalId = taskId,
        parentTaskLocalId = parentId,
        previousTaskLocalId = previousId,
    )

    private fun uselessChangeIds(vararg changes: PendingChangeEntity) = changes.toList().findUselessChanges().map { it.id }

    @Test
    fun `all changes of a task created then deleted are useless`() {
        assertEquals(
            listOf(1L, 3L, 4L),
            uselessChangeIds(
                change(1, Type.CreateTask, taskId = 1),
                change(2, Type.CreateTask, taskId = 2),
                change(3, Type.SetTaskCompletion, taskId = 1),
                change(4, Type.DeleteTask, taskId = 1),
            )
        )
    }

    @Test
    fun `changes of a created then deleted task are needed when another task relies on it`() {
        assertEquals(
            emptyList(),
            uselessChangeIds(
                change(1, Type.CreateTask, taskId = 1),
                change(2, Type.MoveTask, taskId = 2, previousId = 1),
                change(3, Type.DeleteTask, taskId = 1),
            )
        )
        assertEquals(
            emptyList(),
            uselessChangeIds(
                change(1, Type.CreateTask, taskId = 1),
                change(2, Type.CreateTask, taskId = 2, parentId = 1),
                change(3, Type.DeleteTask, taskId = 1),
            )
        )
    }

    @Test
    fun `only edits are useless for an existing task being deleted`() {
        assertEquals(
            listOf(1L),
            uselessChangeIds(
                change(1, Type.EditTask, taskId = 1),
                change(2, Type.MoveTask, taskId = 1),
                change(3, Type.EditTask, taskId = 2),
                change(4, Type.DeleteTask, taskId = 1),
            )
        )
    }
}
