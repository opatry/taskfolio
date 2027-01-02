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

package net.opatry.tasks.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.TokenCache
import net.opatry.tasks.app.auth.AccountCredentialsStorage
import net.opatry.tasks.app.auth.SignInExpiration
import net.opatry.tasks.app.presentation.model.AccountUIModel
import net.opatry.tasks.data.AccountConnector
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.UserDao
import kotlin.time.Duration.Companion.seconds


sealed interface UserState {
    data class SignedIn(
        val name: String,
        val email: String? = null,
        val avatarUrl: String? = null,
    ) : UserState

    data object Newcomer : UserState
    data object Unsigned : UserState
}

class UserViewModel(
    private val logger: Logger,
    private val userDao: UserDao,
    private val credentialsStorage: AccountCredentialsStorage,
    private val accountConnector: AccountConnector,
    private val nowProvider: NowProvider,
    private val taskRepository: TaskRepository,
    private val signInExpiration: SignInExpiration,
) : ViewModel() {

    private val _state = MutableStateFlow<UserState?>(null)
    val state = _state.asStateFlow()

    /** Incremented when what isn't in the database might have changed. */
    private val credentialsVersion = MutableStateFlow(0)

    /** Accounts user signed in with, `null` until they are known. */
    val accounts: StateFlow<List<AccountUIModel>?> = combine(
        userDao.getAccountsAsFlow(),
        taskRepository.accountIdsWithUnsentChanges,
        credentialsVersion,
    ) { users, accountIdsWithUnsentChanges, _ ->
        users.map { user ->
            AccountUIModel(
                id = user.id,
                name = user.name,
                email = user.email,
                avatarUrl = user.avatarUrl,
                isActive = user.isActive,
                isConnected = accountConnector.isConnected(user.id),
                hasUnsentChanges = user.id in accountIdsWithUnsentChanges,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, null)

    private val _isAccountPending = MutableStateFlow(false)

    /** User signed in with an account whose profile couldn't be loaded yet, it's tried again at each sync. */
    val isAccountPending = _isAccountPending.asStateFlow()

    init {
        viewModelScope.launch {
            // the account is remembered, along with its unsent changes
            signInExpiration.events.collect {
                logger.logInfo("Sign in expired")
                onCredentialsChanged()
            }
        }
        viewModelScope.launch {
            taskRepository.accountIdentifications.collect { onCredentialsChanged() }
        }
    }

    private suspend fun onCredentialsChanged(unsignedState: UserState = UserState.Unsigned) {
        _state.value = getSignedInState() ?: unsignedState
        _isAccountPending.value = accountConnector.isIdentificationNeeded()
        credentialsVersion.update { it + 1 }
    }

    /** @return `null` when user isn't signed in, or has to sign in again. */
    private suspend fun getSignedInState(): UserState.SignedIn? = userDao.getCurrentUser()
        ?.takeIf { it.remoteId != null && accountConnector.isConnected(it.id) }
        ?.let { UserState.SignedIn(it.name, it.email, it.avatarUrl) }

    fun skipSignIn() {
        viewModelScope.launch {
            userDao.addLocalUser()
            _state.value = UserState.Unsigned
        }
    }

    /**
     * Adds an account, or reconnects it when it's already there, then makes it the active one.
     *
     * @return `false` if the credentials can't be stored on this device, nothing is changed then.
     */
    fun signIn(token: GoogleAuthenticator.OAuthToken): Deferred<Boolean> {
        val t0 = nowProvider.now()
        return viewModelScope.async {
            var isIdentified = false
            val isStored = try {
                taskRepository.changeAccount {
                    credentialsStorage.unidentified.store(
                        TokenCache(
                            token.accessToken,
                            token.refreshToken,
                            (t0 + token.expiresIn.seconds).toEpochMilliseconds()
                        )
                    )
                    isIdentified = accountConnector.identifyAccount()
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // the secure storage of the device is broken for instance
                logger.logError("Can't sign in", e)
                false
            }

            if (isStored) {
                logger.logInfo(if (isIdentified) "Signed in" else "Signed in without user info")
            }
            onCredentialsChanged()
            isStored
        }
    }

    /** Shows the task lists of another account. */
    fun switchAccount(accountId: Long): Job = viewModelScope.launch {
        userDao.switchTo(accountId)
        onCredentialsChanged()
    }

    /** Removes an account from the device, along with its data. Changes not sent yet are lost. */
    fun signOut(accountId: Long) {
        viewModelScope.launch {
            taskRepository.signOut(accountId)
            logger.logInfo("Signed out")
            onCredentialsChanged()
        }
    }

    fun refreshUserState() {
        viewModelScope.launch {
            onCredentialsChanged(unsignedState = if (userDao.getCurrentUser() == null) UserState.Newcomer else UserState.Unsigned)
            // the state is updated again if it succeeds
            taskRepository.identifyAccount()
        }
    }
}
