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

package net.opatry.tasks.data.util

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.UserDao
import net.opatry.tasks.data.entity.UserEntity

/** Whatever the account, requests go to [connection]. */
internal class SingleAccountConnector(private val connection: InMemoryGoogleTasks.Connection) : AccountConnector {
    override suspend fun isIdentificationNeeded() = false
    override suspend fun identifyAccount() = true
    override suspend fun isConnected(accountId: Long) = true
    override suspend fun signOut(accountId: Long) = error("There is a single account")
    override fun getTaskListsApi(accountId: Long) = connection.taskListsApi
    override fun getTasksApi(accountId: Long) = connection.tasksApi
}

/** Any number of accounts, each with its own [InMemoryGoogleTasks]. */
internal class InMemoryAccountConnector(private val userDao: UserDao) : AccountConnector {
    private val connections = mutableMapOf<Long, InMemoryGoogleTasks.Connection>()
    private val connectedAccountIds = mutableSetOf<Long>()
    private var unidentified: Pair<String, InMemoryGoogleTasks.Connection>? = null

    /** Whether the profile of a new account can be loaded. */
    var canIdentify = true

    fun startSignIn(name: String, connection: InMemoryGoogleTasks.Connection) {
        unidentified = name to connection
    }

    /** Signed out, or credentials aren't accepted anymore. */
    fun disconnect(accountId: Long) {
        connectedAccountIds -= accountId
    }

    override suspend fun isIdentificationNeeded() = unidentified != null

    override suspend fun identifyAccount(): Boolean {
        val (name, connection) = unidentified?.takeIf { canIdentify } ?: return false
        val accountId = userDao.setSignedInUser(UserEntity(remoteId = name, name = name))
        connections[accountId] = connection
        connectedAccountIds += accountId
        unidentified = null
        return true
    }

    override suspend fun isConnected(accountId: Long) = accountId in connectedAccountIds

    override suspend fun signOut(accountId: Long) {
        disconnect(accountId)
        userDao.removeAccount(accountId)
    }

    override fun getTaskListsApi(accountId: Long) = connections.getValue(accountId).taskListsApi
    override fun getTasksApi(accountId: Long) = connections.getValue(accountId).tasksApi
}

/** Whether the active account has some. */
internal val TaskRepository.hasUnsentChanges: Flow<Boolean>
    get() = combine(activeAccountId, accountIdsWithUnsentChanges) { accountId, accountIds -> accountId in accountIds }

/** The state left by versions which kept the data of an account after it signed out. */
internal suspend fun UserDao.markSignedOut(userId: Long) {
    upsert(checkNotNull(getById(userId)).copy(isSignedIn = false))
}
