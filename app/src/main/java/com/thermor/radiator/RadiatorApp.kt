package com.thermor.radiator

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thermor.radiator.feature.login.LoginRoute
import com.thermor.radiator.feature.login.LoginViewModel
import com.thermor.radiator.feature.radiators.RadiatorsRoute
import com.thermor.radiator.feature.radiators.RadiatorsViewModel
import com.thermor.radiator.feature.settings.SettingsRoute
import com.thermor.radiator.feature.settings.SettingsViewModel

/** Shows the landing page while signed out, and the radiator list or the settings once signed in. */
@Composable
fun RadiatorApp(
    modifier: Modifier = Modifier,
    loginViewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
    radiatorsViewModel: @Composable (account: String) -> RadiatorsViewModel = { account ->
        // One view model per account, so signing in with another account never shows the previous radiators.
        viewModel(key = "radiators-$account", factory = RadiatorsViewModel.Factory)
    },
    settingsViewModel: @Composable () -> SettingsViewModel = { viewModel(factory = SettingsViewModel.Factory) },
) {
    val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()
    val account = loginState.signedInAs
    if (account == null) {
        LoginRoute(modifier = modifier, viewModel = loginViewModel)
    } else {
        var showSettings by rememberSaveable { mutableStateOf(false) }
        val viewModel = radiatorsViewModel(account)
        if (showSettings) {
            SettingsRoute(onBack = { showSettings = false }, modifier = modifier, viewModel = settingsViewModel())
        } else {
            RadiatorsRoute(
                onSignOut = {
                    viewModel.onSignOut()
                    loginViewModel.signOut()
                },
                onOpenSettings = { showSettings = true },
                modifier = modifier,
                viewModel = viewModel,
            )
        }
    }
}
