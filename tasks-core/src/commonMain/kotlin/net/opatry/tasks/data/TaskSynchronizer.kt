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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider

/** Something prevents a local change from being synced, although Google Tasks is reachable. */
enum class SyncIssue {
    /** Google Tasks refused the change, sending it again would give the same result. */
    ChangeRejected,

    /** Google Tasks refused the deadline of a task, most likely a recurring one. The rest of the change is applied. */
    DeadlineRejected,

    /** Google Tasks fails to apply the change, it will be sent again later. */
    ChangeDelayed,
}

/**
 * Reconciles local data with Google Tasks, each account being independent of others.
 *
 * Only the active account is fetched, others are once they become the active one, or by [syncAllAccounts].
 * Local changes are sent whatever their account, as long as it's connected.
 */
class TaskSynchronizer(
    private val logger: Logger,
    private val userDao: UserDao,
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val pendingChangeDao: PendingChangeDao,
    private val pendingChangeRecorder: PendingChangeRecorder,
    private val transactionRunner: TransactionRunner,
    private val accountConnector: AccountConnector,
    private val nowProvider: NowProvider,
) {
    private val accountChangeMutex = Mutex()

    /** By account, kept for as long as the app runs. */
    private val synchronizers = MutableStateFlow(emptyMap<Long, AccountSynchronizer>())

    /** The account whose task lists are shown, `null` until there is one. */
    val activeAccountId: Flow<Long?> = userDao.getActiveUserIdAsFlow().distinctUntilChanged()

    private val _issues = MutableSharedFlow<SyncIssue>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val issues = _issues.asSharedFlow()

    private val _accountIdentifications = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Tells when the account user signed in with is finally known, see [identifyAccount]. */
    val accountIdentifications = _accountIdentifications.asSharedFlow()

    /** Accounts which have some. */
    val accountIdsWithPendingChanges: Flow<Set<Long>> = pendingChangeDao.getAccountIdsAsFlow()
        .map(List<Long>::toSet)
        .distinctUntilChanged()

    /** Whether a fetch got the tasks of every task list of the active account, before that local tasks may be missing. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val hasFetchedAllTasks: Flow<Boolean> = activeAccountId.flatMapLatest { accountId ->
        accountId?.let { getSynchronizer(it).hasFetchedAllTasks } ?: flowOf(false)
    }

    private fun getSynchronizer(accountId: Long): AccountSynchronizer = synchronizers.updateAndGet { synchronizers ->
        if (accountId in synchronizers) {
            synchronizers
        } else {
            synchronizers + (accountId to createSynchronizer(accountId))
        }
    }.getValue(accountId)

    private fun createSynchronizer(accountId: Long) = AccountSynchronizer(
        accountId,
        logger,
        taskListDao,
        taskDao,
        pendingChangeDao,
        pendingChangeRecorder,
        transactionRunner,
        accountConnector,
        nowProvider,
        onIssue = _issues::tryEmit,
    )

    /**
     * Sends local changes, then fetches everything.
     *
     * @param onTasksAvailable called once task lists are up to date and none is missing its tasks, although some tasks
     * may still be outdated. It isn't called when it fails before that, and might be several times.
     */
    suspend fun sync(onTasksAvailable: () -> Unit = {}) = sync(FetchRequest(shouldFetchAll = true), onTasksAvailable)

    /** Same as [sync] for every signed in account. One which fails doesn't prevent the others from being synced. */
    suspend fun syncAllAccounts() {
        // otherwise, changes could be sent to the wrong account
        if (!identifyAccount()) return

        userDao.getAccountsAsFlow().first().forEach { account ->
            try {
                getSynchronizer(account.id).sync(FetchRequest(shouldFetchAll = true))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // most likely no network
                logger.logError("Can't sync an account", e)
            }
        }
    }

    /**
     * Sends local changes, then only fetches task lists which changed, to spare requests.
     * Google Tasks doesn't tell when a task is only edited, it's then up to date after next [sync].
     *
     * @param openTaskListId always fetched.
     * @param onTasksAvailable see [sync].
     */
    suspend fun syncChanges(openTaskListId: Long?, onTasksAvailable: () -> Unit = {}) =
        sync(FetchRequest(taskListIds = setOfNotNull(openTaskListId)), onTasksAvailable)

    private suspend fun sync(request: FetchRequest, onTasksAvailable: () -> Unit) =
        exchange { it.sync(request, onTasksAvailable) }

    /** Sends local changes if possible, remaining ones are sent at next call or next [sync]. */
    suspend fun sendPendingChanges() = exchange(AccountSynchronizer::sendPendingChanges)

    /** Runs [exchangeActiveAccount], then sends local changes of other accounts even if it failed. */
    private suspend fun exchange(exchangeActiveAccount: suspend (AccountSynchronizer) -> Unit) {
        // otherwise, changes could be sent to the wrong account
        if (!identifyAccount()) return

        val activeUserId = userDao.getActiveUser()?.id
        var failure: Exception? = null
        if (activeUserId != null) {
            try {
                exchangeActiveAccount(getSynchronizer(activeUserId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
            }
        }
        pendingChangeDao.getAccountIds()
            .filter { it != activeUserId }
            .forEach { getSynchronizer(it).sendPendingChanges() }
        failure?.let { throw it }
    }

    /** @return `false` if user signed in with an account which is still unknown. */
    suspend fun identifyAccount(): Boolean {
        if (!accountConnector.isIdentificationNeeded()) return true
        var isIdentified = true
        changeAccount {
            // might have been done while waiting
            if (accountConnector.isIdentificationNeeded()) {
                isIdentified = accountConnector.identifyAccount()
                if (isIdentified) {
                    _accountIdentifications.tryEmit(Unit)
                }
            }
        }
        return isIdentified
    }

    /**
     * Signs in or out while nothing is being exchanged, so that a change is never sent to another account.
     * It isn't needed to only show another account.
     */
    suspend fun changeAccount(change: suspend () -> Unit) {
        accountChangeMutex.withLock {
            userDao.getActiveUser()?.let { getSynchronizer(it.id) }
            resetAll(synchronizers.value.values.toList(), change)
        }
    }

    /** Forgets an account and all its local data, including its changes not sent yet. */
    suspend fun signOut(accountId: Long) {
        changeAccount { accountConnector.signOut(accountId) }
        synchronizers.update { it - accountId }
    }

    private suspend fun resetAll(synchronizers: List<AccountSynchronizer>, block: suspend () -> Unit) {
        if (synchronizers.isEmpty()) {
            block()
        } else {
            synchronizers.first().reset { resetAll(synchronizers.drop(1), block) }
        }
    }
}
