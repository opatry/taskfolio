/*
 * Copyright (c) 2024 Olivier Patry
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

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import net.opatry.tasks.data.entity.UserEntity


@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    /** @return the id of the user when inserted, `-1` when updated. */
    @Upsert
    suspend fun upsert(user: UserEntity): Long

    @Query("SELECT * FROM user WHERE remote_id = :remoteId")
    suspend fun getByRemoteId(remoteId: String): UserEntity?

    @Query("SELECT * FROM user WHERE id = :id")
    suspend fun getById(id: Long): UserEntity?

    /** The account whose task lists are shown, it might be signed out. */
    @Query("SELECT * FROM user WHERE is_active = true LIMIT 1")
    suspend fun getActiveUser(): UserEntity?

    @Query("SELECT id FROM user WHERE is_active = true LIMIT 1")
    fun getActiveUserIdAsFlow(): Flow<Long?>

    @Query("SELECT * FROM user WHERE remote_id IS NULL LIMIT 1")
    suspend fun getLocalUser(): UserEntity?

    /** The active account when it's signed in, or the local one if any. */
    @Transaction
    suspend fun getCurrentUser(): UserEntity? = getActiveUser()?.takeIf(UserEntity::isSignedIn) ?: getLocalUser()

    /** Google accounts the user signed in with, in the order they were added. */
    @Query("SELECT * FROM user WHERE remote_id IS NOT NULL AND is_signed_in = true ORDER BY id ASC")
    fun getAccountsAsFlow(): Flow<List<UserEntity>>

    @Query("SELECT id FROM user WHERE remote_id IS NOT NULL AND is_signed_in = true ORDER BY id ASC LIMIT 1")
    suspend fun getFirstAccountId(): Long?

    @Query("DELETE FROM user WHERE id = :id")
    suspend fun delete(id: Long)

    /** Also deletes the ones whose task list doesn't exist anymore, unless another account still has to send changes about them. */
    @Query(
        """
            DELETE FROM task
            WHERE parent_list_local_id IN (SELECT local_id FROM task_list WHERE account_id = :id)
               OR (
                 parent_list_local_id NOT IN (SELECT local_id FROM task_list)
                 AND parent_list_local_id NOT IN (SELECT task_list_local_id FROM pending_change WHERE account_id != :id)
                 AND local_id NOT IN (
                   SELECT task_local_id FROM pending_change WHERE account_id != :id AND task_local_id IS NOT NULL
                 )
               )
        """
    )
    suspend fun deleteTasks(id: Long)

    @Query("UPDATE user SET is_active = (id = :id)")
    suspend fun setActive(id: Long)

    @Query("UPDATE OR REPLACE task_list SET account_id = :toAccountId WHERE account_id = :fromAccountId")
    suspend fun moveTaskLists(fromAccountId: Long, toAccountId: Long)

    @Query("UPDATE pending_change SET account_id = :toAccountId WHERE account_id = :fromAccountId")
    suspend fun movePendingChanges(fromAccountId: Long, toAccountId: Long)

    /**
     * Allows to use the app without signing in. What a signed out account left remains shown, if any.
     *
     * @return the id of the local user.
     */
    @Transaction
    suspend fun addLocalUser(): Long {
        val id = getLocalUser()?.id ?: insert(UserEntity(name = ""))
        if (getActiveUser() == null) {
            setActive(id)
        }
        return id
    }

    /** Shows the task lists of another account, does nothing if it was removed in the meantime. */
    @Transaction
    suspend fun switchTo(id: Long) {
        if (getById(id) != null) {
            setActive(id)
        }
    }

    /**
     * Forgets an account along with its task lists, its tasks and its changes not sent yet.
     *
     * When it was the active one, another account replaces it, or the local user if there is none.
     */
    @Transaction
    suspend fun removeAccount(id: Long) {
        // task lists and pending changes are deleted along with the user
        deleteTasks(id)
        delete(id)
        if (getActiveUser() == null) {
            setActive(getFirstAccountId() ?: addLocalUser())
        }
    }

    /** Falls back to the local user when there is no active one yet. */
    @Transaction
    suspend fun getOrCreateActiveUserId(): Long = getActiveUser()?.id ?: addLocalUser()

    /**
     * Signs in an account and makes it the active one. An account already known keeps its id, whatever the one of [userEntity].
     *
     * It gets the data of the account it replaces when this one is the local user, or is signed out.
     * Otherwise, each account keeps its own data.
     *
     * @return the id of the user.
     */
    @Transaction
    suspend fun setSignedInUser(userEntity: UserEntity): Long {
        val previousUser = getActiveUser()
        val knownId = userEntity.remoteId?.let { getByRemoteId(it) }?.id ?: userEntity.id
        val insertedId = upsert(userEntity.copy(id = knownId, isSignedIn = true))
        val id = if (insertedId == -1L) knownId else insertedId
        setActive(id)
        if (previousUser != null && previousUser.id != id && !previousUser.isSignedIn) {
            moveTaskLists(fromAccountId = previousUser.id, toAccountId = id)
            movePendingChanges(fromAccountId = previousUser.id, toAccountId = id)
        }
        return id
    }
}
