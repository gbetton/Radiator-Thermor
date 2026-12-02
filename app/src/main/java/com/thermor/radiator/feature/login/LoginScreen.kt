package com.thermor.radiator.feature.login

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thermor.radiator.R
import com.thermor.radiator.feature.login.data.LoginError
import com.thermor.radiator.ui.theme.RadiatorTheme

/** Landing page: connects [LoginScreen] to its [LoginViewModel]. */
@Composable
fun LoginRoute(
    onForgotPassword: (email: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LoginScreen(
        state = state,
        actions =
            LoginActions(
                onUsernameChange = viewModel::onUsernameChange,
                onPasswordChange = viewModel::onPasswordChange,
                onRememberCredentialsChange = viewModel::onRememberCredentialsChange,
                onSignIn = viewModel::signIn,
                onDeleteSavedCredentials = viewModel::deleteSavedCredentials,
                onForgotPassword = { onForgotPassword(state.username) },
            ),
        modifier = modifier,
    )
}

/** User actions on the landing page. */
data class LoginActions(
    val onUsernameChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onRememberCredentialsChange: (Boolean) -> Unit = {},
    val onSignIn: () -> Unit = {},
    val onDeleteSavedCredentials: () -> Unit = {},
    val onForgotPassword: () -> Unit = {},
)

@Composable
fun LoginScreen(
    state: LoginUiState,
    actions: LoginActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LoginForm(state = state, actions = actions)
    }
}

@Composable
private fun LoginForm(
    state: LoginUiState,
    actions: LoginActions,
) {
    Text(text = stringResource(R.string.login_title), style = MaterialTheme.typography.headlineMedium)
    CredentialFields(state = state, actions = actions)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = state.rememberCredentials,
                    role = Role.Checkbox,
                    onValueChange = actions.onRememberCredentialsChange,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = state.rememberCredentials, onCheckedChange = null)
        Text(text = stringResource(R.string.login_remember), modifier = Modifier.padding(start = 8.dp))
    }
    if (state.passwordResetDone) {
        Text(
            text = stringResource(R.string.login_password_reset_done),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    state.error?.let { error ->
        Text(
            text = stringResource(error.messageRes()),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    Button(onClick = actions.onSignIn, enabled = !state.isLoading, modifier = Modifier.fillMaxWidth()) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(text = stringResource(R.string.login_submit))
        }
    }
    // Grouped so the secondary links sit closer to each other than the form's 16 dp spacing.
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(onClick = actions.onForgotPassword, enabled = !state.isLoading) {
            Text(text = stringResource(R.string.login_forgot_password))
        }
        if (state.hasSavedCredentials) {
            TextButton(onClick = actions.onDeleteSavedCredentials, enabled = !state.isLoading) {
                Text(text = stringResource(R.string.login_delete_saved))
            }
        }
    }
}

@Composable
private fun CredentialFields(
    state: LoginUiState,
    actions: LoginActions,
) {
    OutlinedTextField(
        value = state.username,
        onValueChange = actions.onUsernameChange,
        label = { Text(stringResource(R.string.login_username)) },
        isError = state.usernameMissing,
        supportingText =
            if (state.usernameMissing) {
                { Text(stringResource(R.string.login_username_missing)) }
            } else {
                null
            },
        singleLine = true,
        enabled = !state.isLoading,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentType = ContentType.Username },
    )
    OutlinedTextField(
        value = state.password,
        onValueChange = actions.onPasswordChange,
        label = { Text(stringResource(R.string.login_password)) },
        isError = state.passwordMissing,
        supportingText =
            if (state.passwordMissing) {
                { Text(stringResource(R.string.login_password_missing)) }
            } else {
                null
            },
        singleLine = true,
        enabled = !state.isLoading,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onSignIn() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentType = ContentType.Password },
    )
}

@StringRes
private fun LoginError.messageRes(): Int =
    when (this) {
        LoginError.INVALID_CREDENTIALS -> R.string.login_error_invalid_credentials
        LoginError.NETWORK -> R.string.login_error_network
        LoginError.TOO_MANY_REQUESTS -> R.string.login_error_too_many_requests
        LoginError.SERVICE_UNAVAILABLE -> R.string.login_error_service_unavailable
    }

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    RadiatorTheme {
        LoginScreen(
            state = LoginUiState(username = "jane@example.com", hasSavedCredentials = true),
            actions = LoginActions(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenErrorPreview() {
    RadiatorTheme {
        LoginScreen(
            state = LoginUiState(username = "jane@example.com", error = LoginError.INVALID_CREDENTIALS),
            actions = LoginActions(),
        )
    }
}
