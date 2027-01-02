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

package net.opatry.tasks.data

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.datetime.LocalDate
import net.opatry.tasks.data.entity.PendingChangeEntity
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import net.opatry.tasks.data.entity.UserEntity
import kotlin.time.Instant


object Converters {
    @TypeConverter
    fun instantFromString(value: String?): Instant? = value?.let(Instant::parse)

    @TypeConverter
    fun instantToString(instant: Instant?): String? = instant?.toString()

    @TypeConverter
    fun localDateFromString(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter
    fun localDateToString(date: LocalDate?): String? = date?.toString()

    @TypeConverter
    fun sortingFromString(value: String?): TaskListEntity.Sorting? = value?.let(TaskListEntity.Sorting::valueOf)

    @TypeConverter
    fun sortingToString(sorting: TaskListEntity.Sorting?): String? = sorting?.name

    @TypeConverter
    fun pendingChangeTypeFromString(value: String?): PendingChangeEntity.Type? = value?.let(PendingChangeEntity.Type::valueOf)

    @TypeConverter
    fun pendingChangeTypeToString(type: PendingChangeEntity.Type?): String? = type?.name
}

/** Each sign in used to add a user, even for a known account. Keeps the signed in one, or the newest one. */
val UniqueUserMigration = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            DELETE FROM user WHERE EXISTS (
                SELECT 1 FROM user AS kept
                WHERE kept.remote_id = user.remote_id
                    AND (kept.is_signed_in > user.is_signed_in OR (kept.is_signed_in = user.is_signed_in AND kept.id > user.id))
            )
            """.trimIndent()
        )
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_user_remote_id` ON `user` (`remote_id`)")
    }
}

/**
 * Task lists and pending changes didn't belong to any account. Gives all of them to the signed in one.
 * When signed out, it's the last one known. The local user is the owner when there was never any.
 */
val AccountOwnershipMigration = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.assignActiveUser()
        connection.mergeDuplicatedTaskLists()
        connection.addOwnerToTaskLists()
        connection.addOwnerToPendingChanges()
    }

    private fun SQLiteConnection.assignActiveUser() {
        execSQL("ALTER TABLE `user` ADD COLUMN `is_active` INTEGER NOT NULL DEFAULT 0")
        execSQL(
            """
            INSERT INTO user (name, is_signed_in)
            SELECT '', 0
            WHERE NOT EXISTS (SELECT 1 FROM user)
                AND (EXISTS (SELECT 1 FROM task_list) OR EXISTS (SELECT 1 FROM pending_change))
            """.trimIndent()
        )
        execSQL(
            """
            UPDATE user SET is_active = 1 WHERE id = (
                SELECT id FROM user ORDER BY is_signed_in DESC, remote_id IS NOT NULL DESC, id DESC LIMIT 1
            )
            """.trimIndent()
        )
    }

    /** Nothing prevented it so far, contrary to the new table. */
    private fun SQLiteConnection.mergeDuplicatedTaskLists() {
        listOf("task.parent_list_local_id", "pending_change.task_list_local_id", "pending_change.destination_task_list_local_id")
            .map { it.split('.') }
            .forEach { (table, column) ->
                execSQL(
                    """
                    UPDATE $table SET $column = (
                        SELECT MIN(kept.local_id) FROM task_list AS kept
                        JOIN task_list AS duplicate ON duplicate.remote_id = kept.remote_id
                        WHERE duplicate.local_id = $table.$column
                    )
                    WHERE $column IN (SELECT local_id FROM task_list WHERE remote_id IS NOT NULL)
                    """.trimIndent()
                )
            }
        execSQL(
            """
            DELETE FROM task_list
            WHERE remote_id IS NOT NULL AND local_id NOT IN (SELECT MIN(local_id) FROM task_list GROUP BY remote_id)
            """.trimIndent()
        )
    }

    private fun SQLiteConnection.addOwnerToTaskLists() {
        execSQL(
            "CREATE TABLE `_new_task_list` (`local_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `account_id` INTEGER NOT NULL, " +
                    "`remote_id` TEXT, `etag` TEXT NOT NULL DEFAULT '', `title` TEXT NOT NULL, `update_date` TEXT NOT NULL, " +
                    "`sorting` TEXT NOT NULL DEFAULT 'UserDefined', " +
                    "FOREIGN KEY(`account_id`) REFERENCES `user`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        val columns = "local_id, remote_id, etag, title, update_date, sorting"
        execSQL(
            "INSERT INTO _new_task_list (account_id, $columns) " +
                    "SELECT (SELECT id FROM user WHERE is_active = 1), $columns FROM task_list"
        )
        // a widget might still refer to a deleted task list, its id must not be given to a new one
        execSQL("DELETE FROM sqlite_sequence WHERE name = '_new_task_list'")
        execSQL("INSERT INTO sqlite_sequence (name, seq) SELECT '_new_task_list', seq FROM sqlite_sequence WHERE name = 'task_list'")
        execSQL("DROP TABLE task_list")
        execSQL("ALTER TABLE _new_task_list RENAME TO task_list")
        execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_task_list_account_id_remote_id` ON `task_list` (`account_id`, `remote_id`)")
    }

    private fun SQLiteConnection.addOwnerToPendingChanges() {
        execSQL(
            "CREATE TABLE `_new_pending_change` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `account_id` INTEGER NOT NULL, " +
                    "`type` TEXT NOT NULL, `date` TEXT NOT NULL, `task_list_local_id` INTEGER NOT NULL, `task_list_remote_id` TEXT, " +
                    "`task_local_id` INTEGER, `task_remote_id` TEXT, `parent_task_local_id` INTEGER, `parent_task_remote_id` TEXT, " +
                    "`previous_task_local_id` INTEGER, `previous_task_remote_id` TEXT, " +
                    "`destination_task_list_local_id` INTEGER, `destination_task_list_remote_id` TEXT, " +
                    "`title` TEXT NOT NULL DEFAULT '', `notes` TEXT NOT NULL DEFAULT '', `due_date` TEXT, " +
                    "`base_title` TEXT NOT NULL DEFAULT '', `base_notes` TEXT NOT NULL DEFAULT '', `base_due_date` TEXT, " +
                    "`is_completed` INTEGER NOT NULL DEFAULT 0, `is_attempted` INTEGER NOT NULL DEFAULT 0, " +
                    "`is_rejected` INTEGER NOT NULL DEFAULT 0, `failure_count` INTEGER NOT NULL DEFAULT 0, `next_attempt_date` TEXT, " +
                    "FOREIGN KEY(`account_id`) REFERENCES `user`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        val columns = "id, type, date, task_list_local_id, task_list_remote_id, task_local_id, task_remote_id, " +
                "parent_task_local_id, parent_task_remote_id, previous_task_local_id, previous_task_remote_id, " +
                "destination_task_list_local_id, destination_task_list_remote_id, title, notes, due_date, " +
                "base_title, base_notes, base_due_date, is_completed, is_attempted, is_rejected, failure_count, next_attempt_date"
        execSQL(
            "INSERT INTO _new_pending_change (account_id, $columns) " +
                    "SELECT (SELECT id FROM user WHERE is_active = 1), $columns FROM pending_change"
        )
        execSQL("DROP TABLE pending_change")
        execSQL("ALTER TABLE _new_pending_change RENAME TO pending_change")
        execSQL("CREATE INDEX IF NOT EXISTS `index_pending_change_account_id` ON `pending_change` (`account_id`)")
    }
}

@Database(
    entities = [
        TaskListEntity::class,
        TaskEntity::class,
        UserEntity::class,
        PendingChangeEntity::class,
    ],
    version = 9,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // add user table
        AutoMigration(from = 2, to = 3), // add sorting column in task_list table
        AutoMigration(from = 3, to = 4), // add pending_change table
        AutoMigration(from = 4, to = 5), // add is_attempted column in pending_change table
        AutoMigration(from = 5, to = 6), // add rejection & failure columns in pending_change table
        // from 6 to 7: UniqueUserMigration
        // from 7 to 8: AccountOwnershipMigration
        AutoMigration(from = 8, to = 9), // add deadline columns in task & pending_change tables
    ],
)
@ConstructedBy(TasksAppDatabaseConstructor::class)
@TypeConverters(Converters::class)
abstract class TasksAppDatabase : RoomDatabase() {
    abstract fun getTaskListDao(): TaskListDao
    abstract fun getTaskDao(): TaskDao
    abstract fun getUserDao(): UserDao
    abstract fun getPendingChangeDao(): PendingChangeDao
}

// The Room compiler generates the `actual` implementations.
expect object TasksAppDatabaseConstructor : RoomDatabaseConstructor<TasksAppDatabase> {
    override fun initialize(): TasksAppDatabase
}
