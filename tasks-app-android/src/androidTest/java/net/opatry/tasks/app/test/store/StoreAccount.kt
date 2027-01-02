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

package net.opatry.tasks.app.test.store

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.opatry.google.tasks.TaskListsApi
import net.opatry.google.tasks.TasksApi
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.TaskSynchronizer
import net.opatry.tasks.data.UserDao
import net.opatry.tasks.data.entity.UserEntity
import org.koin.core.context.loadKoinModules
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import java.io.File
import java.lang.reflect.Proxy

private const val AVATAR_ASSET = "store/avatar.png"

/** Fails every call, as without network: the app then keeps its local data, and shows no error. */
private inline fun <reified T : Any> unreachable(): T = T::class.java.cast(
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        throw IllegalStateException("No request during the store capture: ${method.name}")
    }
)!!

private object StoreAccountConnector : AccountConnector {
    override suspend fun isIdentificationNeeded() = false
    override suspend fun identifyAccount() = true
    override suspend fun isConnected(accountId: Long) = true
    override suspend fun signOut(accountId: Long) = Unit
    override fun getTaskListsApi(accountId: Long) = unreachable<TaskListsApi>()
    override fun getTasksApi(accountId: Long) = unreachable<TasksApi>()
}

/** Signs in the account of the store listing, without Google: no request leaves the device. Returns its id. */
internal fun signInStoreAccount(): Long {
    loadKoinModules(
        module {
            single<AccountConnector> { StoreAccountConnector }
            // already created with the real one when the app started
            singleOf(::TaskSynchronizer)
            singleOf(::TaskRepository)
        }
    )

    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val avatar = File(instrumentation.targetContext.cacheDir, "store_avatar.png")
    instrumentation.context.assets.open(AVATAR_ASSET).use { input ->
        avatar.outputStream().use(input::copyTo)
    }
    return runBlocking {
        KoinPlatform.getKoin().get<UserDao>().setSignedInUser(
            UserEntity(
                remoteId = "store-capture",
                name = "Taskfolio",
                email = "taskfolio.app@gmail.com",
                avatarUrl = Uri.fromFile(avatar).toString(),
                isSignedIn = true,
            )
        )
    }
}
