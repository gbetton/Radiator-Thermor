package com.gbetton.radiator.feature.login

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoginScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun show(
        state: LoginUiState,
        actions: LoginActions = LoginActions(),
    ) = show(stateProvider = { state }, actions = actions)

    private fun show(
        stateProvider: () -> LoginUiState,
        actions: LoginActions = LoginActions(),
    ) {
        composeRule.setContent { RadiatorTheme { LoginScreen(state = stateProvider(), actions = actions) } }
    }

    @Test
    fun formShowsCredentialFieldsAndRememberOption() {
        show(LoginUiState())

        composeRule.onNodeWithText(text(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_username)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_password)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_remember)).assertIsOff()
        composeRule.onNodeWithText(text(R.string.login_delete_saved)).assertDoesNotExist()
    }

    @Test
    fun userInputIsForwarded() {
        // The screen is stateless, so the test holds the state like LoginViewModel does in the app.
        // With a frozen state, the soft keyboard shown on recent Android versions resyncs the field
        // to its old value and reports it through onUsernameChange, overwriting the typed text.
        var state by mutableStateOf(LoginUiState())
        var signInClicks = 0
        show(
            stateProvider = { state },
            actions =
                LoginActions(
                    onUsernameChange = { state = state.copy(username = it) },
                    onRememberCredentialsChange = { state = state.copy(rememberCredentials = it) },
                    onSignIn = { signInClicks++ },
                ),
        )

        composeRule.onNodeWithText(text(R.string.login_username)).performTextInput("jane@example.com")
        composeRule.onNodeWithText(text(R.string.login_remember)).performClick()
        composeRule.onNodeWithText(text(R.string.login_submit)).performClick()

        composeRule.waitForIdle()
        assertEquals("jane@example.com", state.username)
        assertTrue(state.rememberCredentials)
        assertEquals(1, signInClicks)
    }

    @Test
    fun savedCredentialsCanBeDeleted() {
        var deleted = false
        show(
            LoginUiState(username = "jane@example.com", rememberCredentials = true, hasSavedCredentials = true),
            LoginActions(onDeleteSavedCredentials = { deleted = true }),
        )

        composeRule.onNodeWithText(text(R.string.login_remember)).assertIsOn()
        composeRule.onNodeWithText(text(R.string.login_delete_saved)).performClick()

        assertTrue(deleted)
    }

    @Test
    fun loginErrorIsShown() {
        show(LoginUiState(error = LoginError.NETWORK))

        composeRule.onNodeWithText(text(R.string.login_error_network)).assertIsDisplayed()
    }

    @Test
    fun missingFieldsAreFlagged() {
        show(LoginUiState(usernameMissing = true, passwordMissing = true))

        composeRule.onNodeWithText(text(R.string.login_username_missing)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_password_missing)).assertIsDisplayed()
    }

    @Test
    fun theForgotPasswordLinkIsForwarded() {
        var clicks = 0
        show(LoginUiState(), LoginActions(onForgotPassword = { clicks++ }))

        composeRule.onNodeWithText(text(R.string.login_forgot_password)).performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun theCreateAccountLinkIsForwarded() {
        var clicks = 0
        show(LoginUiState(), LoginActions(onCreateAccount = { clicks++ }))

        composeRule.onNodeWithText(text(R.string.login_create_account)).performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun aMessageShowsAfterAPasswordReset() {
        show(LoginUiState(confirmation = LoginConfirmation.PASSWORD_RESET))

        composeRule.onNodeWithText(text(R.string.login_password_reset_done)).assertIsDisplayed()
    }

    @Test
    fun aMessageShowsAfterAnAccountCreation() {
        show(LoginUiState(confirmation = LoginConfirmation.ACCOUNT_CREATED))

        composeRule.onNodeWithText(text(R.string.login_account_created)).assertIsDisplayed()
    }

    @Test
    fun aFailedReconnectionSaysSoAboveItsError() {
        show(LoginUiState(reconnectFailed = true, error = LoginError.NETWORK))

        composeRule.onNodeWithText(text(R.string.login_reconnect_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_error_network)).assertIsDisplayed()
    }
}
