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

package net.opatry.tasks.data.util

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.PendingChangeRecorder
import net.opatry.tasks.data.RoomTransactionRunner
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.TaskSynchronizer
import net.opatry.tasks.data.TasksAppDatabase
import net.opatry.tasks.data.entity.UserEntity
import kotlin.time.Clock

internal suspend fun TaskRepository.printTaskTree() {
    getTaskLists().firstOrNull()?.let { taskLists ->
        if (taskLists.isEmpty()) {
            println("No task lists found.")
            return
        }
        for (taskList in taskLists) {
            println("- ${taskList.title} (#${taskList.tasks.count()})")
            taskList.tasks.forEach { task ->
                val tabs = "  ".repeat(task.indent + 1)
                println("$tabs- ${task.title} (@{${task.position}} >[${task.indent}])")
            }
        }
    } ?: println("Task lists not ready.")
}

internal fun runTaskRepositoryTest(
    connection: InMemoryGoogleTasks.Connection = InMemoryGoogleTasks().connect(),
    clock: Clock = Clock.System,
    test: suspend TestScope.(TaskRepository) -> Unit
) = runDatabaseTest { db ->
    val repository = createTaskRepository(db, SingleAccountConnector(connection), clock)
    try {
        test(repository)
    } catch (e: AssertionError) {
        repository.printTaskTree()
        throw e
    }
}

/** Runs [test] with a signed in user. */
internal fun runDatabaseTest(test: suspend TestScope.(TasksAppDatabase) -> Unit) = runTest {
    val db = inMemoryTasksAppDatabaseBuilder()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(backgroundScope.coroutineContext)
        .build()
    db.getUserDao().setSignedInUser(UserEntity(remoteId = "account", name = "account"))

    try {
        test(db)
    } finally {
        db.close()
    }
}

internal fun createTaskRepository(
    db: TasksAppDatabase,
    accountConnector: AccountConnector,
    clock: Clock = Clock.System,
    logger: Logger = RecordingLogger(),
): TaskRepository {
    val pendingChangeRecorder = PendingChangeRecorder(db.getTaskListDao(), db.getTaskDao(), db.getPendingChangeDao())
    val transactionRunner = RoomTransactionRunner(db)
    return TaskRepository(
        db.getUserDao(),
        db.getTaskListDao(),
        db.getTaskDao(),
        pendingChangeRecorder,
        transactionRunner,
        NowProvider(clock::now),
        TaskSynchronizer(
            logger,
            db.getUserDao(),
            db.getTaskListDao(),
            db.getTaskDao(),
            db.getPendingChangeDao(),
            pendingChangeRecorder,
            transactionRunner,
            accountConnector,
            NowProvider(clock::now),
        ),
    )
}
