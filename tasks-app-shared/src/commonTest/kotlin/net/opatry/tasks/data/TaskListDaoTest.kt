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

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import net.opatry.tasks.data.entity.UserEntity
import net.opatry.tasks.data.util.inMemoryTasksAppDatabaseBuilder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

private const val ACCOUNT_ID = 1L
private const val OTHER_ACCOUNT_ID = 2L

class TaskListDaoTest {

    private val now: Instant
        get() = Clock.System.now()

    private lateinit var db: TasksAppDatabase
    private lateinit var taskListDao: TaskListDao
    private lateinit var taskDao: TaskDao

    @BeforeTest
    fun createDb() = runTest {
        db = inMemoryTasksAppDatabaseBuilder()
            .setDriver(BundledSQLiteDriver())
            .build()
        taskListDao = db.getTaskListDao()
        taskDao = db.getTaskDao()
        db.getUserDao().insert(UserEntity(id = ACCOUNT_ID, remoteId = "account", name = "account"))
        db.getUserDao().insert(UserEntity(id = OTHER_ACCOUNT_ID, remoteId = "other", name = "other"))
    }

    @AfterTest
    fun closeDb() = db.close()

    @Test
    fun when_insert_then_GetById_should_return_the_created_task_list() = runTest {
        val entity = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "Test",
            lastUpdateDate = now,
        )

        taskListDao.insert(entity)

