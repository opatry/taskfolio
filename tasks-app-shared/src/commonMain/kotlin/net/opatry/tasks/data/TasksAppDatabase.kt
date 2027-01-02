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

@Database(
    entities = [
        TaskListEntity::class,
        TaskEntity::class,
        UserEntity::class,
        PendingChangeEntity::class,
    ],
    version = 7,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // add user table
        AutoMigration(from = 2, to = 3), // add sorting column in task_list table
        AutoMigration(from = 3, to = 4), // add pending_change table
        AutoMigration(from = 4, to = 5), // add is_attempted column in pending_change table
        AutoMigration(from = 5, to = 6), // add rejection & failure columns in pending_change table
        // from 6 to 7: UniqueUserMigration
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
