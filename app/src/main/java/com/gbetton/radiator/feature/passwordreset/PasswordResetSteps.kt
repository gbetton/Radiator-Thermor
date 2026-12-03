package com.gbetton.radiator.feature.passwordreset

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.gbetton.radiator.R

// The content of each step of the password reset screen, between the step number and the buttons.

@Composable
internal fun EmailStep(
    state: PasswordResetUiState,
    actions: PasswordResetActions,
) {
    ResetField(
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
    ResetField(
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
    ResetField(
        value = state.password,
        onValueChange = actions.onPasswordChange,
        label = R.string.password_reset_password,
        error = R.string.password_reset_password_missing.takeIf { state.passwordMissing },
        enabled = !state.isLoading,
        keyboardType = KeyboardType.Password,
        contentType = ContentType.NewPassword,
        imeAction = ImeAction.Next,
    )
    ResetField(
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

// One field style for the whole flow; the parameters are what differs from field to field.
@Suppress("LongParameterList")
@Composable
private fun ResetField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes error: Int?,
    enabled: Boolean,
    keyboardType: KeyboardType,
    contentType: ContentType,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it)) } },
        singleLine = true,
        enabled = enabled,
        visualTransformation =
            if (keyboardType == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth().semantics { this.contentType = contentType },
    )
}
