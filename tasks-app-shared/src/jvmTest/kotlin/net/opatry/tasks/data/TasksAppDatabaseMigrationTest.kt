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

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import org.junit.Rule
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.io.path.deleteIfExists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val LATEST_VERSION = 7

class TasksAppDatabaseMigrationTest {
    private val databasePath = Files.createTempFile("tasks", ".db").also { it.deleteIfExists() }

    @get:Rule
    val migrationTestHelper = MigrationTestHelper(
        schemaDirectoryPath = Path("schemas"),
        databasePath = databasePath,
        driver = BundledSQLiteDriver(),
        databaseClass = TasksAppDatabase::class,
    )

    @AfterTest
    fun tearDown() {
        databasePath.deleteIfExists()
    }

    @Test
    fun `migration from 3 to 4 keeps data and adds pending changes`() {
        migrationTestHelper.createDatabase(3).use { connection ->
            connection.execSQL("INSERT INTO task_list (local_id, title, update_date) VALUES (1, 'list', '2025-01-01T00:00:00Z')")
            connection.execSQL(
                "INSERT INTO task (local_id, parent_list_local_id, title, update_date, is_completed, position) " +
                        "VALUES (7, 1, 'task', '2025-01-01T00:00:00Z', 0, '00000000000000000000')"
            )
        }

        migrationTestHelper.runMigrationsAndValidate(4).use { connection ->
            connection.prepare("SELECT title FROM task WHERE local_id = 7").use { statement ->
                assertTrue(statement.step())
                assertEquals("task", statement.getText(0))
            }
            connection.prepare("SELECT COUNT(*) FROM pending_change").use { statement ->
                assertTrue(statement.step())
                assertEquals(0, statement.getLong(0))
            }
        }
    }

    @Test
    fun `migration from 4 to latest keeps pending changes`() {
        migrationTestHelper.createDatabase(4).use { connection ->
            connection.execSQL("INSERT INTO pending_change (type, date, task_list_local_id, title) VALUES ('CreateTask', '2025-01-01T00:00:00Z', 1, 'task')")
        }

        migrationTestHelper.runMigrationsAndValidate(LATEST_VERSION, listOf(UniqueUserMigration)).use { connection ->
            connection.prepare("SELECT title, is_attempted FROM pending_change").use { statement ->
                assertTrue(statement.step())
                assertEquals("task", statement.getText(0))
                assertEquals(0, statement.getLong(1))
            }
        }
    }

    private fun migrateUsers(vararg values: String): List<Long> {
        migrationTestHelper.createDatabase(6).use { connection ->
            values.forEach { connection.execSQL("INSERT INTO user (id, remote_id, name, is_signed_in) VALUES ($it)") }
        }
        return migrationTestHelper.runMigrationsAndValidate(7, listOf(UniqueUserMigration)).use { connection ->
            connection.prepare("SELECT id FROM user ORDER BY id").use { statement ->
                buildList { while (statement.step()) add(statement.getLong(0)) }
            }
        }
    }

    @Test
    fun `migration from 6 to 7 keeps the signed in user of each account`() {
        val userIds = migrateUsers("1, 'a', 'old', 0", "2, 'a', 'signed in', 1", "3, 'a', 'newer', 0", "4, 'b', 'other', 0")

        assertEquals(listOf(2L, 4L), userIds)
    }

    @Test
    fun `migration from 6 to 7 keeps the newest user of each account when signed out`() {
        val userIds = migrateUsers("1, 'a', 'old', 0", "2, 'b', 'other', 0", "3, 'a', 'newest', 0")

        assertEquals(listOf(2L, 3L), userIds)
    }

    @Test
    fun `migration from 6 to 7 keeps the user who never signed in`() {
        val userIds = migrateUsers("1, NULL, '', 0", "2, 'a', 'name', 1")

        assertEquals(listOf(1L, 2L), userIds)
    }
}
