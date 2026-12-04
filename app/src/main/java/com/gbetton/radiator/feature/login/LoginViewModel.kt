package com.gbetton.radiator.feature.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.gbetton.radiator.appContainer
import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the landing page shows. */
data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val rememberCredentials: Boolean = false,
    val hasSavedCredentials: Boolean = false,
    val isLoading: Boolean = false,
    val usernameMissing: Boolean = false,
    val passwordMissing: Boolean = false,
    val error: LoginError? = null,
    /** Shown after a password reset or an account creation, until the user edits the form or signs in. */
    val confirmation: LoginConfirmation? = null,
    /** Username of the signed-in account, or null while signed out. */
    val signedInAs: String? = null,
    /** True while the app signs in on its own at launch, with the remembered credentials. */
    val isReconnecting: Boolean = false,
    /** True when signing in on its own failed: [error] tells why, until the user edits the form or signs in. */
    val reconnectFailed: Boolean = false,
)

/** Why the user is back on the login screen, from another screen. */
enum class LoginConfirmation {
    /** The user chose a new password. */
    PASSWORD_RESET,

    /** The user created an account. */
    ACCOUNT_CREATED,
}

/**
 * Signs the user in with their Cozytouch account and manages the saved credentials: they are
 * saved only after a successful login with "remember me" checked, and deleted when the user signs
 * in without it or asks to delete them.
 */
class LoginViewModel(
    private val loginRepository: LoginRepository,
    private val credentialStore: CredentialStore,
    private val statusScheduler: RadiatorStatusScheduler,
    private val autoReconnect: AutoReconnectStore,
    /** Signs in on its own at launch, sharing one sign in with the background work that may run then. */
    private val session: RememberedSession,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    // Known from the first frame, so the login form never shows for a moment before « Connexion… ».
    private val _uiState =
        MutableStateFlow(LoginUiState(isReconnecting = autoReconnect.enabled && credentialStore.hasSaved()))
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val (saved, reconnect) = withContext(ioDispatcher) { credentialStore.load() to autoReconnect.enabled }
            if (saved == null || !reconnect) _uiState.update { it.copy(isReconnecting = false) }
            if (saved == null) return@launch
            if (reconnect) {
                // Signs in on its own with the remembered credentials, unless the user logged out last time.
                _uiState.update { it.copy(isReconnecting = true) }
                when (val result = session.signInAgain()) {
                    LoginResult.Success -> {
                        onSignedIn(saved, remember = true)
                        _uiState.update { it.copy(isReconnecting = false) }
                        return@launch
                    }

                    is LoginResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isReconnecting = false,
                                reconnectFailed = true,
                                error = result.error,
                            )
                        }
                    }

                    // The credentials were deleted or the user logged out meanwhile: the form shows.
                    null -> {
                        _uiState.update { it.copy(isReconnecting = false) }
                        // Deleted credentials must not come back in the form.
                        if (withContext(ioDispatcher) { credentialStore.load() } == null) return@launch
                    }
                }
            }
            _uiState.update { state ->
                // Do not overwrite what the user started typing while the credentials were loading.
                if (state.username.isNotEmpty() || state.password.isNotEmpty()) {
                    state.copy(hasSavedCredentials = true)
                } else {
                    state.copy(
                        username = saved.username,
                        password = saved.password,
                        rememberCredentials = true,
                        hasSavedCredentials = true,
                    )
                }
            }
        }
    }

    fun onUsernameChange(username: String) {
        _uiState.update {
            it.copy(
                username = username,
                usernameMissing = false,
                error = null,
                confirmation = null,
                reconnectFailed = false,
            )
        }
    }

    fun onPasswordChange(password: String) {
        _uiState.update {
            it.copy(
                password = password,
                passwordMissing = false,
                error = null,
                confirmation = null,
                reconnectFailed = false,
            )
        }
    }

    fun onRememberCredentialsChange(remember: Boolean) {
        _uiState.update { it.copy(rememberCredentials = remember) }
    }

    fun signIn() {
        val state = _uiState.value
        if (state.isLoading) return
        val credentials = Credentials(username = state.username.trim(), password = state.password)
        val usernameMissing = credentials.username.isEmpty()
        val passwordMissing = credentials.password.isEmpty()
        if (usernameMissing || passwordMissing) {
            _uiState.update { it.copy(usernameMissing = usernameMissing, passwordMissing = passwordMissing) }
            return
        }
        _uiState.update { it.copy(isLoading = true, error = null, confirmation = null, reconnectFailed = false) }
        viewModelScope.launch {
            when (val result = loginRepository.login(credentials)) {
                LoginResult.Success -> onSignedIn(credentials, state.rememberCredentials)
                is LoginResult.Failure -> _uiState.update { it.copy(isLoading = false, error = result.error) }
            }
        }
    }

    fun deleteSavedCredentials() {
        // Without saved credentials, the background check cannot sign in anymore.
        statusScheduler.stop()
        viewModelScope.launch {
            withContext(ioDispatcher) { credentialStore.clear() }
            _uiState.update {
                it.copy(username = "", password = "", rememberCredentials = false, hasSavedCredentials = false)
            }
        }
    }

    /** Called after a password reset: the user signs in again with [email] and the new password. */
    fun onPasswordReset(email: String) = returnWith(email, LoginConfirmation.PASSWORD_RESET)

    /** Called after an account creation: the user signs in with the new account's [email] and password. */
    fun onAccountCreated(email: String) = returnWith(email, LoginConfirmation.ACCOUNT_CREATED)

    private fun returnWith(
        email: String,
        confirmation: LoginConfirmation,
    ) {
        _uiState.update {
            it.copy(
                username = email,
                password = "",
                usernameMissing = false,
                passwordMissing = false,
                error = null,
                confirmation = confirmation,
            )
        }
    }

    /**
     * Back to the login screen, after the session expired or when the user logs out. A logout ([logOut])
     * also stops the app from signing in again on its own with the remembered credentials, until the next
     * sign in.
     */
    fun signOut(logOut: Boolean = false) {
        if (logOut) autoReconnect.enabled = false
        statusScheduler.stop()
        loginRepository.logout()
        _uiState.update { state ->
            state.copy(
                signedInAs = null,
                password = if (state.hasSavedCredentials) state.password else "",
            )
        }
    }

    private suspend fun onSignedIn(
        credentials: Credentials,
        remember: Boolean,
    ) {
        withContext(ioDispatcher) {
            if (remember) credentialStore.save(credentials) else credentialStore.clear()
            // Signing in, by hand or on its own, lets the app sign in again on its own later.
            autoReconnect.enabled = true
        }
        // The background status check signs in again by itself, so it needs remembered credentials.
        if (remember) statusScheduler.start() else statusScheduler.stop()
        _uiState.update {
            it.copy(
                isLoading = false,
                signedInAs = credentials.username,
                hasSavedCredentials = remember,
                // Filled in here too for a sign in on its own, so the form is ready if the user logs out.
                username = credentials.username,
                rememberCredentials = remember,
                password = if (remember) credentials.password else "",
            )
        }
    }

    companion object {
        val Factory =
            viewModelFactory {
                initializer {
                    val container = appContainer()
                    LoginViewModel(
                        container.loginRepository,
                        container.credentialStore,
                        container.radiatorStatusScheduler,
                        container.autoReconnectStore,
                        container.rememberedSession,
                    )
                }
            }
    }
}
