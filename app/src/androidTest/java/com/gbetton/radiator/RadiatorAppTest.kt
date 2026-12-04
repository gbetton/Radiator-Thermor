package com.gbetton.radiator

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.gbetton.radiator.feature.addbridge.AddBridgeViewModel
import com.gbetton.radiator.feature.addbridge.data.BridgePairing
import com.gbetton.radiator.feature.addbridge.data.BridgeResult
import com.gbetton.radiator.feature.addradiator.AddRadiatorViewModel
import com.gbetton.radiator.feature.addradiator.data.FoundRadiator
import com.gbetton.radiator.feature.addradiator.data.PairingResult
import com.gbetton.radiator.feature.addradiator.data.RadiatorPairing
import com.gbetton.radiator.feature.addradiator.data.Room
import com.gbetton.radiator.feature.addradiator.data.RoomChoice
import com.gbetton.radiator.feature.createaccount.CreateAccountViewModel
import com.gbetton.radiator.feature.createaccount.data.AccountCreationRepository
import com.gbetton.radiator.feature.createaccount.data.AccountCreationResult
import com.gbetton.radiator.feature.login.LoginViewModel
import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.passwordreset.PasswordResetViewModel
import com.gbetton.radiator.feature.passwordreset.data.PasswordResetRepository
import com.gbetton.radiator.feature.passwordreset.data.PasswordResetResult
import com.gbetton.radiator.feature.passwordreset.data.ResetToken
import com.gbetton.radiator.feature.radiators.RadiatorsViewModel
import com.gbetton.radiator.feature.radiators.autostop.AutoStopState
import com.gbetton.radiator.feature.radiators.autostop.AutoStops
import com.gbetton.radiator.feature.radiators.data.CommandResult
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.RadiatorController
import com.gbetton.radiator.feature.radiators.data.RadiatorOrderStore
import com.gbetton.radiator.feature.radiators.data.RadiatorRepository
import com.gbetton.radiator.feature.radiators.data.RadiatorsError
import com.gbetton.radiator.feature.radiators.data.RadiatorsResult
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusNotifier
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.gbetton.radiator.feature.settings.SettingsViewModel
import com.gbetton.radiator.feature.settings.data.RadiatorRemoval
import com.gbetton.radiator.feature.settings.data.RefreshInterval
import com.gbetton.radiator.feature.settings.data.RefreshIntervalStore
import com.gbetton.radiator.feature.settings.data.RemovalResult
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

