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

import kotlinx.coroutines.flow.first
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.util.hasUnsentChanges
import net.opatry.tasks.data.util.InMemoryGoogleTasks
import net.opatry.tasks.data.util.SyncTestScope
import net.opatry.tasks.data.util.runSyncTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Google Tasks stores any level of subtasks, but its apps only support one: they ask to "update" such a list first.
 * The app does the same: deeper tasks become subtasks of their top level task, and the list looks the same otherwise.
 */
class TaskListRepairSyncTest {
    private fun runRepairTest(
        seed: InMemoryGoogleTasks.TaskSeed.() -> Unit,
        test: suspend SyncTestScope.() -> Unit,
    ) = runSyncTest(seed = { seedTaskList("A", seed) }, test)

    private suspend fun SyncTestScope.repair() = repository.repairTaskList(taskListId("A"))

    private suspend fun SyncTestScope.storedTasks(): Map<String, TaskEntity> =
        database.getTaskDao().getAllAsFlow().first().associateBy(TaskEntity::title)

    @Test
    fun broken_first_subtask_is_followed_by_its_own_subtasks() = runRepairTest({
        task("p") {
            task("a") {
                task("a1")
                task("a2")
            }
            task("b")
            task("c")
        }
    }) {
        assertLocalState("A[p, >a, >>a1, >>a2, >b, >c]")

        repair()

        assertStateAfterSync("A[p, >a, >a1, >a2, >b, >c]")
    }

    @Test
    fun broken_subtask_in_the_middle_is_followed_by_its_own_subtasks() = runRepairTest({
        task("p") {
            task("a")
            task("b") {
                task("b1")
                task("b2")
            }
            task("c")
        }
    }) {
        repair()

        assertStateAfterSync("A[p, >a, >b, >b1, >b2, >c]")
    }

    @Test
    fun broken_last_subtask_is_followed_by_its_own_subtasks() = runRepairTest({
        task("p") {
            task("a")
            task("b")
            task("c") {
                task("c1")
                task("c2")
            }
        }
    }) {
        repair()

        assertStateAfterSync("A[p, >a, >b, >c, >c1, >c2]")
    }

    @Test
    fun several_broken_subtasks_keep_their_order() = runRepairTest({
        task("p") {
            task("a") { task("a1") }
            task("b") { task("b1") }
            task("c") { task("c1") }
        }
    }) {
        repair()

        assertStateAfterSync("A[p, >a, >a1, >b, >b1, >c, >c1]")
    }

    @Test
    fun any_level_is_flattened() = runRepairTest({
        task("p") {
            task("a") {
                task("a1") {
                    task("a11") {
                        task("a111")
                    }
                    task("a12")
                }
                task("a2")
            }
            task("b")
        }
    }) {
        assertLocalState("A[p, >a, >>a1, >>>a11, >>>>a111, >>>a12, >>a2, >b]")

        repair()

        assertStateAfterSync("A[p, >a, >a1, >a11, >a111, >a12, >a2, >b]")
    }

    @Test
    fun only_broken_top_level_tasks_change_wherever_they_are() = runRepairTest({
        task("first") { task("f") { task("f1") } }
        task("valid") {
            task("v1")
            task("v2")
        }
        task("middle") { task("m") { task("m1") } }
        task("alone")
        task("last") { task("l") { task("l1") } }
    }) {
        val initialTasks = storedTasks()

        repair()

        val repairedTasks = storedTasks()
        listOf("first", "f", "valid", "v1", "v2", "middle", "m", "alone", "last", "l").forEach {
            assertEquals(initialTasks[it], repairedTasks[it], "$it should be left untouched")
        }
        assertStateAfterSync("A[first, >f, >f1, valid, >v1, >v2, middle, >m, >m1, alone, last, >l, >l1]")
    }

    @Test
    fun other_task_lists_are_left_untouched() = runSyncTest({
        seedTaskList("A") { task("p") { task("a") { task("a1") } } }
        seedTaskList("B") { task("q") { task("b") { task("b1") } } }
    }) {
        repair()

        assertStateAfterSync("A[p, >a, >a1] B[q, >b, >>b1]")
    }

    @Test
    fun valid_task_list_is_left_untouched() = runRepairTest({
        task("p") {
            task("a")
            task("b")
        }
        task("q")
    }) {
        val initialTasks = storedTasks()

        offline { repairTaskList(taskListId("A")) }

        assertEquals(initialTasks, storedTasks())
        assertFalse(repository.hasUnsentChanges.first())
    }

