package com.gbetton.radiator.feature.radiators.notification

import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.RadiatorRepository
import com.gbetton.radiator.feature.radiators.data.RadiatorsError
import com.gbetton.radiator.feature.radiators.data.RadiatorsResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the radiators in the background and updates the status bar icon. It only reads: it never sends
 * a command. When the app was closed, its Overkiz session is gone, so the check signs in again with the
 * credentials the user chose to remember.
 */
class RadiatorStatusCheck(
    private val radiatorRepository: RadiatorRepository,
    private val loginRepository: LoginRepository,
    private val credentialStore: CredentialStore,
    private val notifier: RadiatorStatusNotifier,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** What a check did, for tests and logs. */
    enum class Outcome {
        /** The icon now reflects the radiators. */
        UPDATED,

        /** The radiators could not be read for now (network, server): the icon is left as it was. */
        UNCHANGED,

        /** The account cannot be read anymore (no saved or valid credentials): the icon was removed. */
        CLEARED,
    }

    /**
     * [confirmedOff] is a radiator the app has just turned off, with the command confirmed: it counts as off
     * even if Overkiz still reports its earlier state, so the icon follows the stop at once.
     */
    suspend fun run(confirmedOff: String? = null): Outcome {
        val first = radiatorRepository.radiators()
        val result =
            if (first == RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)) readAfterSigningIn() else first
        return when (result) {
            null -> {
                // Showing the last known state would be a guess, so the icon goes away.
                notifier.clear()
                Outcome.CLEARED
            }

            is RadiatorsResult.Success -> {
                notifier.update(
                    result.radiators.map {
                        if (it.id == confirmedOff) it.copy(operatingState = OperatingState.OFF) else it
                    },
                )
                Outcome.UPDATED
            }

            is RadiatorsResult.Failure -> {
                Outcome.UNCHANGED
            }
        }
    }

    /**
     * Signs in again with the remembered credentials, then reads the radiators. Returns null when the
     * account cannot be used anymore: no remembered credentials, or credentials refused.
     */
    private suspend fun readAfterSigningIn(): RadiatorsResult? {
        val credentials = withContext(ioDispatcher) { credentialStore.load() } ?: return null
        return when (loginRepository.login(credentials)) {
            LoginResult.Success -> radiatorRepository.radiators()

            LoginResult.Failure(LoginError.INVALID_CREDENTIALS) -> null

            // Network, rate limiting or maintenance: the next check tries again.
            is LoginResult.Failure -> RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE)
        }
    }
}
