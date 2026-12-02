package com.thermor.radiator.feature.passwordreset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.thermor.radiator.RadiatorApplication
import com.thermor.radiator.feature.passwordreset.data.PasswordResetError
import com.thermor.radiator.feature.passwordreset.data.PasswordResetRepository
import com.thermor.radiator.feature.passwordreset.data.PasswordResetResult
import com.thermor.radiator.feature.passwordreset.data.ResetToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The three steps of a password reset. */
enum class PasswordResetStep {
    /** The user confirms the address that receives the code. */
    EMAIL,

    /** The user types the code received by email. */
    CODE,

    /** The user chooses a new password. */
    NEW_PASSWORD,
}

/** What the password reset screen shows. */
data class PasswordResetUiState(
    val step: PasswordResetStep = PasswordResetStep.EMAIL,
    val email: String = "",
    val code: String = "",
    val password: String = "",
    val confirmation: String = "",
    val isLoading: Boolean = false,
    val emailMissing: Boolean = false,
    val codeMissing: Boolean = false,
    val passwordMissing: Boolean = false,
    val passwordsDiffer: Boolean = false,
    /** True once a new code was sent from the code step. */
    val codeResent: Boolean = false,
    val error: PasswordResetError? = null,
    /** True once the new password is saved: the screen then closes. */
    val isDone: Boolean = false,
)

/**
 * Walks the user through a password reset: send a code to the email address, check the code, then save
 * the new password. [initialEmail] is the address typed on the login screen, if any.
 */
class PasswordResetViewModel(
    private val repository: PasswordResetRepository,
    initialEmail: String,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PasswordResetUiState(email = initialEmail.trim()))
    val uiState: StateFlow<PasswordResetUiState> = _uiState.asStateFlow()

    private var resetToken: ResetToken? = null

    fun onEmailChange(email: String) {
        _uiState.update { it.copy(email = email, emailMissing = false, error = null) }
    }

    /** Keeps only digits, up to the [CODE_LENGTH] of the emailed code. */
    fun onCodeChange(code: String) {
        val digits = code.filter(Char::isDigit).take(CODE_LENGTH)
        _uiState.update { it.copy(code = digits, codeMissing = false, error = null) }
    }

    fun onPasswordChange(password: String) {
        _uiState.update { it.copy(password = password, passwordMissing = false, passwordsDiffer = false, error = null) }
    }

    fun onConfirmationChange(confirmation: String) {
        _uiState.update { it.copy(confirmation = confirmation, passwordsDiffer = false, error = null) }
    }

    /** Sends the code, then moves to the code step. */
    fun sendCode() {
        val email = _uiState.value.email.trim()
        if (email.isEmpty()) {
            _uiState.update { it.copy(emailMissing = true) }
            return
        }
        run({ repository.requestCode(email) }) {
            _uiState.update { state -> state.copy(step = PasswordResetStep.CODE, email = email, code = "") }
        }
    }

    /** Sends a new code to the same address, from the code step. */
    fun resendCode() {
        run({ repository.requestCode(_uiState.value.email) }) {
            _uiState.update { it.copy(code = "", codeResent = true) }
        }
    }

    /** Checks the code, then moves to the new password step. */
    fun validateCode() {
        val state = _uiState.value
        val code = state.code.trim()
        if (code.isEmpty()) {
            _uiState.update { it.copy(codeMissing = true) }
            return
        }
        run({ repository.validateCode(state.email, code) }) { token ->
            resetToken = token
            _uiState.update { it.copy(step = PasswordResetStep.NEW_PASSWORD, codeResent = false) }
        }
    }

    /** Saves the new password, then closes the screen. */
    fun savePassword() {
        val state = _uiState.value
        val token = resetToken ?: return
        val passwordMissing = state.password.isEmpty()
        val passwordsDiffer = !passwordMissing && state.password != state.confirmation
        if (passwordMissing || passwordsDiffer) {
            _uiState.update { it.copy(passwordMissing = passwordMissing, passwordsDiffer = passwordsDiffer) }
            return
        }
        run({ repository.updatePassword(token, state.password) }) {
            _uiState.update { it.copy(isDone = true, password = "", confirmation = "") }
        }
    }

    /** Runs [call] unless one is already running, shows its error, or hands its value to [onSuccess]. */
    private fun <T> run(
        call: suspend () -> PasswordResetResult<T>,
        onSuccess: (T) -> Unit,
    ) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null, codeResent = false) }
        viewModelScope.launch {
            when (val result = call()) {
                is PasswordResetResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    onSuccess(result.value)
                }

                is PasswordResetResult.Failure -> {
                    _uiState.update { it.copy(isLoading = false, error = result.error) }
                }
            }
        }
    }

    companion object {
        /** The emailed code has 6 digits. */
        const val CODE_LENGTH = 6

        fun factory(initialEmail: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val container = (checkNotNull(this[APPLICATION_KEY]) as RadiatorApplication).container
                    PasswordResetViewModel(container.passwordResetRepository, initialEmail)
                }
            }
    }
}
