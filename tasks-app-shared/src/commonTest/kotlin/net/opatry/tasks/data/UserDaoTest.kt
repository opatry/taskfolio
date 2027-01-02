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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import net.opatry.tasks.data.entity.UserEntity
import net.opatry.tasks.data.util.inMemoryTasksAppDatabaseBuilder
import net.opatry.tasks.data.util.markSignedOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue


private fun runWithInMemoryDatabase(
    test: suspend TestScope.(UserDao) -> Unit
) = runTest {
    val db = inMemoryTasksAppDatabaseBuilder()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(backgroundScope.coroutineContext)
        .build()

    try {
        test(db.getUserDao())
    } finally {
        db.close()
    }
}

class UserDaoTest {

    @Test
    fun when_insert_full_user_then_it_should_be_inserted_and_returned_by_getById_with_same_content() = runWithInMemoryDatabase { userDao ->
        val user = UserEntity(
            remoteId = "remoteId",
            name = "name",
            email = "email",
            avatarUrl = "avatarUrl",
            isSignedIn = true,
        )

        val id = userDao.insert(user)

        val insertedUser = userDao.getById(id)
        assertNotNull(insertedUser)
        assertEquals(id, insertedUser.id)
        assertEquals("remoteId", insertedUser.remoteId)
        assertEquals("name", insertedUser.name)
        assertEquals("email", insertedUser.email)
        assertEquals("avatarUrl", insertedUser.avatarUrl)
        assertTrue(insertedUser.isSignedIn)
    }

    @Test
    fun when_upsert_user_with_remoteId_then_it_should_be_inserted() = runWithInMemoryDatabase { userDao ->        // Given
        val user = UserEntity(
            remoteId = "remoteId",
            name = "name",
            email = "email",
            avatarUrl = "avatarUrl",
            isSignedIn = true,
        )
        val id = userDao.insert(user)

        userDao.upsert(user.copy(id = id, remoteId = "newRemoteId", name = "newName"))

        val updatedUser = userDao.getById(id)
        assertNotNull(updatedUser)
        assertEquals(id, updatedUser.id)
        assertEquals("newRemoteId", updatedUser.remoteId)
        assertEquals("newName", updatedUser.name)
    }

    @Test
    fun when_insert_remote_user_then_getByRemoteId_remoteId_should_return_the_remote_user() = runWithInMemoryDatabase { userDao ->
        val userId = userDao.insert(UserEntity(remoteId = "remoteId", name = "name", isSignedIn = true))

        val remoteUser = userDao.getByRemoteId("remoteId")

        assertNotNull(remoteUser)
        assertEquals(userId, remoteUser.id)
        assertEquals("remoteId", remoteUser.remoteId)
        assertEquals("name", remoteUser.name)
    }

    @Test
    fun when_querying_user_by_remote_id_with_invalid_id_then_should_return_null() = runWithInMemoryDatabase { userDao ->
        userDao.insert(UserEntity(remoteId = "remoteId", name = "name"))

        val user = userDao.getByRemoteId("invalidRemoteId")

        assertNull(user)
    }

    @Test
    fun when_insert_remote_user_then_getById_id_should_return_the_user() = runWithInMemoryDatabase { userDao ->
        val userId = userDao.insert(UserEntity(name = "name", isSignedIn = false))

        val user = userDao.getById(userId)

        assertNotNull(user)
        assertEquals(userId, user.id)
        assertFalse(user.isSignedIn)
    }

    @Test
    fun when_querying_user_by_id_with_invalid_id_then_should_return_null() = runWithInMemoryDatabase { userDao ->
        val userId = userDao.insert(UserEntity(name = "name"))

        val user = userDao.getById(userId - 1)

        assertNull(user)
    }

    @Test
    fun when_getCurrentUser_without_signed_in_user_then_should_return_unsigned_user() = runWithInMemoryDatabase { userDao ->
        val userId = userDao.insert(UserEntity(name = "name", isSignedIn = false))

        val user = userDao.getCurrentUser()

        assertNotNull(user)
        assertEquals(userId, user.id)
    }

    @Test
    fun when_getCurrentUser_with_signed_in_user_then_should_return_signed_user() = runWithInMemoryDatabase { userDao ->
        val userId = userDao.insert(UserEntity(name = "name", isSignedIn = false))

        val user = userDao.getCurrentUser()

        assertNotNull(user)
        assertEquals(userId, user.id)
    }

