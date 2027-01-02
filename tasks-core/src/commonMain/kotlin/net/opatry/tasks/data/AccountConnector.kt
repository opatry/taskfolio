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

import net.opatry.google.tasks.TaskListsApi
import net.opatry.google.tasks.TasksApi

/** Gives access to Google Tasks on behalf of each account, identified by the local id of its user. */
interface AccountConnector {
    /** Whether user signed in without being able to know with which account, no network for instance. */
    suspend fun isIdentificationNeeded(): Boolean

    /**
     * Finds out which account user signed in with, then makes it the active one.
     *
     * @return `false` if it's still unknown.
     */
    suspend fun identifyAccount(): Boolean

    /** Whether requests can be made, which isn't the case of the local user nor of a signed out one. */
    suspend fun isConnected(accountId: Long): Boolean

    /** Forgets an account and everything stored on its behalf, nothing changes remotely. */
    suspend fun signOut(accountId: Long)

    fun getTaskListsApi(accountId: Long): TaskListsApi

    fun getTasksApi(accountId: Long): TasksApi
}
