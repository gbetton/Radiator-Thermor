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
import com.gbetton.radiator.feature.addbridge.AddBridgeRoute
import com.gbetton.radiator.feature.addbridge.AddBridgeViewModel
import com.gbetton.radiator.feature.addradiator.AddRadiatorRoute
import com.gbetton.radiator.feature.addradiator.AddRadiatorViewModel
import com.gbetton.radiator.feature.createaccount.CreateAccountRoute
import com.gbetton.radiator.feature.createaccount.CreateAccountViewModel
import com.gbetton.radiator.feature.login.LoginRoute
import com.gbetton.radiator.feature.login.LoginViewModel
import com.gbetton.radiator.feature.login.ReconnectingScreen
import com.gbetton.radiator.feature.passwordreset.PasswordResetRoute
import com.gbetton.radiator.feature.passwordreset.PasswordResetViewModel
import com.gbetton.radiator.feature.radiators.RadiatorsRoute
import com.gbetton.radiator.feature.radiators.RadiatorsViewModel
import com.gbetton.radiator.feature.settings.SettingsRoute
import com.gbetton.radiator.feature.settings.SettingsViewModel

/**
 * Shows the landing page, the password reset or the account creation while signed out, and the radiator
 * list, the settings, the bridge flow or the radiator flow once signed in.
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
    addBridgeViewModel: @Composable (addId: Int) -> AddBridgeViewModel = { addId ->
        viewModel(key = "add-bridge-$addId", factory = AddBridgeViewModel.Factory)
    },
    createAccountViewModel: @Composable (creationId: Int, email: String) -> CreateAccountViewModel = { id, email ->
        // A new key for each creation, so reopening the screen never shows the previous attempt.
        viewModel(key = "create-account-$id", factory = CreateAccountViewModel.factory(email))
    },
) {
    val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()
    val account = loginState.signedInAs
    if (account == null && loginState.isReconnecting) {
        ReconnectingScreen(modifier = modifier)
    } else if (account == null) {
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
            addBridgeViewModel = addBridgeViewModel,
            onSignOut = { logOut -> loginViewModel.signOut(logOut) },
            modifier = modifier,
        )
    }
}

/** The radiator list, and the screens opened from it: the settings, the bridge flow and the radiator flow. */
@Composable
private fun SignedInApp(
    radiatorsViewModel: RadiatorsViewModel,
    settingsViewModel: @Composable () -> SettingsViewModel,
    addRadiatorViewModel: @Composable (addId: Int) -> AddRadiatorViewModel,
    addBridgeViewModel: @Composable (addId: Int) -> AddBridgeViewModel,
    /** Back to the login screen: after the session expired, or when the user logs out (true). */
    onSignOut: (logOut: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var screen by rememberSaveable { mutableStateOf(SignedInScreen.LIST) }
    // Incremented each time « + » is tapped, so each flow starts afresh.
    var addId by rememberSaveable { mutableIntStateOf(0) }
    var radiatorAdded by rememberSaveable { mutableStateOf(false) }
    // Collected here rather than in the settings, so a removal that ends after they close still refreshes the list.
    val settings = settingsViewModel()
    LaunchedEffect(settings) { settings.removals.collect { radiatorsViewModel.refresh() } }
    val backToList = { screen = SignedInScreen.LIST }
    val signOut = { logOut: Boolean ->
        radiatorsViewModel.onSignOut()
        onSignOut(logOut)
    }
    when (screen) {
        SignedInScreen.SETTINGS -> {
            val radiatorsState by radiatorsViewModel.uiState.collectAsStateWithLifecycle()
            SettingsRoute(
                onBack = backToList,
                onLogOut = { signOut(true) },
                radiators = radiatorsState.radiators,
                modifier = modifier,
                viewModel = settings,
            )
        }

        // « + » first checks for a bridge: without one, the user adds it before the radiator.
        SignedInScreen.ADD_BRIDGE -> {
            AddBridgeRoute(
                viewModel = addBridgeViewModel(addId),
                onBack = backToList,
                onHasBridge = { screen = SignedInScreen.ADD_RADIATOR },
                onDone = { screen = SignedInScreen.ADD_RADIATOR },
                modifier = modifier,
            )
        }

        SignedInScreen.ADD_RADIATOR -> {
            AddRadiatorRoute(
                viewModel = addRadiatorViewModel(addId),
                onBack = backToList,
                onDone = {
                    screen = SignedInScreen.LIST
                    radiatorAdded = true
                    radiatorsViewModel.refresh()
                },
                modifier = modifier,
            )
        }

        SignedInScreen.LIST -> {
            RadiatorsRoute(
                onSignOut = { signOut(false) },
                onOpenSettings = { screen = SignedInScreen.SETTINGS },
                onAddRadiator = {
                    addId++
                    screen = SignedInScreen.ADD_BRIDGE
                },
                radiatorAdded = radiatorAdded,
                onRadiatorAddedShown = { radiatorAdded = false },
                modifier = modifier,
                viewModel = radiatorsViewModel,
            )
        }
    }
}

/** The screens of a signed-in user. */
private enum class SignedInScreen {
    LIST,
    SETTINGS,
    ADD_BRIDGE,
    ADD_RADIATOR,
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
