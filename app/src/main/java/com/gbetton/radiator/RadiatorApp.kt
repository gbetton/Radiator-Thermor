package com.gbetton.radiator

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.gbetton.radiator.feature.createaccount.CreateAccountRoute
import com.gbetton.radiator.feature.createaccount.CreateAccountViewModel
import com.gbetton.radiator.feature.login.LoginRoute
import com.gbetton.radiator.feature.login.LoginViewModel
import com.gbetton.radiator.feature.passwordreset.PasswordResetRoute
import com.gbetton.radiator.feature.passwordreset.PasswordResetViewModel
import com.gbetton.radiator.feature.radiators.RadiatorsRoute
import com.gbetton.radiator.feature.radiators.RadiatorsViewModel
import com.gbetton.radiator.feature.settings.SettingsRoute
import com.gbetton.radiator.feature.settings.SettingsViewModel

/**
 * Shows the landing page, the password reset or the account creation while signed out, and the radiator
 * list, the settings or the add flow once signed in.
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
    createAccountViewModel: @Composable (creationId: Int, email: String) -> CreateAccountViewModel = { id, email ->
        // A new key for each creation, so reopening the screen never shows the previous attempt.
        viewModel(key = "create-account-$id", factory = CreateAccountViewModel.factory(email))
    },
) {
    val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()
    val account = loginState.signedInAs
    if (account == null) {
        SignedOutApp(
            loginViewModel = loginViewModel,
            passwordResetViewModel = passwordResetViewModel,
            createAccountViewModel = createAccountViewModel,
            modifier = modifier,
        )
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
    // Collected here rather than in the settings, so a removal that ends after they close still refreshes the list.
    val settings = settingsViewModel()
    LaunchedEffect(settings) { settings.removals.collect { radiatorsViewModel.refresh() } }
    when {
        showSettings -> {
            val radiatorsState by radiatorsViewModel.uiState.collectAsStateWithLifecycle()
            SettingsRoute(
                onBack = { showSettings = false },
                radiators = radiatorsState.radiators,
                modifier = modifier,
                viewModel = settings,
            )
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

/** The landing page, and the password reset or account creation it opens. */
@Composable
private fun SignedOutApp(
    loginViewModel: LoginViewModel,
    passwordResetViewModel: @Composable (resetId: Int, email: String) -> PasswordResetViewModel,
    createAccountViewModel: @Composable (creationId: Int, email: String) -> CreateAccountViewModel,
    modifier: Modifier = Modifier,
) {
    // Screen opened from the landing page, or null while the landing page shows.
    var openScreen by rememberSaveable { mutableStateOf<SignedOutScreen?>(null) }
    // Address typed on the landing page, passed to the open screen.
    var screenEmail by rememberSaveable { mutableStateOf("") }
    // Incremented each time a screen opens, so it starts afresh.
    var screenId by rememberSaveable { mutableIntStateOf(0) }
    val open = { screen: SignedOutScreen, email: String ->
        screenId++
        screenEmail = email
        openScreen = screen
    }
    when (openScreen) {
        null -> {
            LoginRoute(
                onForgotPassword = { open(SignedOutScreen.PASSWORD_RESET, it) },
                onCreateAccount = { open(SignedOutScreen.CREATE_ACCOUNT, it) },
                modifier = modifier,
                viewModel = loginViewModel,
            )
        }

        SignedOutScreen.PASSWORD_RESET -> {
            PasswordResetRoute(
                viewModel = passwordResetViewModel(screenId, screenEmail),
                onBack = { openScreen = null },
                onDone = {
                    loginViewModel.onPasswordReset(it)
                    openScreen = null
                },
                modifier = modifier,
            )
        }

        SignedOutScreen.CREATE_ACCOUNT -> {
            CreateAccountRoute(
                viewModel = createAccountViewModel(screenId, screenEmail),
                onBack = { openScreen = null },
                onDone = {
                    loginViewModel.onAccountCreated(it)
                    openScreen = null
                },
                modifier = modifier,
            )
        }
    }
}

/** The screens the landing page opens. */
private enum class SignedOutScreen {
    PASSWORD_RESET,
    CREATE_ACCOUNT,
}