        val result = taskListDao.getById(1L)
        assertNotNull(result)
        assertEquals("Test", result.title)
    }

    @Test
    fun when_insertAll_local_task_lists_then_getLocalOnlyTaskLists_should_return_all_local_task_lists() = runTest {
        val items = listOf(
            TaskListEntity(
                id = 1L,
                accountId = ACCOUNT_ID,
                title = "One",
                lastUpdateDate = now,
            ),
            TaskListEntity(
                id = 2L,
                accountId = ACCOUNT_ID,
                title = "Two",
                lastUpdateDate = now,
            )
        )

        taskListDao.insertAll(items)

        val result = taskListDao.getLocalOnlyTaskLists(ACCOUNT_ID)
        assertEquals(2, result.size)
        assertEquals("One", result[0].title)
        assertEquals("Two", result[1].title)
    }

    @Test
    fun when_upsert_with_updated_title_then_getById_should_return_updated_task_list() = runTest {
        val original = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "Old",
            lastUpdateDate = now,
        )
        taskListDao.insert(original)

        taskListDao.upsert(original.copy(title = "New"))

        val result = taskListDao.getById(1L)
        assertNotNull(result)
        assertEquals("New", result.title)
    }

    @Test
    fun when_upsert_with_new_task_list_then_getById_should_return_created_task_list() = runTest {
        val entity = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "List",
            lastUpdateDate = now,
        )

        taskListDao.upsert(entity)

        val result = taskListDao.getById(1L)
        assertNotNull(result)
        assertEquals("List", result.title)
    }

    @Test
    fun when_upsertAll_then_getLocalOnlyTaskLists_should_return_updated_task_lists() = runTest {
        val items = listOf(
            TaskListEntity(
                id = 1L,
                accountId = ACCOUNT_ID,
                title = "One",
                lastUpdateDate = now,
            ),
            TaskListEntity(
                id = 2L,
                accountId = ACCOUNT_ID,
                title = "Two",
                lastUpdateDate = now,
            )
        )
        taskListDao.insertAll(items)

        val updatedTasks = items.map {
            it.copy(title = "${it.title} 2")
        }
        taskListDao.upsertAll(updatedTasks)

        val result = taskListDao.getLocalOnlyTaskLists(ACCOUNT_ID)
        assertEquals(2, result.size)
        assertEquals("One 2", result[0].title)
        assertEquals("Two 2", result[1].title)
    }

    @Test
    fun when_deleteTaskList_then_getById_should_return_null() = runTest {
        val entity = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "ToDelete",
            lastUpdateDate = now,
        )
        taskListDao.insert(entity)

        taskListDao.deleteTaskList(1L)

        val result = taskListDao.getById(1L)
        assertNull(result)
    }

    @Test
    fun when_deleteStaleTaskLists_then_should_delete_all_task_lists_not_in_the_list_of_valid_remote_ids() = runTest {
        taskListDao.insertAll(
            listOf(
                TaskListEntity(
                    id = 1L,
                    accountId = ACCOUNT_ID,
                    remoteId = "valid1",
                    title = "Keep",
                    lastUpdateDate = now,
                ),
                TaskListEntity(
                    id = 2L,
                    accountId = ACCOUNT_ID,
                    remoteId = "stale",
                    title = "Remove",
                    lastUpdateDate = now,
                )
            )
        )

        taskListDao.deleteStaleTaskLists(ACCOUNT_ID, listOf("valid1"))

        val valid = taskListDao.getByRemoteId(ACCOUNT_ID, "valid1")
        assertNotNull(valid)
        val stale = taskListDao.getByRemoteId(ACCOUNT_ID, "stale")
        assertNull(stale)
    }

    @Test
    fun when_sortTasksBy_DueDate_then_sorting_should_be_updated_to_DueDate() = runTest {
        val entity = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "Sortable",
            lastUpdateDate = now,
            sorting = TaskListEntity.Sorting.UserDefined
        )
        taskListDao.insert(entity)

        taskListDao.sortTasksBy(1L, TaskListEntity.Sorting.DueDate)

        val result = taskListDao.getById(1L)
        assertNotNull(result)
        assertEquals(TaskListEntity.Sorting.DueDate, result.sorting)
    }

    @Test
    fun when_sortTasksBy_UserDefined_then_sorting_should_be_updated_to_UserDefined() = runTest {
        val entity = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "Sortable",
            lastUpdateDate = now,
            sorting = TaskListEntity.Sorting.DueDate
        )
        taskListDao.insert(entity)

        taskListDao.sortTasksBy(1L, TaskListEntity.Sorting.UserDefined)

        val result = taskListDao.getById(1L)
        assertNotNull(result)
        assertEquals(TaskListEntity.Sorting.UserDefined, result.sorting)
    }

    @Test
    fun when_getAllAsFlow_then_should_emit_value_for_new_task_lists_when_collecting() = runTest {
        val entity = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "List",
            lastUpdateDate = now,
        )
        taskListDao.insert(entity)

        val result = taskListDao.getAllAsFlow(ACCOUNT_ID).first()
        assertEquals(1, result.size)
        assertEquals("List", result[0].title)
    }

    @Test
    fun when_getAllTaskListsWithTasksAsFlow_then_should_return_task_lists_with_tasks_in_order() = runTest {
        val taskList1 = TaskListEntity(
            id = 1L,
            accountId = ACCOUNT_ID,
            title = "List 1",
            lastUpdateDate = now
        )
        val taskList2 = TaskListEntity(
            id = 2L,
            accountId = ACCOUNT_ID,
            title = "List 2",
            lastUpdateDate = now
        )
        val task1 = TaskEntity(
            id = 1L,
            parentListLocalId = 1L,
            title = "Task 1",
            lastUpdateDate = now,
            position = "00000000000000000000"
        )
        val task2 = TaskEntity(
            id = 2L,
            parentListLocalId = 1L,
            title = "Task 2",
            lastUpdateDate = now,
            position = "00000000000000000001"
        )
        taskListDao.insertAll(listOf(taskList1, taskList2))
        taskDao.insertAll(listOf(task1, task2))

        val result = taskListDao.getAllTaskListsWithTasksAsFlow(ACCOUNT_ID).first()

        assertEquals(2, result.size)
        val tasks1 = result[taskList1]
        assertNotNull(tasks1)
        assertEquals(listOf(1L, 2L), tasks1.map(TaskEntity::id))
        assertEquals(listOf("Task 1", "Task 2"), tasks1.map(TaskEntity::title))
        val tasks2 = result[taskList2]
        assertNotNull(tasks2)
        assertEquals(emptyList(), tasks2)
    }

    @Test
    fun when_deleteStaleTaskLists_then_should_keep_task_lists_of_other_accounts() = runTest {
        val taskList = TaskListEntity(accountId = ACCOUNT_ID, remoteId = "remote", title = "List", lastUpdateDate = now)
        taskListDao.insertAll(listOf(taskList, taskList.copy(accountId = OTHER_ACCOUNT_ID)))

        taskListDao.deleteStaleTaskLists(ACCOUNT_ID, emptyList())

        assertNull(taskListDao.getByRemoteId(ACCOUNT_ID, "remote"))
        assertNotNull(taskListDao.getByRemoteId(OTHER_ACCOUNT_ID, "remote"))
    }
}
