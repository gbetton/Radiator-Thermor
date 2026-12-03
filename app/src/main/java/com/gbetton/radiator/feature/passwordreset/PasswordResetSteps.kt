package com.gbetton.radiator.feature.passwordreset

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.gbetton.radiator.R
import com.gbetton.radiator.ui.component.FormTextField

// The content of each step of the password reset screen, between the step number and the buttons.

@Composable
internal fun EmailStep(
    state: PasswordResetUiState,
    actions: PasswordResetActions,
) {
    FormTextField(
        value = state.email,
        onValueChange = actions.onEmailChange,
        label = R.string.password_reset_email,
        error = R.string.password_reset_email_missing.takeIf { state.emailMissing },
        enabled = !state.isLoading,
        keyboardType = KeyboardType.Email,
        contentType = ContentType.EmailAddress,
        onDone = actions.onSendCode,
    )
}

@Composable
internal fun CodeStep(
    state: PasswordResetUiState,
    actions: PasswordResetActions,
) {
    Text(text = stringResource(R.string.password_reset_code_explanation, state.email))
    FormTextField(
        value = state.code,
        onValueChange = actions.onCodeChange,
        label = R.string.password_reset_code,
        error = R.string.password_reset_code_missing.takeIf { state.codeMissing },
        enabled = !state.isLoading,
        keyboardType = KeyboardType.Number,
        contentType = ContentType.SmsOtpCode,
        onDone = actions.onValidateCode,
    )
    if (state.codeResent) {
        Text(
            text = stringResource(R.string.password_reset_code_resent),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
internal fun NewPasswordStep(
    state: PasswordResetUiState,
    actions: PasswordResetActions,
) {
    Text(text = stringResource(R.string.password_reset_password_explanation))
    FormTextField(
        value = state.password,
        onValueChange = actions.onPasswordChange,
        label = R.string.password_reset_password,
        error = R.string.password_reset_password_missing.takeIf { state.passwordMissing },
        enabled = !state.isLoading,
        keyboardType = KeyboardType.Password,
        contentType = ContentType.NewPassword,
        imeAction = ImeAction.Next,
    )
    FormTextField(
        value = state.confirmation,
        onValueChange = actions.onConfirmationChange,
        label = R.string.password_reset_confirmation,
        error = R.string.password_reset_passwords_differ.takeIf { state.passwordsDiffer },
        enabled = !state.isLoading,
        keyboardType = KeyboardType.Password,
        contentType = ContentType.NewPassword,
        onDone = actions.onSavePassword,
    )
}
