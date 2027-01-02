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

package net.opatry.tasks.presentation

import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.CredentialsStorage
import net.opatry.tasks.NowProvider
import net.opatry.tasks.TokenCache
import net.opatry.tasks.app.auth.AccountCredentialsStorage
import net.opatry.tasks.app.auth.SignInExpiration
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.presentation.UserViewModel
import net.opatry.tasks.app.presentation.model.AccountUIModel
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.UserDao
import net.opatry.tasks.data.entity.UserEntity
import net.opatry.test.MainDispatcherRule
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mock
import org.mockito.Mockito.lenient
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import java.security.ProviderException

private const val LOCAL_USER_ID = 42L

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(MockitoJUnitRunner::class)
class UserViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Mock
    private lateinit var userDao: UserDao

    @Mock
    private lateinit var credentialsStorage: AccountCredentialsStorage

    @Mock
    private lateinit var unidentifiedCredentials: CredentialsStorage

    @Mock
    private lateinit var accountConnector: AccountConnector

    @Mock
    private lateinit var nowProvider: NowProvider

    @Mock
    private lateinit var logger: Logger

    @Mock
    private lateinit var taskRepository: TaskRepository

    private val signInExpiration = SignInExpiration()

    private lateinit var viewModel: UserViewModel

    private val accountIdentifications = MutableSharedFlow<Unit>()

    private val users = MutableStateFlow(emptyList<UserEntity>())
    private val accountIdsWithUnsentChanges = MutableStateFlow(emptySet<Long>())

    @Before
    fun setUpAccountChange() {
        // not all tests change the account
        lenient().`when`(runBlocking { taskRepository.changeAccount(any()) }).doSuspendableAnswer {
            it.getArgument<suspend () -> Unit>(0).invoke()
        }
        given(userDao.getAccountsAsFlow()).willReturn(users)
        given(taskRepository.accountIdsWithUnsentChanges).willReturn(accountIdsWithUnsentChanges)
        given(taskRepository.accountIdentifications).willReturn(accountIdentifications)
        lenient().`when`(credentialsStorage.unidentified).thenReturn(unidentifiedCredentials)
        viewModel = UserViewModel(
            logger,
            userDao,
            credentialsStorage,
            accountConnector,
            nowProvider,
            taskRepository,
            signInExpiration,
        )
    }

    private suspend fun givenCurrentUser(remoteId: String?, isConnected: Boolean = true) {
        given(userDao.getCurrentUser()).willReturn(
            UserEntity(id = LOCAL_USER_ID, remoteId = remoteId, name = "name", email = "email", avatarUrl = "avatarUrl")
        )
        lenient().`when`(accountConnector.isConnected(LOCAL_USER_ID)).thenReturn(isConnected)
    }

    private fun signIn(): Deferred<Boolean> {
        given(nowProvider.now()).willReturn(Instant.fromEpochMilliseconds(42L))
        return viewModel.signIn(
            GoogleAuthenticator.OAuthToken(
                accessToken = "accessToken",
                expiresIn = 10L,
                idToken = "idToken",
                refreshToken = "refreshToken",
                scope = "scope",
                tokenType = GoogleAuthenticator.OAuthToken.TokenType.Bearer,
            )
        )
    }

    @Test
    fun `skipSignIn updates state to Unsigned and adds the local user`() = runTest {
        viewModel.skipSignIn()
        advanceUntilIdle()

        then(userDao).should().addLocalUser()
        assertEquals(UserState.Unsigned, viewModel.state.value)
    }

    @Test
    fun `signIn stores token before identifying the account then updates state`() = runTest {
        given(accountConnector.identifyAccount()).willReturn(true)
        givenCurrentUser("remoteId")

        signIn()
        advanceUntilIdle()

        inOrder(unidentifiedCredentials, accountConnector) {
            verify(unidentifiedCredentials).store(
                TokenCache(
                    accessToken = "accessToken",
                    refreshToken = "refreshToken",
                    expirationTimeMillis = 42L + 10L.seconds.inWholeMilliseconds,
                )
            )
            verify(accountConnector).identifyAccount()
        }
        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)
    }

    @Test
    fun `signIn updates state to Unsigned when the account can't be identified`() = runTest {
        given(accountConnector.identifyAccount()).willReturn(false)

        signIn()
        advanceUntilIdle()

        verify(unidentifiedCredentials).store(any())
        assertEquals(UserState.Unsigned, viewModel.state.value)
    }

    @Test
    fun `signIn fails without crashing when the token can't be stored`() = runTest {
        given(unidentifiedCredentials.store(any())).willThrow(ProviderException("Keystore operation failed"))

        val isStored = signIn()
        advanceUntilIdle()

        assertEquals(false, isStored.await())
        then(accountConnector).should(never()).identifyAccount()
        assertEquals(UserState.Unsigned, viewModel.state.value)
    }

    @Test
    fun `user is signed in once the account is finally identified`() = runTest {
        given(accountConnector.identifyAccount()).willReturn(false)
        signIn()
        advanceUntilIdle()

        givenCurrentUser("remoteId")
        accountIdentifications.emit(Unit)
        advanceUntilIdle()

        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)
    }

    @Test
    fun `signOut forgets the account and updates state to Unsigned when it was the last one`() = runTest {
        viewModel.signOut(LOCAL_USER_ID)
        advanceUntilIdle()

        then(taskRepository).should().signOut(LOCAL_USER_ID)
        assertEquals(UserState.Unsigned, viewModel.state.value)
    }

    @Test
    fun `user stays signed in with another account after signing out of one`() = runTest {
        givenCurrentUser("remoteId")

        viewModel.signOut(LOCAL_USER_ID + 1)
        advanceUntilIdle()

        then(taskRepository).should().signOut(LOCAL_USER_ID + 1)
        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)
    }

    @Test
    fun `switchAccount shows the other account without waiting for ongoing requests`() = runTest {
        givenCurrentUser("remoteId")

        viewModel.switchAccount(LOCAL_USER_ID)
        advanceUntilIdle()

        then(userDao).should().switchTo(LOCAL_USER_ID)
        then(taskRepository).should(never()).changeAccount(any())
        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)
    }

    @Test
    fun `accounts tell which one is active, has to sign in again or has unsent changes`() = runTest {
        users.value = listOf(
            UserEntity(id = 1, remoteId = "alice", name = "alice", isSignedIn = true, isActive = true),
            UserEntity(id = 2, remoteId = "bob", name = "bob", isSignedIn = true),
        )
        accountIdsWithUnsentChanges.value = setOf(2)
        given(accountConnector.isConnected(1)).willReturn(true)
        given(accountConnector.isConnected(2)).willReturn(true)
        val collection = launch { viewModel.accounts.collect { } }
        advanceUntilIdle()

        val alice = AccountUIModel(id = 1, name = "alice", isActive = true)
        assertEquals(listOf(alice, AccountUIModel(id = 2, name = "bob", hasUnsentChanges = true)), viewModel.accounts.value)

        given(accountConnector.isConnected(2)).willReturn(false)
        signInExpiration.notifyExpired(2)
        advanceUntilIdle()

        assertEquals(
            listOf(alice, AccountUIModel(id = 2, name = "bob", isConnected = false, hasUnsentChanges = true)),
            viewModel.accounts.value,
        )
        collection.cancel()
    }

    @Test
    fun `account whose profile can't be loaded is pending and the previous one stays signed in`() = runTest {
        givenCurrentUser("remoteId")
        given(accountConnector.identifyAccount()).willReturn(false)
        given(accountConnector.isIdentificationNeeded()).willReturn(true)

        signIn()
        advanceUntilIdle()
        assertEquals(true, viewModel.isAccountPending.value)
        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)

        given(accountConnector.isIdentificationNeeded()).willReturn(false)
        accountIdentifications.emit(Unit)
        advanceUntilIdle()
        assertEquals(false, viewModel.isAccountPending.value)
    }

    @Test
    fun `refreshUserState updates state to Newcomer when no current user exists`() = runTest {
        given(userDao.getCurrentUser()).willReturn(null)

        viewModel.refreshUserState()
        advanceUntilIdle()

        assertEquals(UserState.Newcomer, viewModel.state.value)
    }

    @Test
    fun `refreshUserState identifies the account when it couldn't be before`() = runTest {
        viewModel.refreshUserState()
        advanceUntilIdle()

        then(taskRepository).should().identifyAccount()
    }

    @Test
    fun `refreshUserState updates state to Unsigned when current user has no remote ID`() = runTest {
        givenCurrentUser(remoteId = null)

        viewModel.refreshUserState()
        advanceUntilIdle()

        assertEquals(UserState.Unsigned, viewModel.state.value)
    }

    @Test
    fun `refreshUserState updates state to SignedIn when current user has a remote ID`() = runTest {
        givenCurrentUser("remoteId")

        viewModel.refreshUserState()
        advanceUntilIdle()

        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)
    }

    @Test
    fun `refreshUserState updates state to Unsigned when credentials were refused`() = runTest {
        givenCurrentUser("remoteId", isConnected = false)

        viewModel.refreshUserState()
        advanceUntilIdle()

        assertEquals(UserState.Unsigned, viewModel.state.value)
    }

    private suspend fun TestScope.expire(accountId: Long, isActive: Boolean) {
        givenCurrentUser("remoteId")
        viewModel.refreshUserState()
        advanceUntilIdle()

        givenCurrentUser("remoteId", isConnected = !isActive)
        signInExpiration.notifyExpired(accountId)
        advanceUntilIdle()
    }

    @Test
    fun `user is Unsigned once credentials are refused but the account is remembered`() = runTest {
        expire(LOCAL_USER_ID, isActive = true)

        assertEquals(UserState.Unsigned, viewModel.state.value)
        // needed to keep its unsent changes
        then(taskRepository).should(never()).signOut(any())
    }

    @Test
    fun `user stays signed in when credentials of another account are refused`() = runTest {
        expire(LOCAL_USER_ID + 1, isActive = false)

        assertEquals(UserState.SignedIn("name", "email", "avatarUrl"), viewModel.state.value)
    }
}
