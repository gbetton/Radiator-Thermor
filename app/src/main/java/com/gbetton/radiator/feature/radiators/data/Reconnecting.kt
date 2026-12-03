package com.gbetton.radiator.feature.radiators.data

import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession

/**
 * Loads the radiators with [delegate]. When the session has expired, signs in again with the remembered
 * credentials, then loads them once more; without remembered credentials, or if that fails, the expired
 * session is reported as before.
 */
class ReconnectingRadiatorRepository(
    private val delegate: RadiatorRepository,
    private val session: RememberedSession,
) : RadiatorRepository {
    override suspend fun radiators(): RadiatorsResult {
        // Read before the request: a sign in by another call while it runs then counts as this call's too.
        val generation = session.generation
        val result = delegate.radiators()
        val expired = result is RadiatorsResult.Failure && result.error == RadiatorsError.SESSION_EXPIRED
        return if (expired && session.signInAgain(generation) == LoginResult.Success) delegate.radiators() else result
    }
}

/**
 * Sends commands with [delegate]. When the session has expired, signs in again once, as
 * [ReconnectingRadiatorRepository] does, then sends the command again.
 */
class ReconnectingRadiatorController(
    private val delegate: RadiatorController,
    private val session: RememberedSession,
) : RadiatorController {
    override suspend fun setPower(
        radiatorId: String,
        on: Boolean,
    ): CommandResult = retryOnExpiredSession { delegate.setPower(radiatorId, on) }

    override suspend fun setSetpoint(
        radiatorId: String,
        celsius: Double,
    ): CommandResult = retryOnExpiredSession { delegate.setSetpoint(radiatorId, celsius) }

    private suspend fun retryOnExpiredSession(command: suspend () -> CommandResult): CommandResult {
        // Read before the command, as in ReconnectingRadiatorRepository.
        val generation = session.generation
        val result = command()
        val expired = result is CommandResult.Failure && result.error == CommandError.SESSION_EXPIRED
        return if (expired && session.signInAgain(generation) == LoginResult.Success) command() else result
    }
}
