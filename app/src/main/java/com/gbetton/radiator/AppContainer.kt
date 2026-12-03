package com.gbetton.radiator

import android.content.Context
import com.gbetton.radiator.core.network.ATLANTIC_API_URL
import com.gbetton.radiator.core.network.InMemoryCookieJar
import com.gbetton.radiator.core.security.KeystoreStringCipher
import com.gbetton.radiator.feature.addbridge.data.AtlanticBridgePairing
import com.gbetton.radiator.feature.addbridge.data.BridgePairing
import com.gbetton.radiator.feature.addradiator.data.OverkizRadiatorPairing
import com.gbetton.radiator.feature.addradiator.data.RadiatorPairing
import com.gbetton.radiator.feature.createaccount.data.AccountCreationRepository
import com.gbetton.radiator.feature.createaccount.data.AtlanticAccountCreationRepository
import com.gbetton.radiator.feature.login.data.AtlanticTokenStore
import com.gbetton.radiator.feature.login.data.AtlanticUserClient
import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.EncryptedCredentialStore
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.OverkizLoginRepository
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.login.data.SharedPreferencesAutoReconnectStore
import com.gbetton.radiator.feature.passwordreset.data.AtlanticPasswordResetRepository
import com.gbetton.radiator.feature.passwordreset.data.PasswordResetRepository
import com.gbetton.radiator.feature.radiators.autostop.AlarmManagerAutoStopScheduler
import com.gbetton.radiator.feature.radiators.autostop.AndroidAutoStopReporter
import com.gbetton.radiator.feature.radiators.autostop.AutoStop
import com.gbetton.radiator.feature.radiators.autostop.SharedPreferencesAutoStopStore
import com.gbetton.radiator.feature.radiators.data.OverkizRadiatorController
import com.gbetton.radiator.feature.radiators.data.OverkizRadiatorRepository
import com.gbetton.radiator.feature.radiators.data.RadiatorController
import com.gbetton.radiator.feature.radiators.data.RadiatorOrderStore
import com.gbetton.radiator.feature.radiators.data.RadiatorRepository
import com.gbetton.radiator.feature.radiators.data.ReconnectingRadiatorController
import com.gbetton.radiator.feature.radiators.data.ReconnectingRadiatorRepository
import com.gbetton.radiator.feature.radiators.data.SharedPreferencesRadiatorOrderStore
import com.gbetton.radiator.feature.radiators.notification.AndroidRadiatorStatusNotifier
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusCheck
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusNotifier
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.gbetton.radiator.feature.radiators.notification.WorkManagerRadiatorStatusScheduler
import com.gbetton.radiator.feature.settings.data.AtlanticRadiatorRemoval
import com.gbetton.radiator.feature.settings.data.RadiatorRemoval
import com.gbetton.radiator.feature.settings.data.RefreshIntervalStore
import com.gbetton.radiator.feature.settings.data.SharedPreferencesRefreshIntervalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/** Creates the app's long-lived dependencies (manual dependency injection). */
class AppContainer(
    private val context: Context,
) {
    /** Shared by every Overkiz call so they all use the session opened at login. */
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder().cookieJar(InMemoryCookieJar()).build()
    }

    /** The Atlantic token of the signed-in user, set at login. */
    val atlanticTokenStore = AtlanticTokenStore()

    val loginRepository: LoginRepository by lazy { OverkizLoginRepository(httpClient, tokenStore = atlanticTokenStore) }

    val passwordResetRepository: PasswordResetRepository by lazy { AtlanticPasswordResetRepository(httpClient) }

    val accountCreationRepository: AccountCreationRepository by lazy { AtlanticAccountCreationRepository(httpClient) }

    val autoReconnectStore: AutoReconnectStore by lazy {
        SharedPreferencesAutoReconnectStore(
            context.getSharedPreferences(SharedPreferencesAutoReconnectStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
        )
    }

    /** Signs in again on its own with the remembered credentials, unless the user logged out. */
    val rememberedSession: RememberedSession by lazy {
        RememberedSession(loginRepository, credentialStore, autoReconnectStore)
    }

    /** Reads the radiators within the current session, without signing in again on its own. */
    private val overkizRadiatorRepository: RadiatorRepository by lazy { OverkizRadiatorRepository(httpClient) }

    /** Signs in again on its own when the session expires, as the user would otherwise have to. */
    val radiatorRepository: RadiatorRepository by lazy {
        ReconnectingRadiatorRepository(overkizRadiatorRepository, rememberedSession)
    }

    /** Sends commands within the current session, without signing in again on its own. */
    private val overkizRadiatorController: RadiatorController by lazy { OverkizRadiatorController(httpClient) }

    val radiatorController: RadiatorController by lazy {
        ReconnectingRadiatorController(overkizRadiatorController, rememberedSession)
    }

    val radiatorPairing: RadiatorPairing by lazy { OverkizRadiatorPairing(httpClient) }

    val bridgePairing: BridgePairing by lazy {
        AtlanticBridgePairing(
            AtlanticUserClient(httpClient, atlanticTokenStore, credentialStore, ATLANTIC_API_URL.toHttpUrl()),
            homeName = context.getString(R.string.add_bridge_home_name),
        )
    }

    val radiatorRemoval: RadiatorRemoval by lazy {
        AtlanticRadiatorRemoval(httpClient, atlanticTokenStore, credentialStore)
    }

    /** Runs work that must outlive a screen, such as abandoning a pairing the user left. */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val radiatorOrderStore: RadiatorOrderStore by lazy {
        SharedPreferencesRadiatorOrderStore(
            context.getSharedPreferences(SharedPreferencesRadiatorOrderStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
        )
    }

    val radiatorStatusNotifier: RadiatorStatusNotifier by lazy {
        AndroidRadiatorStatusNotifier(context, radiatorOrderStore)
    }

    val radiatorStatusCheck: RadiatorStatusCheck by lazy {
        // Not radiatorRepository: the check signs in again itself, and would otherwise do it twice.
        RadiatorStatusCheck(overkizRadiatorRepository, rememberedSession, radiatorStatusNotifier)
    }

    val refreshIntervalStore: RefreshIntervalStore by lazy {
        SharedPreferencesRefreshIntervalStore(
            context.getSharedPreferences(SharedPreferencesRefreshIntervalStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
        )
    }

    val radiatorStatusScheduler: RadiatorStatusScheduler by lazy {
        WorkManagerRadiatorStatusScheduler(context, refreshIntervalStore)
    }

    val autoStopScheduler: AlarmManagerAutoStopScheduler by lazy { AlarmManagerAutoStopScheduler(context) }

    val autoStop: AutoStop by lazy {
        AutoStop(
            store =
                SharedPreferencesAutoStopStore(
                    context.getSharedPreferences(SharedPreferencesAutoStopStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
                ),
            scheduler = autoStopScheduler,
            // Not radiatorController: the automatic stop signs in again itself, and would otherwise do it twice.
            controller = overkizRadiatorController,
            session = rememberedSession,
            reporter = AndroidAutoStopReporter(context, onStopped = { radiatorStatusCheck.run(confirmedOff = it) }),
        )
    }

    val credentialStore: CredentialStore by lazy {
        EncryptedCredentialStore(
            preferences =
                context.getSharedPreferences(EncryptedCredentialStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
            cipher = KeystoreStringCipher(EncryptedCredentialStore.KEY_ALIAS),
        )
    }
}
