package com.gbetton.radiator

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbetton.radiator.feature.addradiator.AddRadiatorRoute
import com.gbetton.radiator.feature.addradiator.AddRadiatorViewModel
import com.gbetton.radiator.feature.login.LoginRoute
import com.gbetton.radiator.feature.login.LoginViewModel
import com.gbetton.radiator.feature.passwordreset.PasswordResetRoute
import com.gbetton.radiator.feature.passwordreset.PasswordResetViewModel
import com.gbetton.radiator.feature.radiators.RadiatorsRoute
import com.gbetton.radiator.feature.radiators.RadiatorsViewModel
import com.gbetton.radiator.feature.settings.SettingsRoute
import com.gbetton.radiator.feature.settings.SettingsViewModel

/**
 * Shows the landing page or the password reset while signed out, and the radiator list, the settings or
 * the add flow once signed in.
 */
@Composable
fun RadiatorApp(
    modifier: Modifier = Modifier,
    loginViewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
    radiatorsViewModel: @Composable (account: String) -> RadiatorsViewModel = { account ->
        // One view model per account, so signing in with another account never shows the previous radiators.
        viewModel(key = "radiators-$account", factory = RadiatorsViewModel.Factory)
    },
    settingsViewModel: @Composable () -> SettingsViewModel = { viewModel(factory = SettingsViewModel.Factory) },
    passwordResetViewModel: @Composable (resetId: Int, email: String) -> PasswordResetViewModel = { resetId, email ->
        // A new key for each reset, so reopening the screen never shows the previous attempt.
        viewModel(key = "password-reset-$resetId", factory = PasswordResetViewModel.factory(email))
    },
    addRadiatorViewModel: @Composable (addId: Int) -> AddRadiatorViewModel = { addId ->
        // A new key each time the flow opens, so it always starts from the first step.
        viewModel(key = "add-radiator-$addId", factory = AddRadiatorViewModel.Factory)
    },
) {
    val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()
    val account = loginState.signedInAs
    if (account == null) {
        // Address passed to the password reset while it is open, or null while the landing page shows.
        var resetEmail by rememberSaveable { mutableStateOf<String?>(null) }
        var resetId by rememberSaveable { mutableIntStateOf(0) }
        val email = resetEmail
        if (email == null) {
            LoginRoute(
                onForgotPassword = {
                    resetId++
                    resetEmail = it
                },
                modifier = modifier,
                viewModel = loginViewModel,
            )
        } else {
            PasswordResetRoute(
                viewModel = passwordResetViewModel(resetId, email),
                onBack = { resetEmail = null },
                onDone = {
                    loginViewModel.onPasswordReset(it)
                    resetEmail = null
                },
                modifier = modifier,
            )
        }
    } else {
        SignedInApp(
            radiatorsViewModel = radiatorsViewModel(account),
            settingsViewModel = settingsViewModel,
            addRadiatorViewModel = addRadiatorViewModel,
            onSignOut = loginViewModel::signOut,
            modifier = modifier,
        )
    }
}

/** The radiator list, and the screens opened from it: the settings and the add flow. */
@Composable
private fun SignedInApp(
    radiatorsViewModel: RadiatorsViewModel,
    settingsViewModel: @Composable () -> SettingsViewModel,
    addRadiatorViewModel: @Composable (addId: Int) -> AddRadiatorViewModel,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAddRadiator by rememberSaveable { mutableStateOf(false) }
    var addId by rememberSaveable { mutableIntStateOf(0) }
    var radiatorAdded by rememberSaveable { mutableStateOf(false) }
    when {
        showSettings -> {
            SettingsRoute(onBack = { showSettings = false }, modifier = modifier, viewModel = settingsViewModel())
        }

        showAddRadiator -> {
            AddRadiatorRoute(
                viewModel = addRadiatorViewModel(addId),
                onBack = { showAddRadiator = false },
                onDone = {
                    showAddRadiator = false
                    radiatorAdded = true
                    radiatorsViewModel.refresh()
                },
                modifier = modifier,
            )
        }

        else -> {
            RadiatorsRoute(
                onSignOut = {
                    radiatorsViewModel.onSignOut()
                    onSignOut()
                },
                onOpenSettings = { showSettings = true },
                onAddRadiator = {
                    addId++
                    showAddRadiator = true
                },
                radiatorAdded = radiatorAdded,
                onRadiatorAddedShown = { radiatorAdded = false },
                modifier = modifier,
                viewModel = radiatorsViewModel,
            )
        }
    }
}
