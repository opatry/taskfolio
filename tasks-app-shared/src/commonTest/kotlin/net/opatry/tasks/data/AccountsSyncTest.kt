/*
 * Copyright (c) 2027 Olivier Patry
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.util.hasUnsentChanges
import net.opatry.tasks.data.util.InMemoryAccountConnector
import net.opatry.tasks.data.util.InMemoryGoogleTasks
import net.opatry.tasks.data.util.OtherDevice
import net.opatry.tasks.data.util.TickingClock
import net.opatry.tasks.data.util.createTaskRepository
import net.opatry.tasks.data.util.inMemoryTasksAppDatabaseBuilder
import net.opatry.tasks.data.util.markSignedOut
import net.opatry.tasks.data.util.tasksApiException
import kotlin.time.Instant

class AccountsSyncTest {
    /** A Google account, [app] being how the app reaches it. */
    private class Account(val name: String, clock: TickingClock, idPrefix: String, seed: InMemoryGoogleTasks.() -> Unit) {
        private val googleTasks = InMemoryGoogleTasks(clock, idPrefix).apply(seed)
        val app = googleTasks.connect()
        val otherDevice = OtherDevice(googleTasks.connect())
        var requestCount = 0
            private set

        init {
            app.beforeRequest = { _, _ -> requestCount++ }
        }
    }

    private class AccountsScope(val testScope: TestScope, val database: TasksAppDatabase, hasDistinctIds: Boolean) {
        private val clock = TickingClock()
        private val userDao = database.getUserDao()
        val connector = InMemoryAccountConnector(userDao)
        val repository = createTaskRepository(database, connector, clock)
        val alice = Account("alice", clock, if (hasDistinctIds) "alice-" else "") { seedTaskList("A") { task("a1"); task("a2") } }
        val bob = Account("bob", clock, if (hasDistinctIds) "bob-" else "") { seedTaskList("B") { task("b1"); task("b2") } }

        suspend fun signIn(account: Account) {
            repository.changeAccount {
                connector.startSignIn(account.name, account.app)
                connector.identifyAccount()
            }
        }

        suspend fun signInAndSync(account: Account) {
            signIn(account)
            repository.sync()
        }

        suspend fun signOut() = repository.signOut(activeAccountId())

        /** The data of the account stays, as older versions did. */
        suspend fun signOutWithoutRemovingData() {
            val accountId = activeAccountId()
            connector.disconnect(accountId)
            userDao.markSignedOut(accountId)
        }

        suspend fun switchTo(account: Account) = userDao.switchTo(checkNotNull(userDao.getByRemoteId(account.name)).id)

        suspend fun expireActiveAccount() = connector.disconnect(activeAccountId())

        suspend fun activeAccountId() = checkNotNull(userDao.getActiveUser()).id

        /** Titles of tasks by task list, for the active account. */
        suspend fun shownState() = repository.getTaskLists().first().joinToString(" ") { taskList -> taskList.title + taskList.tasks.map { it.title } }

        suspend fun taskId(title: String) = repository.getTaskLists().first().flatMap { it.tasks }.first { it.title == title }.id

        suspend fun taskListId(title: String) = repository.getTaskLists().first().first { it.title == title }.id
    }

    private fun runAccountsTest(hasDistinctIds: Boolean = true, test: suspend AccountsScope.() -> Unit) = runTest {
        val database = inMemoryTasksAppDatabaseBuilder()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(backgroundScope.coroutineContext)
            .build()
        try {
            AccountsScope(this, database, hasDistinctIds).test()
        } finally {
            database.close()
        }
    }

    @Test
    fun each_account_only_shows_its_own_task_lists() = runAccountsTest {
        signInAndSync(alice)
        assertEquals("A[a1, a2]", shownState())

        signInAndSync(bob)
        assertEquals("B[b1, b2]", shownState())

        // known right away, without any sync
        signIn(alice)
        assertEquals("A[a1, a2]", shownState())
    }

    @Test
    fun accounts_arent_mixed_up_even_with_the_same_remote_ids() = runAccountsTest(hasDistinctIds = false) {
        signInAndSync(alice)
        signInAndSync(bob)
        assertEquals("B[b1, b2]", shownState())
        repository.updateTaskTitle(taskId("b1"), "edited")
        repository.sync()

        signInAndSync(alice)

        assertEquals("A[a1, a2]", shownState())
        assertEquals("A[a1, a2]", alice.otherDevice.state())
        assertEquals("B[edited, b2]", bob.otherDevice.state())
    }

    @Test
    fun no_request_is_made_for_changes_when_the_credentials_arent_accepted_anymore() = runAccountsTest {
        signInAndSync(alice)
        expireActiveAccount()
        val requestCount = alice.requestCount

        val taskListId = repository.createTaskList("new")
        repository.renameTaskList(taskListId, "renamed")
        repository.createTask(taskListId, title = "added")
        repository.updateTaskTitle(taskId("a1"), "edited")
        repository.indentTask(taskId("a2"))
        repository.unindentTask(taskId("a2"))
        repository.toggleTaskCompletionState(taskId("a2"))
        repository.moveToList(taskId("edited"), taskListId)
        repository.deleteTask(taskId("added"))
        repository.deleteTaskList(taskListId)
        repository.sync()
        repository.syncChanges(null)
        repository.syncAllAccounts()

        assertEquals(requestCount, alice.requestCount)
    }

    @Test
    fun only_the_active_account_is_fetched() = runAccountsTest {
        signInAndSync(alice)
        signInAndSync(bob)
        val requestCount = alice.requestCount

        repository.sync()
        repository.syncChanges(null)
        assertEquals(requestCount, alice.requestCount)

        alice.otherDevice.createTask("A", "remote")
        signInAndSync(alice)
        assertEquals("A[remote, a1, a2]", shownState())
    }

    @Test
    fun everything_is_fetched_for_each_account() = runAccountsTest {
        signInAndSync(alice)
        assertTrue(repository.hasFetchedAllTasks.first())

        signIn(bob)
        assertFalse(repository.hasFetchedAllTasks.first())

        repository.sync()
        assertTrue(repository.hasFetchedAllTasks.first())
    }

    @Test
    fun every_account_is_fetched_when_asked_to() = runAccountsTest {
        signInAndSync(alice)
        signInAndSync(bob)
        alice.otherDevice.createTask("A", "remote a")
        bob.otherDevice.createTask("B", "remote b")

        repository.syncAllAccounts()

        assertEquals("B[remote b, b1, b2]", shownState())
        switchTo(alice)
        assertEquals("A[remote a, a1, a2]", shownState())
    }

    @Test
    fun an_account_which_fails_doesnt_prevent_others_from_being_fetched() = runAccountsTest {
        signInAndSync(alice)
        signInAndSync(bob)
        alice.app.isNetworkAvailable = false
        bob.otherDevice.createTask("B", "remote b")

        repository.syncAllAccounts()

        assertEquals("B[remote b, b1, b2]", shownState())
    }

    private val dueDate = Instant.parse("2027-01-02T00:00:00Z")

    private suspend fun AccountsScope.datedTasks() = repository.getRemainingDatedTasks().first().map { "${it.accountId}:${it.taskListTitle}/${it.title}" }

    @Test
    fun remaining_dated_tasks_are_the_ones_of_every_account() = runAccountsTest {
        signInAndSync(alice)
        val aliceId = activeAccountId()
        repository.updateTaskDueDate(taskId("a1"), dueDate)
        signInAndSync(bob)
        val bobId = activeAccountId()
        repository.updateTaskDueDate(taskId("b1"), dueDate)
        repository.updateTaskDueDate(taskId("b2"), dueDate)
        assertEquals(listOf("$aliceId:A/a1", "$bobId:B/b1", "$bobId:B/b2"), datedTasks())

        repository.completeTask(taskId("b1"))
        assertEquals(listOf("$aliceId:A/a1", "$bobId:B/b2"), datedTasks())

        repository.signOut(aliceId)
        assertEquals(listOf("$bobId:B/b2"), datedTasks())
    }

    @Test
    fun remaining_dated_tasks_are_known_without_signing_in() = runAccountsTest {
        val taskListId = repository.createTaskList("local")
        repository.createTask(taskListId, title = "dated", dueDate = dueDate)
        repository.createTask(taskListId, title = "undated")

        assertEquals(listOf("dated"), repository.getRemainingDatedTasks().first().map { it.title })
    }

    /** Alice's `a1` is renamed without network, then Bob signs in. */
    private suspend fun AccountsScope.switchToBobWithUnsentChange() {
        signInAndSync(alice)
        alice.app.isNetworkAvailable = false
        repository.updateTaskTitle(taskId("a1"), "edited")
        signIn(bob)
        alice.app.isNetworkAvailable = true
    }

    @Test
    fun changes_of_another_account_are_sent_to_it_at_next_sync() = runAccountsTest {
        switchToBobWithUnsentChange()
        assertFalse(repository.hasUnsentChanges.first(), "the active account has none")

        repository.sync()

        assertEquals("A[edited, a2]", alice.otherDevice.state())
        assertEquals("B[b1, b2]", bob.otherDevice.state())
        assertEquals("B[b1, b2]", shownState())
    }

    @Test
    fun changes_of_another_account_are_sent_even_if_the_active_one_fails() = runAccountsTest {
        switchToBobWithUnsentChange()
        bob.app.beforeRequest = { name, _ -> if (name == "tasks.list") throw tasksApiException(500, "backendError") }

        assertFailsWith<Exception> { repository.sync() }

        assertEquals("A[edited, a2]", alice.otherDevice.state())
    }

    @Test
    fun exceeded_quota_of_an_account_doesnt_prevent_others_from_being_synced() = runAccountsTest {
        switchToBobWithUnsentChange()
        alice.app.beforeRequest = { _, _ -> throw tasksApiException(429, "rateLimitExceeded") }

        repository.sync()
        repository.createTask(taskListId("B"), title = "new")

        assertEquals("B[new, b1, b2]", bob.otherDevice.state())
        assertEquals("A[a1, a2]", alice.otherDevice.state())
    }

    @Test
    fun change_about_a_task_of_another_account_is_sent_right_away() = runAccountsTest {
        signInAndSync(alice)
        val taskId = taskId("a1")
        signInAndSync(bob)

        // from a widget for instance
        repository.completeTask(taskId)

        assertEquals("A[a2, ✓a1]", alice.otherDevice.state())
        assertEquals("B[b1, b2]", bob.otherDevice.state())
    }

    @Test
    fun changes_of_an_expired_account_wait_for_it_to_sign_in_again() = runAccountsTest {
        signInAndSync(alice)
        expireActiveAccount()
        repository.updateTaskTitle(taskId("a1"), "edited")
        assertTrue(repository.hasUnsentChanges.first())

        signInAndSync(bob)
        assertEquals("B[b1, b2]", shownState())
        assertEquals("B[b1, b2]", bob.otherDevice.state())
        assertEquals("A[a1, a2]", alice.otherDevice.state())

        signInAndSync(alice)
        assertEquals("A[edited, a2]", shownState())
        assertEquals("A[edited, a2]", alice.otherDevice.state())
    }

    @Test
    fun only_changes_of_the_account_signing_out_are_discarded() = runAccountsTest {
        signInAndSync(alice)
        expireActiveAccount()
        repository.updateTaskTitle(taskId("a1"), "edited")
        repository.createTaskList("new")
        signInAndSync(bob)
        bob.app.isNetworkAvailable = false
        repository.updateTaskTitle(taskId("b1"), "discarded")
        repository.createTaskList("discarded")

        signOut()
        bob.app.isNetworkAvailable = true
        signInAndSync(alice)
        assertEquals("A[edited, a2] new[]", alice.otherDevice.state())

        signInAndSync(bob)
        assertEquals("B[b1, b2]", bob.otherDevice.state())
        assertEquals("B[b1, b2]", shownState())
    }

    @Test
    fun signing_out_removes_the_data_of_the_account_and_shows_another_one() = runAccountsTest {
        signInAndSync(alice)
        signInAndSync(bob)
        bob.app.isNetworkAvailable = false
        // the task waits for its task list, which doesn't exist anymore
        repository.updateTaskTitle(taskId("b1"), "edited")
        repository.deleteTaskList(taskListId("B"))

        signOut()

        assertEquals("A[a1, a2]", shownState())
        assertEquals(listOf("a1", "a2"), database.getTaskDao().getAllAsFlow().first().map(TaskEntity::title).sorted())
        assertEquals(emptySet(), repository.accountIdsWithUnsentChanges.first())
        assertEquals("B[b1, b2]", bob.otherDevice.state())
    }

    @Test
    fun signing_out_keeps_what_other_accounts_still_have_to_send() = runAccountsTest {
        signInAndSync(alice)
        alice.app.isNetworkAvailable = false
        repository.updateTaskTitle(taskId("a1"), "edited")
        repository.deleteTaskList(taskListId("A"))
        signInAndSync(bob)

        signOut()

        assertEquals(listOf("edited"), database.getTaskDao().getAllAsFlow().first().map(TaskEntity::title))
    }

    @Test
    fun signing_out_another_account_keeps_the_active_one() = runAccountsTest {
        signInAndSync(alice)
        val aliceId = activeAccountId()
        signInAndSync(bob)

        repository.signOut(aliceId)
        repository.sync()

        assertEquals("B[b1, b2]", shownState())
        assertEquals("A[a1, a2]", alice.otherDevice.state())
    }

    @Test
    fun app_can_be_used_without_account_after_signing_out_of_the_last_one() = runAccountsTest {
        signInAndSync(alice)

        signOut()
        assertEquals("", shownState())

        repository.createTask(repository.createTaskList("L"), title = "l1")
        signInAndSync(bob)
        assertEquals("B[b1, b2] L[l1]", bob.otherDevice.state())
        assertEquals("A[a1, a2]", alice.otherDevice.state())
    }

    @Test
    fun switching_to_another_account_shows_its_tasks_then_syncs_it() = runAccountsTest {
        signInAndSync(alice)
        signInAndSync(bob)
        alice.otherDevice.createTask("A", "remote")

        switchTo(alice)
        assertEquals("A[a1, a2]", shownState())

        repository.sync()
        assertEquals("A[remote, a1, a2]", shownState())
    }

    @Test
    fun switching_to_an_account_removed_in_the_meantime_changes_nothing() = runAccountsTest {
        signInAndSync(alice)

        database.getUserDao().switchTo(activeAccountId() + 1)

        assertEquals("A[a1, a2]", shownState())
    }

    @Test
    fun tasks_stay_shown_after_signing_out_without_any_request() = runAccountsTest {
        signInAndSync(alice)
        signOutWithoutRemovingData()
        val requestCount = alice.requestCount

        repository.sync()
        repository.createTask(taskListId("A"), title = "new")

        assertEquals("A[new, a1, a2]", shownState())
        assertEquals(requestCount, alice.requestCount)
    }

    @Test
    fun changes_made_while_signed_out_go_to_the_next_account_except_the_ones_about_previous_account_tasks() = runAccountsTest {
        signInAndSync(alice)
        signOutWithoutRemovingData()
        repository.updateTaskTitle(taskId("a1"), "edited")
        repository.toggleTaskCompletionState(taskId("a2"))
        repository.createTask(taskListId("A"), title = "new task")
        repository.createTask(repository.createTaskList("new list"), title = "other new task")

        signIn(bob)
        repeat(3) { repository.sync() }

        assertEquals("B[new task, b1, b2] new list[other new task]", bob.otherDevice.state())
        assertEquals("new list[other new task] B[new task, b1, b2]", shownState())
        assertEquals("A[a1, a2]", alice.otherDevice.state())
        assertFalse(repository.hasUnsentChanges.first())
    }

    @Test
    fun tasks_created_without_account_go_to_the_first_one_to_sign_in() = runAccountsTest {
        database.getUserDao().addLocalUser()
        repository.createTask(repository.createTaskList("L"), title = "l1")
        repository.sync()
        assertEquals("L[l1]", shownState())

        signInAndSync(alice)
        assertEquals("A[a1, a2] L[l1]", alice.otherDevice.state())

        signInAndSync(bob)
        assertEquals("B[b1, b2]", bob.otherDevice.state())
    }

    @Test
    fun nothing_is_sent_until_the_account_is_known() = runAccountsTest {
        database.getUserDao().addLocalUser()
        connector.canIdentify = false
        connector.startSignIn(alice.name, alice.app)
        repository.createTask(repository.createTaskList("L"), title = "l1")
        repository.sync()
        assertEquals(0, alice.requestCount)
        assertEquals("L[l1]", shownState())
        var isIdentified = false
        val identification = testScope.launch(start = CoroutineStart.UNDISPATCHED) {
            repository.accountIdentifications.first()
            isIdentified = true
        }

        connector.canIdentify = true
        repository.sync()

        identification.join()
        assertTrue(isIdentified)
        assertEquals("A[a1, a2] L[l1]", alice.otherDevice.state())
    }

    @Test
    fun data_attributed_to_the_wrong_account_follows_the_right_one_once_known() = runAccountsTest {
        // as after the migration: the last known account isn't signed in, credentials are the ones of someone unknown
        signInAndSync(alice)
        signOutWithoutRemovingData()
        repository.createTask(repository.createTaskList("N"), title = "n1")
        connector.startSignIn(bob.name, bob.app)

        repository.sync()

        assertEquals("B[b1, b2] N[n1]", bob.otherDevice.state())
        assertEquals("A[a1, a2]", alice.otherDevice.state())
    }

    @Test
    fun task_cant_be_moved_to_another_account() = runAccountsTest {
        signInAndSync(alice)
        val taskListId = taskListId("A")
        signInAndSync(bob)

        assertFailsWith<IllegalArgumentException> { repository.moveToList(taskId("b1"), taskListId) }

        assertEquals("B[b1, b2]", shownState())
    }

    @Test
    fun task_of_another_account_waiting_for_its_deleted_task_list_is_kept() = runAccountsTest {
        signInAndSync(alice)
        expireActiveAccount()
        repository.updateTaskTitle(taskId("a1"), "edited")
        // what remains when a task list was deleted remotely while its tasks were changed locally
        repository.deleteTaskList(taskListId("A"))

        signInAndSync(bob)

        val titles = database.getTaskDao().getAllAsFlow().first().map(TaskEntity::title)
        assertEquals(listOf("b1", "b2", "edited"), titles.sorted())
    }
}