/** Signing in shows the radiator list, and signing in again after the session expired goes back to the landing page. */
@RunWith(AndroidJUnit4::class)
class RadiatorAppTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // Granted up front so the system permission dialog does not cover the screen under test.
    @get:Rule
    val notificationPermission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val notifier = RecordingNotifier()

    private fun text(id: Int) = composeRule.activity.getString(id)

    private val loginRepository = AcceptingLoginRepository()
    private val credentialStore = NoCredentialStore()
    private val autoReconnect = NoAutoReconnect()

    private val loginViewModel =
        LoginViewModel(
            loginRepository,
            credentialStore,
            NoOpScheduler(),
            autoReconnect,
            RememberedSession(loginRepository, credentialStore, autoReconnect),
        )

    private fun setContentSignedOut(
        repository: RadiatorRepository = OneRadiatorRepository(),
        bridgePairing: BridgePairing = FakeBridgePairing(hasBridge = true),
    ) {
        val radiatorsViewModel =
            RadiatorsViewModel(repository, NoOpController(), notifier, NoAutoStops(), NoOrderStore())
        val settingsViewModel =
            SettingsViewModel(DefaultIntervalStore(), NoCredentialStore(), NoOpScheduler(), NoRemoval(), NoAutoStops())
        composeRule.setContent {
            RadiatorTheme {
                RadiatorApp(
                    loginViewModel = loginViewModel,
                    radiatorsViewModel = { radiatorsViewModel },
                    settingsViewModel = { settingsViewModel },
                    passwordResetViewModel = { _, email ->
                        remember { PasswordResetViewModel(SucceedingPasswordReset(), email) }
                    },
                    addRadiatorViewModel = {
                        val scope = rememberCoroutineScope()
                        remember { AddRadiatorViewModel(SucceedingPairing(), scope) }
                    },
                    createAccountViewModel = { _, email ->
                        remember { CreateAccountViewModel(SucceedingAccountCreation(), email) }
                    },
                    addBridgeViewModel = { addId -> remember(addId) { AddBridgeViewModel(bridgePairing) } },
                )
            }
        }
    }

    private fun signIn(
        repository: RadiatorRepository,
        bridgePairing: BridgePairing = FakeBridgePairing(hasBridge = true),
    ) {
        setContentSignedOut(repository, bridgePairing)
        composeRule.onNodeWithText(text(R.string.login_username)).performTextInput("jane@example.com")
        composeRule.onNodeWithText(text(R.string.login_password)).performTextInput("s3cret")
        composeRule.onNodeWithText(text(R.string.login_submit)).performClick()
    }

    @Test
    fun aPasswordResetStartsWithTheTypedAddressAndEndsOnTheLoginScreen() {
        setContentSignedOut()
        composeRule.onNodeWithText(text(R.string.login_username)).performTextInput("jane@example.com")

        composeRule.onNodeWithText(text(R.string.login_forgot_password)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.password_reset_title)).assertIsDisplayed()
        composeRule.onNodeWithText("jane@example.com").assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.password_reset_send_code)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.password_reset_code)).performTextInput("123456")
        composeRule.onNodeWithText(text(R.string.password_reset_validate_code)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.password_reset_password)).performTextInput("n3w")
        composeRule.onNodeWithText(text(R.string.password_reset_confirmation)).performTextInput("n3w")
        composeRule.onNodeWithText(text(R.string.password_reset_save)).performScrollTo().performClick()

        // The login form scrolls: on a small screen with the keyboard open, the message can be out of view.
        composeRule.onNodeWithText(text(R.string.login_password_reset_done)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_title)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anAccountCreationStartsWithTheTypedAddressAndEndsOnTheLoginScreen() {
        setContentSignedOut()
        composeRule.onNodeWithText(text(R.string.login_username)).performTextInput("new@example.com")

        composeRule.onNodeWithText(text(R.string.login_create_account)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.create_account_title)).assertIsDisplayed()
        composeRule.onNodeWithText("new@example.com").assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.create_account_password)).performTextInput("S3cret!pass")
        composeRule.onNodeWithText(text(R.string.create_account_confirmation)).performTextInput("S3cret!pass")
        composeRule.onNodeWithText(text(R.string.create_account_terms)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.create_account_submit)).performScrollTo().performClick()

        // The login form scrolls: on a small screen with the keyboard open, the message can be out of view.
        composeRule.onNodeWithText(text(R.string.login_account_created)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.login_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("new@example.com").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theLogoutIconOfTheSettingsReturnsToTheLoginScreen() {
        signIn(OneRadiatorRepository())
        composeRule.waitUntil { composeRule.onAllNodesWithText("Salon").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_open_settings)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.settings_log_out)).performClick()

        composeRule.waitUntil {
            composeRule
                .onAllNodesWithText(
                    text(R.string.login_title),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.login_submit)).assertIsDisplayed()
    }

    @Test
    fun signingInShowsTheRadiators() {
        signIn(OneRadiatorRepository())

        composeRule.waitUntil { composeRule.onAllNodesWithText("Salon").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText(text(R.string.radiators_title)).assertIsDisplayed()
    }

    @Test
    fun theSettingsOpenFromTheListAndCloseBackToIt() {
        signIn(OneRadiatorRepository())
        composeRule.waitUntil { composeRule.onAllNodesWithText("Salon").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_open_settings)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_title)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(text(R.string.back)).performClick()
        composeRule.onNodeWithText("Salon").assertIsDisplayed()
    }

    @Test
    fun aRadiatorAddedFromTheListShowsThatItWasAdded() {
        signIn(OneRadiatorRepository())
        composeRule.waitUntil { composeRule.onAllNodesWithText("Salon").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_add)).performClick()
        composeRule.onNodeWithText(text(R.string.add_radiator_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_radiator_search)).performClick()
        composeRule.waitUntil { composeRule.onAllNodesWithText("Bureau").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText(text(R.string.add_radiator_add)).performClick()

        composeRule.waitUntil {
            composeRule.onAllNodesWithText(text(R.string.radiators_added)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.radiators_title)).assertIsDisplayed()
    }

    @Test
    fun withoutABridgeThePlusButtonAddsTheBridgeThenARadiator() {
        val bridgePairing = FakeBridgePairing(hasBridge = false)
        signIn(OneRadiatorRepository(), bridgePairing)
        composeRule.waitUntil { composeRule.onAllNodesWithText("Salon").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_add)).performClick()
        composeRule.waitUntil {
            composeRule.onAllNodesWithText(text(R.string.add_bridge_next)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.add_bridge_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_bridge_next)).performClick()
        composeRule.onNodeWithText(text(R.string.add_bridge_pin)).performTextInput("123456789012")
        composeRule.onNodeWithText(text(R.string.add_bridge_submit)).performScrollTo().performClick()

        composeRule.waitUntil {
            composeRule.onAllNodesWithText(text(R.string.add_radiator_title)).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf("123456789012"), bridgePairing.added)
    }

    @Test
    fun theAddFlowClosesBackToTheList() {
        signIn(OneRadiatorRepository())
        composeRule.waitUntil { composeRule.onAllNodesWithText("Salon").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_add)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.back)).performClick()

        composeRule.onNodeWithText("Salon").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.radiators_added)).assertDoesNotExist()
    }

    @Test
    fun signingInAgainAfterTheSessionExpiredReturnsToLogin() {
        signIn(ExpiredSessionRepository())

        composeRule.waitUntil {
            composeRule.onAllNodesWithText(text(R.string.radiators_sign_in_again)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.radiators_sign_in_again)).performClick()

        composeRule.onNodeWithText(text(R.string.login_title)).assertIsDisplayed()
        assertEquals("the status icon is removed on sign out", 1, notifier.clears)
    }

    private class AcceptingLoginRepository : LoginRepository {
        override suspend fun login(credentials: Credentials) = LoginResult.Success
    }

    private class NoCredentialStore : CredentialStore {
        override fun load(): Credentials? = null

        override fun save(credentials: Credentials) = Unit

        override fun clear() = Unit
    }

    private class OneRadiatorRepository : RadiatorRepository {
        override suspend fun radiators() =
            RadiatorsResult.Success(listOf(Radiator("io://g/1#1", "Salon", 20.0, OperatingState.ON, 21.0)))
    }

    private class SucceedingPasswordReset : PasswordResetRepository {
        override suspend fun requestCode(email: String) = PasswordResetResult.Success(Unit)

        override suspend fun validateCode(
            email: String,
            code: String,
        ) = PasswordResetResult.Success(ResetToken("reset-token", "uuid-1"))

        override suspend fun updatePassword(
            token: ResetToken,
            password: String,
        ) = PasswordResetResult.Success(Unit)
    }

    private class FakeBridgePairing(
        private val hasBridge: Boolean,
    ) : BridgePairing {
        val added = mutableListOf<String>()

        override suspend fun hasBridge() = BridgeResult.Success(hasBridge)

        override suspend fun addBridge(pin: String): BridgeResult<Unit> {
            added += pin
            return BridgeResult.Success(Unit)
        }
    }

    private class SucceedingAccountCreation : AccountCreationRepository {
        override suspend fun createAccount(
            email: String,
            password: String,
        ) = AccountCreationResult.Success
    }

    private class ExpiredSessionRepository : RadiatorRepository {
        override suspend fun radiators() = RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
    }

    private class NoOpController : RadiatorController {
        override suspend fun setPower(
            radiatorId: String,
            on: Boolean,
        ) = CommandResult.Success

        override suspend fun setSetpoint(
            radiatorId: String,
            celsius: Double,
        ) = CommandResult.Success
    }

    private class RecordingNotifier : RadiatorStatusNotifier {
        var clears = 0

        override fun update(radiators: List<Radiator>) = Unit

        override fun clear() {
            clears++
        }
    }

    private class DefaultIntervalStore : RefreshIntervalStore {
        override fun load() = RefreshInterval.DEFAULT

        override fun save(interval: RefreshInterval) = Unit
    }

    private class NoOpScheduler : RadiatorStatusScheduler {
        override fun start() = Unit

        override fun stop() = Unit
    }

    private class SucceedingPairing : RadiatorPairing {
        override suspend fun search(): PairingResult<FoundRadiator> =
            PairingResult.Success(
                FoundRadiator("gateway", listOf("io://gateway/222222#1"), "home", listOf(Room("bureau", "Bureau"))),
            )

        override suspend fun add(
            radiator: FoundRadiator,
            room: RoomChoice,
        ): PairingResult<Unit> = PairingResult.Success(Unit)

        override suspend fun abandon(radiator: FoundRadiator) = Unit
    }

    private class NoOrderStore : RadiatorOrderStore {
        override fun load() = emptyList<String>()

        override fun save(order: List<String>) = Unit
    }

    private class NoAutoReconnect : AutoReconnectStore {
        override var enabled = false
    }

    private class NoRemoval : RadiatorRemoval {
        override suspend fun remove(radiatorId: String) = RemovalResult.Success
    }

    private class NoAutoStops : AutoStops {
        override fun state(radiatorId: String) = AutoStopState(endTime = LocalTime.of(23, 0), scheduled = false)

        override fun clearFailedStop(radiatorId: String) = Unit

        override fun arm(
            radiatorId: String,
            title: String,
        ) = Unit

        override fun disarm(radiatorId: String) = Unit

        override fun setEndTime(
            radiatorId: String,
            title: String,
            endTime: LocalTime,
        ) = java.time.Duration.ZERO

        override val scheduledStopTitles: List<String> = emptyList()

        override fun shouldAskExactAlarmPermission() = false
    }
}
