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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.opatry.google.auth.GoogleAuthenticator
import net.opatry.logging.Logger
import net.opatry.tasks.NowProvider
import net.opatry.tasks.TokenCache
import net.opatry.tasks.app.auth.AccountCredentialsStorage
import net.opatry.tasks.app.auth.SignInExpiration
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

    /** These changes are lost when signing out. */
    val hasUnsentChanges: Flow<Boolean>
        get() = taskRepository.hasUnsentChanges

    private val _state = MutableStateFlow<UserState?>(null)
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // the account is remembered, unsent changes must not go to another one at next sign in
            signInExpiration.events.collect { accountId ->
                logger.logInfo("Sign in expired")
                if (accountId == null || accountId == userDao.getActiveUser()?.id) {
                    _state.value = UserState.Unsigned
                }
            }
        }
        viewModelScope.launch {
            taskRepository.accountIdentifications.collect {
                _state.value = getSignedInState() ?: UserState.Unsigned
            }
        }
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

    fun signIn(token: GoogleAuthenticator.OAuthToken) {
        val t0 = nowProvider.now()
        viewModelScope.launch {
            var isIdentified = false
            taskRepository.changeAccount {
                credentialsStorage.unidentified.store(
                    TokenCache(
                        token.accessToken,
                        token.refreshToken,
                        (t0 + token.expiresIn.seconds).toEpochMilliseconds()
                    )
                )
                isIdentified = accountConnector.identifyAccount()
                // each account keeps its own changes
                false
            }

            logger.logInfo(if (isIdentified) "Signed in" else "Signed in without user info")
            _state.value = (if (isIdentified) getSignedInState() else null) ?: UserState.Unsigned
        }
    }

    fun signOut() {
        viewModelScope.launch {
            taskRepository.changeAccount {
                credentialsStorage.unidentified.store(TokenCache())
                userDao.getActiveUser()?.let { user ->
                    credentialsStorage.ofAccount(user.id).store(TokenCache())
                    userDao.clearSignedInStatus(user.id)
                }
                // never send changes made with an account to another one
                true
            }

            logger.logInfo("Signed out")
            _state.value = UserState.Unsigned
        }
    }

    fun refreshUserState() {
        viewModelScope.launch {
            _state.value = when {
                userDao.getCurrentUser() == null -> UserState.Newcomer
                else -> getSignedInState() ?: UserState.Unsigned
            }
            // the state is updated again if it succeeds
            taskRepository.identifyAccount()
        }
    }
}
