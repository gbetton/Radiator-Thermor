package com.gbetton.radiator.feature.radiators.data

import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.FakeCredentialStore
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectingTest {
    private val login = FakeLogin()
    private val credentials = FakeCredentialStore().apply { saved = Credentials("jane@example.com", "s3cret") }
    private val autoReconnect = FakeAutoReconnect()
    private val session = RememberedSession(login, credentials, autoReconnect, Dispatchers.Unconfined)
    private val radiators = listOf(Radiator("io://g/1#1", "Salon", 20.0, OperatingState.ON, 21.0))

    @Test
    fun `an expired session is renewed with the remembered credentials, then the radiators load again`() =
        runTest {
            val repository =
                FakeRepository(
                    RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED),
                    RadiatorsResult.Success(radiators),
                )

            assertEquals(
                RadiatorsResult.Success(radiators),
                ReconnectingRadiatorRepository(repository, session).radiators(),
            )
            assertEquals(listOf(credentials.saved), login.logins)
            assertEquals(2, repository.calls)
        }

    @Test
    fun `without remembered credentials or after a logout the expired session is reported`() =
        runTest {
            val expired = RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
            autoReconnect.enabled = false

            assertEquals(expired, ReconnectingRadiatorRepository(FakeRepository(expired), session).radiators())

            autoReconnect.enabled = true
            credentials.saved = null
            assertEquals(expired, ReconnectingRadiatorRepository(FakeRepository(expired), session).radiators())
            assertEquals(emptyList<Credentials>(), login.logins)
        }

    @Test
    fun `a failed sign in reports the expired session`() =
        runTest {
            login.result = LoginResult.Failure(LoginError.INVALID_CREDENTIALS)
            val expired = RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
            val repository = FakeRepository(expired)

            assertEquals(expired, ReconnectingRadiatorRepository(repository, session).radiators())
            assertEquals(1, repository.calls)
        }

    @Test
    fun `other errors are reported without signing in`() =
        runTest {
            val network = RadiatorsResult.Failure(RadiatorsError.NETWORK)

            assertEquals(network, ReconnectingRadiatorRepository(FakeRepository(network), session).radiators())
            assertEquals(emptyList<Credentials>(), login.logins)
        }

    @Test
    fun `a command refused for an expired session is sent again after signing in`() =
        runTest {
            val controller =
                FakeController(CommandResult.Failure(CommandError.SESSION_EXPIRED), CommandResult.Success)
            val reconnecting = ReconnectingRadiatorController(controller, session)

            assertEquals(CommandResult.Success, reconnecting.setPower("io://g/1#1", on = true))
            assertEquals(listOf("power io://g/1#1 true", "power io://g/1#1 true"), controller.commands)

            controller.results.addAll(listOf(CommandResult.Failure(CommandError.REJECTED)))
            assertEquals(CommandResult.Failure(CommandError.REJECTED), reconnecting.setSetpoint("io://g/1#1", 21.5))
            assertEquals(1, login.logins.size)
        }

    private class FakeLogin : LoginRepository {
        val logins = mutableListOf<Credentials?>()
        var result: LoginResult = LoginResult.Success

        override suspend fun login(credentials: Credentials): LoginResult {
            logins += credentials
            return result
        }
    }

    private class FakeAutoReconnect : AutoReconnectStore {
        override var enabled = true
    }

    private class FakeRepository(
        vararg results: RadiatorsResult,
    ) : RadiatorRepository {
        private val results = results.toMutableList()
        var calls = 0

        override suspend fun radiators(): RadiatorsResult {
            calls++
            return if (results.size > 1) results.removeAt(0) else results.first()
        }
    }

    private class FakeController(
        vararg results: CommandResult,
    ) : RadiatorController {
        val results = results.toMutableList()
        val commands = mutableListOf<String>()

        override suspend fun setPower(
            radiatorId: String,
            on: Boolean,
        ): CommandResult {
            commands += "power $radiatorId $on"
            return results.removeAt(0)
        }

        override suspend fun setSetpoint(
            radiatorId: String,
            celsius: Double,
        ): CommandResult {
            commands += "setpoint $radiatorId $celsius"
            return results.removeAt(0)
        }
    }
}
