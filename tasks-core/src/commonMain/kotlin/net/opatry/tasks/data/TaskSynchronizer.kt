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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import net.opatry.google.tasks.TaskListsApi
import net.opatry.google.tasks.TasksApi
import net.opatry.google.tasks.listAll
import net.opatry.google.tasks.model.Task
import net.opatry.google.tasks.model.TaskList
import net.opatry.tasks.data.entity.TaskListEntity

/** Sorts tasks so that a parent task always comes before its subtasks, API doesn't guarantee any order. */
private fun List<Task>.parentsFirst(): List<Task> {
    val taskIds = map(Task::id).toSet()
    val tasksByParent = groupBy { task -> task.parent?.takeIf(taskIds::contains) }
    fun flatten(parentId: String?): List<Task> = tasksByParent[parentId].orEmpty().flatMap { listOf(it) + flatten(it.id) }
    return flatten(null)
}

/** Reconciles local data with Google Tasks. */
class TaskSynchronizer(
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val taskListsApi: TaskListsApi,
    private val tasksApi: TasksApi,
) {
    suspend fun sync() {
        val taskListIds = mutableMapOf<Long, String>()
        val remoteTaskLists = withContext(Dispatchers.IO) {
            try {
                taskListsApi.listAll()
            } catch (_: Exception) {
                null
            }
        }

        if (remoteTaskLists == null) {
            // most likely not internet, can't fetch data, nothing to sync
            return
        }

        remoteTaskLists.onEach { remoteTaskList ->
            // FIXME suboptimal
            //  - check stale ones in DB and remove them if not only local
            //  - check no update, and ignore/filter
            //  - check new ones
            //  - etc.
            val existingEntity = taskListDao.getByRemoteId(remoteTaskList.id)
            val updatedEntity = remoteTaskList.asTaskListEntity(existingEntity?.id, existingEntity?.sorting ?: TaskListEntity.Sorting.UserDefined)
            val finalLocalId = taskListDao.upsert(updatedEntity)
            taskListIds[finalLocalId] = remoteTaskList.id
        }
        taskListDao.deleteStaleTaskLists(remoteTaskLists.map(TaskList::id))
        taskListDao.getLocalOnlyTaskLists().onEach { localTaskList ->
            val remoteTaskList = withContext(Dispatchers.IO) {
                try {
                    taskListsApi.insert(TaskList(localTaskList.title))
                } catch (_: Exception) {
                    null
                }
            }
            if (remoteTaskList != null) {
                taskListDao.upsert(remoteTaskList.asTaskListEntity(localTaskList.id, localTaskList.sorting))
            }
        }
        var firstFailure: Exception? = null
        taskListIds.forEach { (localListId, remoteListId) ->
            // TODO deal with showDeleted, showHidden, etc.
            // TODO updatedMin could be used to filter out unchanged tasks since last sync
            //  /!\ this would impact the deleteStaleTasks logic
            val remoteTasks = try {
                withContext(Dispatchers.IO) {
                    tasksApi.listAll(remoteListId, showHidden = true, showCompleted = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // don't prevent other lists from being synced
                firstFailure = firstFailure ?: e
                return@forEach
            }
            remoteTasks.parentsFirst().onEach { remoteTask ->
                val existingEntity = taskDao.getByRemoteId(remoteTask.id)
                val parentTaskEntity = remoteTask.parent?.let { taskDao.getByRemoteId(it) }
                taskDao.upsert(remoteTask.asTaskEntity(localListId, existingEntity?.id, parentTaskEntity?.id))
            }
            taskDao.deleteStaleTasks(localListId, remoteTasks.map(Task::id))
            taskDao.getLocalOnlyTasks(localListId).onEach { localTask ->
                val remoteTask = withContext(Dispatchers.IO) {
                    try {
                        tasksApi.insert(remoteListId, localTask.asTask())
                    } catch (_: Exception) {
                        null
                    }
                }
                if (remoteTask != null) {
                    val parentTaskEntity = remoteTask.parent?.let { taskDao.getByRemoteId(it) }
                    taskDao.upsert(remoteTask.asTaskEntity(localListId, localTask.id, parentTaskEntity?.id))
                }
            }
        }
        firstFailure?.let { throw it }
    }
}
