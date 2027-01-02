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

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import net.opatry.tasks.data.entity.PendingChangeEntity
import kotlin.time.Instant

@Dao
interface PendingChangeDao {
    @Insert
    suspend fun insert(item: PendingChangeEntity): Long

    @Update
    suspend fun update(item: PendingChangeEntity)

    @Update
    suspend fun updateAll(items: List<PendingChangeEntity>)

    @Query("SELECT * FROM pending_change WHERE account_id = :accountId ORDER BY id ASC")
    suspend fun getAll(accountId: Long): List<PendingChangeEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM pending_change WHERE account_id = :accountId)")
    suspend fun hasAny(accountId: Long): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM pending_change WHERE account_id = :accountId)")
    fun hasAnyAsFlow(accountId: Long): Flow<Boolean>

    @Query("SELECT DISTINCT account_id FROM pending_change")
    suspend fun getAccountIds(): List<Long>

    @Query("UPDATE pending_change SET is_attempted = false WHERE id = :id")
    suspend fun clearAttempt(id: Long)

    @Query("UPDATE pending_change SET is_rejected = true WHERE id IN (:ids)")
    suspend fun reject(ids: List<Long>)

    @Query("UPDATE pending_change SET failure_count = :failureCount, next_attempt_date = :nextAttemptDate WHERE id = :id")
    suspend fun setFailure(id: Long, failureCount: Int, nextAttemptDate: Instant?)

    @Query("DELETE FROM pending_change WHERE account_id = :accountId")
    suspend fun deleteAll(accountId: Long)

    @Query("DELETE FROM pending_change WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)
}
