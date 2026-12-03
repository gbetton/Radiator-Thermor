package com.gbetton.radiator.feature.createaccount

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.createaccount.data.AccountCreationError
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CreateAccountScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun show(
        state: CreateAccountUiState,
        actions: CreateAccountActions = CreateAccountActions(),
    ) {
        composeRule.setContent { RadiatorTheme { CreateAccountScreen(state = state, actions = actions) } }
    }

    @Test
    fun theFormShowsThePrefilledAddressAndCreatesTheAccount() {
        val clicks = mutableListOf<String>()
        show(
            CreateAccountUiState(email = "jane@example.com"),
            CreateAccountActions(onCreateAccount = {
                clicks +=
                    "create"
            }),
        )

        composeRule.onNodeWithText(text(R.string.create_account_title)).assertIsDisplayed()
        composeRule.onNodeWithText("jane@example.com").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.create_account_password)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.create_account_confirmation)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.create_account_submit)).performClick()

        assertEquals(listOf("create"), clicks)
    }

    @Test
    fun theKeyboardDoneActionOnTheConfirmationCreatesTheAccount() {
        var creations = 0
        show(CreateAccountUiState(), CreateAccountActions(onCreateAccount = { creations++ }))

        composeRule.onNodeWithText(text(R.string.create_account_confirmation)).performImeAction()

        assertEquals(1, creations)
    }

    @Test
    fun theTermsCheckboxAndLinkAreForwarded() {
        val clicks = mutableListOf<String>()
        show(
            CreateAccountUiState(),
            CreateAccountActions(
                onTermsAcceptedChange = { clicks += "accepted=$it" },
                onOpenTerms = { clicks += "open" },
            ),
        )

        composeRule.onNode(isToggleable()).assertIsOff()
        composeRule.onNodeWithText(text(R.string.create_account_terms)).performClick()
        composeRule.onNodeWithText(text(R.string.create_account_read_terms)).performClick()

        assertEquals(listOf("accepted=true", "open"), clicks)
    }

    @Test
    fun acceptedTermsShowAsChecked() {
        show(CreateAccountUiState(termsAccepted = true))

        composeRule.onNode(isToggleable()).assertIsOn()
    }

    @Test
    fun theFieldErrorsShow() {
        show(CreateAccountUiState(emailMissing = true, passwordMissing = true, termsMissing = true))

        composeRule.onNodeWithText(text(R.string.create_account_email_missing)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.create_account_password_missing)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.create_account_terms_missing)).assertIsDisplayed()
    }

    @Test
    fun differentPasswordsAreFlagged() {
        show(CreateAccountUiState(passwordsDiffer = true))

        composeRule.onNodeWithText(text(R.string.create_account_passwords_differ)).assertIsDisplayed()
    }

    @Test
    fun eachServerErrorHasItsMessage() {
        val messages =
            mapOf(
                AccountCreationError.NETWORK to R.string.create_account_error_network,
                AccountCreationError.SERVICE_UNAVAILABLE to R.string.create_account_error_service_unavailable,
                AccountCreationError.EMAIL_TAKEN to R.string.create_account_error_email_taken,
                AccountCreationError.WEAK_PASSWORD to R.string.create_account_error_weak_password,
                AccountCreationError.REJECTED to R.string.create_account_error_rejected,
            )
        var error by mutableStateOf(AccountCreationError.NETWORK)
        composeRule.setContent {
            RadiatorTheme { CreateAccountScreen(CreateAccountUiState(error = error), CreateAccountActions()) }
        }

        messages.forEach { (shown, message) ->
            error = shown
            composeRule.onNodeWithText(text(message)).assertIsDisplayed()
        }
    }

    @Test
    fun theBackArrowIsForwarded() {
        var backs = 0
        show(CreateAccountUiState(), CreateAccountActions(onBack = { backs++ }))

        composeRule.onNodeWithContentDescription(text(R.string.back)).performClick()

        assertEquals(1, backs)
    }
}