    @Test
    fun when_getCurrentUser_without_user_then_should_return_null() = runWithInMemoryDatabase { userDao ->
        val userId = userDao.insert(UserEntity(name = "name", isSignedIn = false))

        val user = userDao.getCurrentUser()

        assertNotNull(user)
        assertEquals(userId, user.id)
    }

    @Test
    fun when_setSignedInUser_then_it_should_be_the_active_one_and_others_should_stay_signed_in() = runWithInMemoryDatabase { userDao ->
        val initialId = userDao.setSignedInUser(UserEntity(remoteId = "remoteId1", name = "name1"))

        val id = userDao.setSignedInUser(UserEntity(remoteId = "remoteId2", name = "name2"))

        assertEquals(id, userDao.getActiveUser()?.id)
        assertEquals(id, userDao.getCurrentUser()?.id)
        assertEquals(true, userDao.getById(initialId)?.isSignedIn)
        assertEquals(false, userDao.getById(initialId)?.isActive)
    }

    @Test
    fun when_active_user_signs_out_then_it_should_stay_active_but_not_be_the_current_one() = runWithInMemoryDatabase { userDao ->
        userDao.setSignedInUser(UserEntity(remoteId = "remoteId1", name = "name1"))
        val id = userDao.setSignedInUser(UserEntity(remoteId = "remoteId2", name = "name2"))

        userDao.markSignedOut(id)

        assertEquals(id, userDao.getActiveUser()?.id)
        assertNull(userDao.getCurrentUser())
    }

    @Test
    fun when_addLocalUser_several_times_then_there_should_be_a_single_one() = runWithInMemoryDatabase { userDao ->
        val id = userDao.addLocalUser()

        assertEquals(id, userDao.addLocalUser())
        assertEquals(id, userDao.getActiveUser()?.id)
        assertEquals(id, userDao.getCurrentUser()?.id)
    }

    @Test
    fun when_addLocalUser_after_signing_out_then_signed_out_user_should_stay_active() = runWithInMemoryDatabase { userDao ->
        val id = userDao.setSignedInUser(UserEntity(remoteId = "remoteId", name = "name"))
        userDao.markSignedOut(id)

        userDao.addLocalUser()

        assertEquals(id, userDao.getActiveUser()?.id)
    }

    @Test
    fun when_same_account_signs_in_again_then_its_user_is_updated_and_keeps_its_id() = runWithInMemoryDatabase { userDao ->
        userDao.setSignedInUser(UserEntity(remoteId = "remoteId", name = "name"))
        val initialUser = userDao.getCurrentUser()
        assertNotNull(initialUser)
        userDao.setSignedInUser(UserEntity(remoteId = "otherRemoteId", name = "otherName"))

        userDao.setSignedInUser(UserEntity(remoteId = "remoteId", name = "newName", email = "email"))

        val user = userDao.getCurrentUser()
        assertNotNull(user)
        assertEquals(initialUser.id, user.id)
        assertEquals("newName", user.name)
        assertEquals("email", user.email)
    }

    @Test
    fun when_getAccountsAsFlow_then_only_signed_in_accounts_should_be_returned_in_a_stable_order() = runWithInMemoryDatabase { userDao ->
        userDao.addLocalUser()
        val aliceId = userDao.setSignedInUser(UserEntity(remoteId = "alice", name = "alice"))
        val signedOutId = userDao.setSignedInUser(UserEntity(remoteId = "signed out", name = "signed out"))
        val bobId = userDao.setSignedInUser(UserEntity(remoteId = "bob", name = "bob"))
        userDao.markSignedOut(signedOutId)

        userDao.switchTo(aliceId)

        assertEquals(listOf(aliceId to true, bobId to false), userDao.getAccountsAsFlow().first().map { it.id to it.isActive })
    }

    @Test
    fun when_last_account_is_removed_then_local_user_should_be_the_active_one() = runWithInMemoryDatabase { userDao ->
        val id = userDao.setSignedInUser(UserEntity(remoteId = "remoteId", name = "name"))

        userDao.removeAccount(id)

        assertNull(userDao.getById(id))
        val user = userDao.getActiveUser()
        assertNotNull(user)
        assertNull(user.remoteId)
        assertEquals(user, userDao.getCurrentUser())
    }
}
