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

package net.opatry.tasks.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/**
 * A local change not sent to Google Tasks yet.
 *
 * Changes are sent one by one, in the order they were made. They hold all they need to be sent, because the task or the
 * task list might have been changed again, or deleted, in the meantime.
 * Remote ids are missing for what isn't created remotely yet, they are filled in once it is.
 *
 * @property id Defines the order of changes.
 * @property accountId The [UserEntity] whose account it must be sent to. The task list might not exist anymore to tell it.
 * @property date When the user made the change.
 * @property taskListLocalId The task list being changed, or the one of the task before the change.
 * @property parentTaskLocalId For [Type.CreateTask] & [Type.MoveTask], `null` for a top level task.
 * @property previousTaskLocalId For [Type.MoveTask], `null` to put the task first.
 * @property destinationTaskListLocalId For [Type.MoveTask], `null` if the task stays in the same task list.
 * @property title New title of the task or task list, along with [notes], [dueDate] & [deadline] for a task.
 * @property baseTitle Title before the change, along with [baseNotes], [baseDueDate] & [baseDeadline], to detect it was also changed remotely.
 * @property isCompleted For [Type.SetTaskCompletion].
 * @property isAttempted For [Type.CreateTaskList] & [Type.CreateTask], it was already sent but the outcome is unknown.
 * It might exist remotely, with the exact same content.
 * @property isRejected Refused by Google Tasks, it's only sent again along with a newer content.
 * @property failureCount How many times Google Tasks failed to apply it.
 * @property nextAttemptDate When to send it again after too many failures.
 */
@Entity(
    tableName = "pending_change",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["account_id"])],
)
data class PendingChangeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "type")
    val type: Type,
    @ColumnInfo(name = "date")
    val date: Instant,
    @ColumnInfo(name = "task_list_local_id")
    val taskListLocalId: Long,
    @ColumnInfo(name = "task_list_remote_id")
    val taskListRemoteId: String? = null,
    @ColumnInfo(name = "task_local_id")
    val taskLocalId: Long? = null,
    @ColumnInfo(name = "task_remote_id")
    val taskRemoteId: String? = null,
    @ColumnInfo(name = "parent_task_local_id")
    val parentTaskLocalId: Long? = null,
    @ColumnInfo(name = "parent_task_remote_id")
    val parentTaskRemoteId: String? = null,
    @ColumnInfo(name = "previous_task_local_id")
    val previousTaskLocalId: Long? = null,
    @ColumnInfo(name = "previous_task_remote_id")
    val previousTaskRemoteId: String? = null,
    @ColumnInfo(name = "destination_task_list_local_id")
    val destinationTaskListLocalId: Long? = null,
    @ColumnInfo(name = "destination_task_list_remote_id")
    val destinationTaskListRemoteId: String? = null,
    @ColumnInfo(name = "title", defaultValue = "")
    val title: String = "",
    @ColumnInfo(name = "notes", defaultValue = "")
    val notes: String = "",
    @ColumnInfo(name = "due_date")
    val dueDate: Instant? = null,
    @ColumnInfo(name = "deadline")
    val deadline: LocalDate? = null,
    @ColumnInfo(name = "base_title", defaultValue = "")
    val baseTitle: String = "",
    @ColumnInfo(name = "base_notes", defaultValue = "")
    val baseNotes: String = "",
    @ColumnInfo(name = "base_due_date")
    val baseDueDate: Instant? = null,
    @ColumnInfo(name = "base_deadline")
    val baseDeadline: LocalDate? = null,
    @ColumnInfo(name = "is_completed", defaultValue = "0")
    val isCompleted: Boolean = false,
    @ColumnInfo(name = "is_attempted", defaultValue = "0")
    val isAttempted: Boolean = false,
    @ColumnInfo(name = "is_rejected", defaultValue = "0")
    val isRejected: Boolean = false,
    @ColumnInfo(name = "failure_count", defaultValue = "0")
    val failureCount: Int = 0,
    @ColumnInfo(name = "next_attempt_date")
    val nextAttemptDate: Instant? = null,
) {
    enum class Type {
        CreateTaskList,
        RenameTaskList,
        DeleteTaskList,
        CreateTask,
        EditTask,
        SetTaskCompletion,
        MoveTask,
        DeleteTask,
    }
}
