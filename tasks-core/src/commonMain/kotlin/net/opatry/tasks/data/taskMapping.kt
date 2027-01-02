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

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity

internal fun TaskList.asTaskListEntity(accountId: Long, localId: Long?, sorting: TaskListEntity.Sorting): TaskListEntity {
    return TaskListEntity(
        id = localId ?: 0,
        accountId = accountId,
        remoteId = id,
        etag = etag,
        title = title,
        lastUpdateDate = updatedDate,
        sorting = sorting,
    )
}

// TODO invert taskId & parentTaskId parameters
// Do it so that:
//  no risk of tedious conflict
//  replace call site with name=
//  ensure call site order is properly switch accordingly (/!\ IDEA "flip ','" doesn't do it for us)
internal fun Task.asTaskEntity(parentListLocalId: Long, taskLocalId: Long?, parentTaskLocalId: Long?): TaskEntity {
    return TaskEntity(
        id = taskLocalId ?: 0,
        remoteId = id,
        parentListLocalId = parentListLocalId,
        parentTaskLocalId = parentTaskLocalId,
        parentTaskRemoteId = parent,
        etag = etag,
        title = title,
        notes = notes ?: "",
        dueDate = dueDate,
        deadline = deadline.toLocalDate(),
        lastUpdateDate = updatedDate,
        completionDate = completedDate,
        isCompleted = isCompleted,
        position = position,
    )
}

/** `null` as well when it isn't a whole date, one task must not prevent others from being synced. */
internal fun Task.Deadline.toLocalDate(): LocalDate? = date?.let { LocalDate.orNull(it.year, it.month, it.day) }

internal fun LocalDate?.toDeadline() = Task.Deadline(this?.let { Task.Deadline.Date(it.year, it.month.number, it.day) })
