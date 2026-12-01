package com.thermor.radiator

import android.content.Context
import com.thermor.radiator.core.network.InMemoryCookieJar
import com.thermor.radiator.core.security.KeystoreStringCipher
import com.thermor.radiator.feature.login.data.CredentialStore
import com.thermor.radiator.feature.login.data.EncryptedCredentialStore
import com.thermor.radiator.feature.login.data.LoginRepository
import com.thermor.radiator.feature.login.data.OverkizLoginRepository
import com.thermor.radiator.feature.login.data.RememberedSession
import com.thermor.radiator.feature.passwordreset.data.AtlanticPasswordResetRepository
import com.thermor.radiator.feature.passwordreset.data.PasswordResetRepository
import com.thermor.radiator.feature.radiators.autostop.AlarmManagerAutoStopScheduler
import com.thermor.radiator.feature.radiators.autostop.AndroidAutoStopReporter
import com.thermor.radiator.feature.radiators.autostop.AutoStop
import com.thermor.radiator.feature.radiators.autostop.SharedPreferencesAutoStopStore
import com.thermor.radiator.feature.radiators.data.OverkizRadiatorController
import com.thermor.radiator.feature.radiators.data.OverkizRadiatorRepository
import com.thermor.radiator.feature.radiators.data.RadiatorController
import com.thermor.radiator.feature.radiators.data.RadiatorRepository
import com.thermor.radiator.feature.radiators.notification.AndroidRadiatorStatusNotifier
import com.thermor.radiator.feature.radiators.notification.RadiatorStatusCheck
import com.thermor.radiator.feature.radiators.notification.RadiatorStatusNotifier
import com.thermor.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.thermor.radiator.feature.radiators.notification.WorkManagerRadiatorStatusScheduler
import com.thermor.radiator.feature.settings.data.RefreshIntervalStore
import com.thermor.radiator.feature.settings.data.SharedPreferencesRefreshIntervalStore
import okhttp3.OkHttpClient

/** Creates the app's long-lived dependencies (manual dependency injection). */
class AppContainer(
    private val context: Context,
) {
    /** Shared by every Overkiz call so they all use the session opened at login. */
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder().cookieJar(InMemoryCookieJar()).build()
    }

    val loginRepository: LoginRepository by lazy { OverkizLoginRepository(httpClient) }

    val passwordResetRepository: PasswordResetRepository by lazy { AtlanticPasswordResetRepository(httpClient) }

    val radiatorRepository: RadiatorRepository by lazy { OverkizRadiatorRepository(httpClient) }

    val radiatorController: RadiatorController by lazy { OverkizRadiatorController(httpClient) }

    val radiatorStatusNotifier: RadiatorStatusNotifier by lazy { AndroidRadiatorStatusNotifier(context) }

    val radiatorStatusCheck: RadiatorStatusCheck by lazy {
        RadiatorStatusCheck(radiatorRepository, loginRepository, credentialStore, radiatorStatusNotifier)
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
            controller = radiatorController,
            session = RememberedSession(loginRepository, credentialStore),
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
