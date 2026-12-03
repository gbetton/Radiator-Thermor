package com.gbetton.radiator.feature.createaccount

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.createaccount.data.AccountCreationError
import com.gbetton.radiator.ui.component.BackHeader
import com.gbetton.radiator.ui.component.FormMessage
import com.gbetton.radiator.ui.component.FormTextField
import com.gbetton.radiator.ui.component.LoadingButton
import com.gbetton.radiator.ui.theme.RadiatorTheme

/** The Cozytouch terms of use that the user accepts by creating an account, as linked by the Cozytouch app. */
const val TERMS_OF_USE_URL = "https://www.thermor.fr/conditions-generales-d-utilisation-cozytouch"

/**
 * Account creation: connects [CreateAccountScreen] to its [CreateAccountViewModel]. [onDone] receives the
 * new account's address; the back arrow and the system back gesture call [onBack].
 */
@Composable
fun CreateAccountRoute(
    viewModel: CreateAccountViewModel,
    onBack: () -> Unit,
    onDone: (email: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    BackHandler(onBack = onBack)
    LaunchedEffect(state.isDone) {
        if (state.isDone) onDone(state.email)
    }
    CreateAccountScreen(
        state = state,
        actions =
            CreateAccountActions(
                onBack = onBack,
                onEmailChange = viewModel::onEmailChange,
                onPasswordChange = viewModel::onPasswordChange,
                onConfirmationChange = viewModel::onConfirmationChange,
                onTermsAcceptedChange = viewModel::onTermsAcceptedChange,
                onOpenTerms = { uriHandler.openUri(TERMS_OF_USE_URL) },
                onCreateAccount = viewModel::createAccount,
            ),
        modifier = modifier,
    )
}

/** User actions on the account creation screen. */
data class CreateAccountActions(
    val onBack: () -> Unit = {},
    val onEmailChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onConfirmationChange: (String) -> Unit = {},
    val onTermsAcceptedChange: (Boolean) -> Unit = {},
    val onOpenTerms: () -> Unit = {},
    val onCreateAccount: () -> Unit = {},
)

@Composable
fun CreateAccountScreen(
    state: CreateAccountUiState,
    actions: CreateAccountActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        BackHeader(title = stringResource(R.string.create_account_title), onBack = actions.onBack)
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FormTextField(
                value = state.email,
                onValueChange = actions.onEmailChange,
                label = R.string.create_account_email,
                error = R.string.create_account_email_missing.takeIf { state.emailMissing },
                enabled = !state.isLoading,
                keyboardType = KeyboardType.Email,
                contentType = ContentType.EmailAddress,
                imeAction = ImeAction.Next,
            )
            FormTextField(
                value = state.password,
                onValueChange = actions.onPasswordChange,
                label = R.string.create_account_password,
                error = R.string.create_account_password_missing.takeIf { state.passwordMissing },
                enabled = !state.isLoading,
                keyboardType = KeyboardType.Password,
                contentType = ContentType.NewPassword,
                imeAction = ImeAction.Next,
            )
            FormTextField(
                value = state.confirmation,
                onValueChange = actions.onConfirmationChange,
                label = R.string.create_account_confirmation,
                error = R.string.create_account_passwords_differ.takeIf { state.passwordsDiffer },
                enabled = !state.isLoading,
                keyboardType = KeyboardType.Password,
                contentType = ContentType.NewPassword,
                onDone = actions.onCreateAccount,
            )
            TermsOfUse(state = state, actions = actions)
            state.error?.let { FormMessage(text = stringResource(it.messageRes()), isError = true) }
            LoadingButton(
                text = stringResource(R.string.create_account_submit),
                isLoading = state.isLoading,
                onClick = actions.onCreateAccount,
            )
        }
    }
}

/** The checkbox to accept the terms of use, a link to read them, and the error when they are not accepted. */
@Composable
private fun TermsOfUse(
    state: CreateAccountUiState,
    actions: CreateAccountActions,
) {
    Column {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = state.termsAccepted,
                        enabled = !state.isLoading,
                        role = Role.Checkbox,
                        onValueChange = actions.onTermsAcceptedChange,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.termsAccepted, onCheckedChange = null, enabled = !state.isLoading)
            Text(text = stringResource(R.string.create_account_terms), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = actions.onOpenTerms) {
            Text(text = stringResource(R.string.create_account_read_terms))
        }
        if (state.termsMissing) {
            Text(
                text = stringResource(R.string.create_account_terms_missing),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@StringRes
private fun AccountCreationError.messageRes(): Int =
    when (this) {
        AccountCreationError.NETWORK -> R.string.create_account_error_network
        AccountCreationError.SERVICE_UNAVAILABLE -> R.string.create_account_error_service_unavailable
        AccountCreationError.EMAIL_TAKEN -> R.string.create_account_error_email_taken
        AccountCreationError.WEAK_PASSWORD -> R.string.create_account_error_weak_password
        AccountCreationError.REJECTED -> R.string.create_account_error_rejected
    }

@Preview
@Composable
private fun CreateAccountScreenPreview() {
    RadiatorTheme {
        CreateAccountScreen(
            state = CreateAccountUiState(email = "jane@example.com", termsMissing = true),
            actions = CreateAccountActions(),
        )
    }
}
