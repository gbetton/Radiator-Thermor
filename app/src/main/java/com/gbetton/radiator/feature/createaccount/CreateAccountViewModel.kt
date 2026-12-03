package com.gbetton.radiator.feature.createaccount

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.gbetton.radiator.appContainer
import com.gbetton.radiator.feature.createaccount.data.AccountCreationError
import com.gbetton.radiator.feature.createaccount.data.AccountCreationRepository
import com.gbetton.radiator.feature.createaccount.data.AccountCreationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the account creation screen shows. */
data class CreateAccountUiState(
    val email: String = "",
    val password: String = "",
    val confirmation: String = "",
    val termsAccepted: Boolean = false,
    val isLoading: Boolean = false,
    val emailMissing: Boolean = false,
    val passwordMissing: Boolean = false,
    val passwordsDiffer: Boolean = false,
    val termsMissing: Boolean = false,
    val error: AccountCreationError? = null,
    /** True once the account is created: the screen then closes. */
    val isDone: Boolean = false,
) {
    /** Whether a field is missing or wrong, so the form cannot be sent. */
    val hasFormErrors: Boolean
        get() = listOf(emailMissing, passwordMissing, passwordsDiffer, termsMissing).any { it }
}

/**
 * Creates a Cozytouch account from an email address, a password typed twice and the acceptance of the
 * terms of use. [initialEmail] is the address typed on the login screen, if any.
 */
class CreateAccountViewModel(
    private val repository: AccountCreationRepository,
    initialEmail: String,
) : ViewModel() {
    private val _uiState = MutableStateFlow(CreateAccountUiState(email = initialEmail.trim()))
    val uiState: StateFlow<CreateAccountUiState> = _uiState.asStateFlow()

    fun onEmailChange(email: String) {
        _uiState.update { it.copy(email = email, emailMissing = false, error = null) }
    }

    fun onPasswordChange(password: String) {
        _uiState.update { it.copy(password = password, passwordMissing = false, passwordsDiffer = false, error = null) }
    }

    fun onConfirmationChange(confirmation: String) {
        _uiState.update { it.copy(confirmation = confirmation, passwordsDiffer = false, error = null) }
    }

    fun onTermsAcceptedChange(accepted: Boolean) {
        _uiState.update { it.copy(termsAccepted = accepted, termsMissing = false, error = null) }
    }

    /** Checks the form, then creates the account and closes the screen. */
    fun createAccount() {
        val state = _uiState.value
        if (state.isLoading) return
        val email = state.email.trim()
        val passwordMissing = state.password.isEmpty()
        val checked =
            state.copy(
                email = email,
                emailMissing = email.isEmpty(),
                passwordMissing = passwordMissing,
                passwordsDiffer = !passwordMissing && state.password != state.confirmation,
                termsMissing = !state.termsAccepted,
            )
        if (checked.hasFormErrors) {
            _uiState.value = checked
            return
        }
        _uiState.value = checked.copy(isLoading = true, error = null)
        viewModelScope.launch {
            when (val result = repository.createAccount(email, state.password)) {
                AccountCreationResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, isDone = true, password = "", confirmation = "") }
                }

                is AccountCreationResult.Failure -> {
                    _uiState.update { it.copy(isLoading = false, error = result.error) }
                }
            }
        }
    }

    companion object {
        fun factory(initialEmail: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { CreateAccountViewModel(appContainer().accountCreationRepository, initialEmail) }
            }
    }
}
