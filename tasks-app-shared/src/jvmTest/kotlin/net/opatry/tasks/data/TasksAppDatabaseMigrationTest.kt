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
import androidx.sqlite.SQLiteConnection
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

private const val LATEST_VERSION = 8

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

        migrationTestHelper.runMigrationsAndValidate(LATEST_VERSION, listOf(UniqueUserMigration, AccountOwnershipMigration)).use { connection ->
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

    private fun SQLiteConnection.queryAll(query: String): List<List<String?>> = prepare(query).use { statement ->
        buildList {
            while (statement.step()) {
                add(List(statement.getColumnCount()) { if (statement.isNull(it)) null else statement.getText(it) })
            }
        }
    }

    /**
     * Migrates a task list, its task and a pending change along with [users].
     *
     * @return the remote id of their owner.
     */
    private fun migrateOwner(vararg users: String): String? {
        migrationTestHelper.createDatabase(7).use { connection ->
            users.forEach { connection.execSQL("INSERT INTO user (id, remote_id, name, is_signed_in) VALUES ($it)") }
            connection.execSQL(
                "INSERT INTO task_list (local_id, remote_id, etag, title, update_date, sorting) " +
                        "VALUES (3, 'r3', 'e3', 'list', '2025-01-01T00:00:00Z', 'Title')"
            )
            connection.execSQL(
                "INSERT INTO task (local_id, parent_list_local_id, title, update_date, is_completed, position) " +
                        "VALUES (7, 3, 'task', '2025-01-01T00:00:00Z', 0, '00000000000000000000')"
            )
            connection.execSQL(
                "INSERT INTO pending_change (id, type, date, task_list_local_id, task_local_id, title, failure_count) " +
                        "VALUES (5, 'EditTask', '2025-01-01T00:00:00Z', 3, 7, 'edited', 2)"
            )
        }
        return migrationTestHelper.runMigrationsAndValidate(8, listOf(AccountOwnershipMigration)).use { connection ->
            val owners = connection.queryAll("SELECT id, remote_id FROM user WHERE is_active = 1")
            val (ownerId, ownerRemoteId) = owners.single()
            assertEquals(
                listOf(listOf("3", ownerId, "r3", "e3", "list", "2025-01-01T00:00:00Z", "Title")),
                connection.queryAll("SELECT local_id, account_id, remote_id, etag, title, update_date, sorting FROM task_list"),
            )
            assertEquals(listOf(listOf<String?>("3", "task")), connection.queryAll("SELECT parent_list_local_id, title FROM task"))
            assertEquals(
                listOf(listOf("5", ownerId, "EditTask", "3", "7", "edited", "2")),
                connection.queryAll("SELECT id, account_id, type, task_list_local_id, task_local_id, title, failure_count FROM pending_change"),
            )
            ownerRemoteId
        }
    }

    @Test
    fun `migration from 7 to 8 gives data to the signed in user`() {
        assertEquals("a", migrateOwner("1, NULL, '', 0", "2, 'a', 'signed in', 1", "3, 'b', 'newer', 0"))
    }

    @Test
    fun `migration from 7 to 8 gives data to the last known account when signed out`() {
        assertEquals("b", migrateOwner("1, 'a', 'older', 0", "2, 'b', 'newer', 0", "3, NULL, '', 0"))
    }

    @Test
    fun `migration from 7 to 8 gives data to the local user when never signed in`() {
        assertEquals(null, migrateOwner("1, NULL, '', 0"))
    }

    @Test
    fun `migration from 7 to 8 creates the local user when data has no possible owner`() {
        assertEquals(null, migrateOwner())
    }

    @Test
    fun `migration from 7 to 8 creates no user when there is no data`() {
        migrationTestHelper.createDatabase(7).close()

        migrationTestHelper.runMigrationsAndValidate(8, listOf(AccountOwnershipMigration)).use { connection ->
            assertEquals(emptyList(), connection.queryAll("SELECT id FROM user"))
        }
    }

    @Test
    fun `migration from 7 to 8 merges task lists with the same remote id`() {
        migrationTestHelper.createDatabase(7).use { connection ->
            connection.execSQL(
                "INSERT INTO task_list (local_id, remote_id, title, update_date) VALUES " +
                        "(1, 'r', 'kept', ''), (2, 'r', 'duplicate', ''), (3, NULL, 'local', ''), (4, NULL, 'other local', '')"
            )
            connection.execSQL(
                "INSERT INTO task (local_id, parent_list_local_id, title, update_date, is_completed, position) VALUES " +
                        "(1, 1, '', '', 0, ''), (2, 2, '', '', 0, ''), (3, 3, '', '', 0, ''), (4, 9, 'without list', '', 0, '')"
            )
            connection.execSQL(
                "INSERT INTO pending_change (type, date, task_list_local_id, destination_task_list_local_id) VALUES " +
                        "('MoveTask', '', 3, 2), ('CreateTask', '', 2, NULL), ('DeleteTaskList', '', 9, NULL)"
            )
        }

        migrationTestHelper.runMigrationsAndValidate(8, listOf(AccountOwnershipMigration)).use { connection ->
            assertEquals(listOf("1", "3", "4"), connection.queryAll("SELECT local_id FROM task_list ORDER BY local_id").flatten())
            assertEquals(listOf("1", "1", "3", "9"), connection.queryAll("SELECT parent_list_local_id FROM task ORDER BY local_id").flatten())
            assertEquals(
                listOf(listOf("3", "1"), listOf("1", null), listOf("9", null)),
                connection.queryAll("SELECT task_list_local_id, destination_task_list_local_id FROM pending_change ORDER BY id"),
            )
        }
    }

    @Test
    fun `migration from 7 to 8 never gives the id of a deleted task list to a new one`() {
        migrationTestHelper.createDatabase(7).use { connection ->
            connection.execSQL("INSERT INTO task_list (local_id, title, update_date) VALUES (1, 'kept', ''), (8, 'deleted', '')")
            connection.execSQL("DELETE FROM task_list WHERE local_id = 8")
        }

        migrationTestHelper.runMigrationsAndValidate(8, listOf(AccountOwnershipMigration)).use { connection ->
            connection.execSQL("INSERT INTO task_list (account_id, title, update_date) VALUES ((SELECT id FROM user), 'new', '')")
            assertEquals(listOf("1", "9"), connection.queryAll("SELECT local_id FROM task_list ORDER BY local_id").flatten())
        }
    }

    @Test
    fun `migration from 8 to 9 keeps tasks and changes to send, without any deadline`() {
        migrationTestHelper.createDatabase(8).use { connection ->
            connection.execSQL(
                "INSERT INTO task (local_id, parent_list_local_id, title, update_date, is_completed, position) VALUES (1, 1, 'task', '', 0, '')"
            )
            connection.execSQL(
                "INSERT INTO pending_change (account_id, type, date, task_list_local_id, title, task_local_id) " +
                        "VALUES (1, 'EditTask', '', 1, 'edited', 1)"
            )
        }

        migrationTestHelper.runMigrationsAndValidate(9).use { connection ->
            assertEquals(listOf(listOf("task", null)), connection.queryAll("SELECT title, deadline FROM task"))
            assertEquals(
                listOf(listOf("edited", null, null)),
                connection.queryAll("SELECT title, deadline, base_deadline FROM pending_change"),
            )
        }
    }
}
