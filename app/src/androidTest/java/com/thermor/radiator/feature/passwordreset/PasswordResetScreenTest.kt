package com.thermor.radiator.feature.passwordreset

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thermor.radiator.R
import com.thermor.radiator.feature.passwordreset.data.PasswordResetError
import com.thermor.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PasswordResetScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = composeRule.activity.getString(id, *args)

    private fun show(
        state: PasswordResetUiState,
        actions: PasswordResetActions = PasswordResetActions(),
    ) {
        composeRule.setContent { RadiatorTheme { PasswordResetScreen(state = state, actions = actions) } }
    }

    @Test
    fun theEmailStepShowsThePrefilledAddressAndSendsTheCode() {
        val sent = mutableListOf<String>()
        show(PasswordResetUiState(email = "jane@example.com"), PasswordResetActions(onSendCode = { sent += "code" }))

        composeRule.onNodeWithText(text(R.string.password_reset_step, 1, 3)).assertIsDisplayed()
        composeRule.onNodeWithText("jane@example.com").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.password_reset_send_code)).performClick()

        assertEquals(listOf("code"), sent)
    }

    @Test
    fun theCodeStepNamesTheAddressAndOffersANewCode() {
        val sent = mutableListOf<String>()
        show(
            PasswordResetUiState(step = PasswordResetStep.CODE, email = "jane@example.com"),
            PasswordResetActions(onValidateCode = { sent += "validate" }, onResendCode = { sent += "resend" }),
        )

        composeRule.onNodeWithText(text(R.string.password_reset_step, 2, 3)).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                text(R.string.password_reset_code_explanation, "jane@example.com"),
            ).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.password_reset_validate_code)).performClick()
        composeRule.onNodeWithText(text(R.string.password_reset_resend_code)).performClick()

        assertEquals(listOf("validate", "resend"), sent)
    }

    @Test
    fun theNewPasswordStepAsksForTheConfirmation() {
        var saves = 0
        show(
            PasswordResetUiState(step = PasswordResetStep.NEW_PASSWORD, passwordsDiffer = true),
            PasswordResetActions(onSavePassword = { saves++ }),
        )

        composeRule.onNodeWithText(text(R.string.password_reset_step, 3, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.password_reset_confirmation)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.password_reset_passwords_differ)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.password_reset_save)).performClick()

        assertEquals(1, saves)
    }

    @Test
    fun aRejectedCodeExplainsWhy() {
        show(PasswordResetUiState(step = PasswordResetStep.CODE, error = PasswordResetError.REJECTED))

        composeRule.onNodeWithText(text(R.string.password_reset_error_code_rejected)).assertIsDisplayed()
    }

    @Test
    fun theBackArrowLeavesTheScreen() {
        var backs = 0
        show(PasswordResetUiState(), PasswordResetActions(onBack = { backs++ }))

        composeRule.onNodeWithContentDescription(text(R.string.password_reset_back)).performClick()

        assertEquals(1, backs)
    }
}