    @Test
    fun repairing_twice_changes_nothing_more() = runRepairTest({
        task("p") {
            task("a") { task("a1") }
            task("b")
        }
    }) {
        repair()
        val repairedTasks = storedTasks()

        offline { repairTaskList(taskListId("A")) }

        assertEquals(repairedTasks, storedTasks())
        assertFalse(repository.hasUnsentChanges.first())
    }

    @Test
    fun repair_without_network_is_immediate_then_synced() = runRepairTest({
        task("p") {
            task("a") {
                task("a1") { task("a11") }
                task("a2")
            }
            task("b")
        }
    }) {
        offline { repairTaskList(taskListId("A")) }

        assertLocalState("A[p, >a, >a1, >a11, >a2, >b]")
        assertTrue(repository.hasUnsentChanges.first())
        assertStateAfterSync("A[p, >a, >a1, >a11, >a2, >b]")
    }

    @Test
    fun broken_subtasks_not_synced_yet_are_repaired() = runRepairTest({
        task("p") {
            task("a")
            task("b")
        }
    }) {
        offline {
            createTask(taskListId("A"), parentTaskId = taskId("a"), title = "a1")
            repairTaskList(taskListId("A"))
        }

        assertLocalState("A[p, >a, >a1, >b]")
        assertStateAfterSync("A[p, >a, >a1, >b]")
    }

    @Test
    fun completed_tasks_still_visible_in_google_tasks_keep_their_place() = runRepairTest({
        task("p") {
            task("a") {
                task("a1")
                task("a2")
                task("a3")
            }
            task("b")
        }
    }) {
        otherDevice.completeTask("a2")
        repository.sync()

        repair()
        assertStateAfterSync("A[p, >a, >a1, >a3, >b, >✓a2]")
        otherDevice.reopenTask("a2")

        assertStateAfterSync("A[p, >a, >a1, >a2, >a3, >b]")
    }

    @Test
    fun completed_subtask_gives_its_own_subtasks() = runRepairTest({
        task("p") {
            task("a") { task("a1") }
            task("b")
        }
    }) {
        otherDevice.completeTask("a")
        repository.sync()

        repair()

        assertStateAfterSync("A[p, >b, >✓a, >✓a1]")
    }

    @Test
    fun hidden_completed_tasks_can_not_be_moved_and_do_not_prevent_the_repair() = runRepairTest({
        task("p") {
            task("a") {
                task("hidden", isCompleted = true)
                task("a1")
            }
            task("b")
        }
    }) {
        repair()

        assertFalse(repository.hasUnsentChanges.first())
        assertStateAfterSync("A[p, >a, >>✓hidden, >a1, >b]")
    }

    /** Same tasks and outcome as an actual list repaired by Google Tasks on 2027-01-01. */
    @Test
    fun completed_tasks_get_the_same_position_as_in_google_tasks() = runRepairTest({
        task("doneLeaf") {
            task("e1") {
                task("e1a")
                task("e1b")
                task("e1c")
            }
            task("e2")
        }
        task("doneChild") {
            task("g1") {
                task("g1a")
                task("g1b")
            }
            task("g2")
        }
        task("doneRoot") {
            task("h1") { task("h1a") }
            task("h2")
        }
    }) {
        listOf("e1b", "g1", "doneRoot").forEach { otherDevice.completeTask(it) }
        repository.sync()

        suspend fun subtasksByPosition(title: String): List<String> {
            val tasks = storedTasks()
            return tasks.values
                .filter { it.parentTaskLocalId == tasks.getValue(title).id }
                .sortedBy(TaskEntity::position)
                .map { "${it.position.toInt()} ${it.title}" }
        }

        suspend fun assertRepaired() {
            assertEquals(listOf("0 e1", "1 e1a", "2 e1b", "3 e1c", "4 e2"), subtasksByPosition("doneLeaf"))
            assertEquals(listOf("0 g1", "1 g1a", "2 g1b", "3 g2"), subtasksByPosition("doneChild"))
            assertEquals(listOf("0 h1", "1 h1a", "2 h2"), subtasksByPosition("doneRoot"))
        }

        offline { repairTaskList(taskListId("A")) }
        assertRepaired()

        // replaced by what Google Tasks knows
        repeat(3) { repository.sync() }
        assertFalse(repository.hasUnsentChanges.first())
        assertRepaired()
    }
}
