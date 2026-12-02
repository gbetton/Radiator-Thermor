package com.thermor.radiator.feature.passwordreset

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thermor.radiator.R
import com.thermor.radiator.feature.passwordreset.data.PasswordResetError
import com.thermor.radiator.ui.theme.RadiatorTheme

/**
 * Password reset: connects [PasswordResetScreen] to its [PasswordResetViewModel]. [onDone] receives the
 * account address once the new password is saved; the back arrow and the system back gesture call [onBack].
 */
@Composable
fun PasswordResetRoute(
    viewModel: PasswordResetViewModel,
    onBack: () -> Unit,
    onDone: (email: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    LaunchedEffect(state.isDone) {
        if (state.isDone) onDone(state.email)
    }
    PasswordResetScreen(
        state = state,
        actions =
            PasswordResetActions(
                onBack = onBack,
                onEmailChange = viewModel::onEmailChange,
                onCodeChange = viewModel::onCodeChange,
                onPasswordChange = viewModel::onPasswordChange,
                onConfirmationChange = viewModel::onConfirmationChange,
                onSendCode = viewModel::sendCode,
                onResendCode = viewModel::resendCode,
                onValidateCode = viewModel::validateCode,
                onSavePassword = viewModel::savePassword,
            ),
        modifier = modifier,
    )
}

/** User actions on the password reset screen. */
data class PasswordResetActions(
    val onBack: () -> Unit = {},
    val onEmailChange: (String) -> Unit = {},
    val onCodeChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onConfirmationChange: (String) -> Unit = {},
    val onSendCode: () -> Unit = {},
    val onResendCode: () -> Unit = {},
    val onValidateCode: () -> Unit = {},
    val onSavePassword: () -> Unit = {},
)

@Composable
fun PasswordResetScreen(
    state: PasswordResetUiState,
    actions: PasswordResetActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        Header(onBack = actions.onBack)
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text =
                    stringResource(
                        R.string.password_reset_step,
                        state.step.ordinal + 1,
                        PasswordResetStep.entries.size,
                    ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            when (state.step) {
                PasswordResetStep.EMAIL -> EmailStep(state, actions)
                PasswordResetStep.CODE -> CodeStep(state, actions)
                PasswordResetStep.NEW_PASSWORD -> NewPasswordStep(state, actions)
            }
            state.error?.let { error ->
                Text(
                    text = stringResource(error.messageRes(state.step)),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            StepButtons(state, actions)
        }
    }
}

@Composable
private fun Header(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 24.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.password_reset_back),
            )
        }
        Text(
            text = stringResource(R.string.password_reset_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/** The step's main button, plus "Renvoyer le code" on the code step. */
@Composable
private fun ColumnScope.StepButtons(
    state: PasswordResetUiState,
    actions: PasswordResetActions,
) {
    val (label, onClick) =
        when (state.step) {
            PasswordResetStep.EMAIL -> R.string.password_reset_send_code to actions.onSendCode
            PasswordResetStep.CODE -> R.string.password_reset_validate_code to actions.onValidateCode
            PasswordResetStep.NEW_PASSWORD -> R.string.password_reset_save to actions.onSavePassword
        }
    SubmitButton(label, state, onClick)
    if (state.step == PasswordResetStep.CODE) {
        TextButton(
            onClick = actions.onResendCode,
            enabled = !state.isLoading,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text(text = stringResource(R.string.password_reset_resend_code))
        }
    }
}

@Composable
private fun SubmitButton(
    @StringRes label: Int,
    state: PasswordResetUiState,
    onClick: () -> Unit,
) {
    Button(onClick = onClick, enabled = !state.isLoading, modifier = Modifier.fillMaxWidth()) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(text = stringResource(label))
        }
    }
}

@StringRes
private fun PasswordResetError.messageRes(step: PasswordResetStep): Int =
    when (this) {
        PasswordResetError.NETWORK -> {
            R.string.password_reset_error_network
        }

        PasswordResetError.SERVICE_UNAVAILABLE -> {
            R.string.password_reset_error_service_unavailable
        }

        PasswordResetError.REJECTED -> {
            when (step) {
                PasswordResetStep.EMAIL -> R.string.password_reset_error_email_rejected
                PasswordResetStep.CODE -> R.string.password_reset_error_code_rejected
                PasswordResetStep.NEW_PASSWORD -> R.string.password_reset_error_password_rejected
            }
        }
    }

@Preview
@Composable
private fun PasswordResetScreenPreview() {
    RadiatorTheme {
        PasswordResetScreen(
            state = PasswordResetUiState(step = PasswordResetStep.CODE, email = "jane@example.com"),
            actions = PasswordResetActions(),
        )
    }
}
