package com.gbetton.radiator.feature.radiators.notification

import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.FakeCredentialStore
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.RadiatorRepository
import com.gbetton.radiator.feature.radiators.data.RadiatorsError
import com.gbetton.radiator.feature.radiators.data.RadiatorsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RadiatorStatusCheckTest {
    private val salon = Radiator("io://g/1#1", "Radiateur", 20.0, OperatingState.ON, 21.0, room = "Salon")
    private val credentials = Credentials("jane@example.com", "s3cret")
    private val repository = FakeRadiatorRepository()
    private val login = FakeLoginRepository()
    private val store = FakeCredentialStore()
    private val notifier = FakeNotifier()
    private val autoReconnect =
        object : AutoReconnectStore {
            override var enabled = true
        }
    private val check =
        RadiatorStatusCheck(
            repository,
            RememberedSession(login, store, autoReconnect, Dispatchers.Unconfined),
            notifier,
        )

    @Test
    fun `after a logout an expired session clears the icon without signing in`() =
        runTest {
            store.saved = credentials
            autoReconnect.enabled = false
            repository.results += RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)

            assertEquals(RadiatorStatusCheck.Outcome.CLEARED, check.run())
            assertEquals(emptyList<Credentials>(), login.attempts)
        }

    @Test
    fun `an open session updates the icon without signing in`() =
        runTest {
            repository.results += RadiatorsResult.Success(listOf(salon))

            assertEquals(RadiatorStatusCheck.Outcome.UPDATED, check.run())

            assertEquals(listOf(listOf(salon)), notifier.updates)
            assertEquals(emptyList<Credentials>(), login.attempts)
        }

    @Test
    fun `a radiator just turned off counts as off even if Overkiz still reports it on`() =
        runTest {
            val chambre = salon.copy(id = "io://g/2#1", room = "Chambre")
            repository.results += RadiatorsResult.Success(listOf(salon, chambre))

            check.run(confirmedOff = salon.id)

            assertEquals(
                listOf(listOf(salon.copy(operatingState = OperatingState.OFF), chambre)),
                notifier.updates,
            )
        }

    @Test
    fun `an expired session signs in again with the remembered credentials`() =
        runTest {
            store.saved = credentials
            repository.results += RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
            repository.results += RadiatorsResult.Success(listOf(salon))

            assertEquals(RadiatorStatusCheck.Outcome.UPDATED, check.run())

            assertEquals(listOf(credentials), login.attempts)
            assertEquals(listOf(listOf(salon)), notifier.updates)
        }

    @Test
    fun `without remembered credentials or with refused ones the icon is removed`() =
        runTest {
            repository.results += RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
            assertEquals(RadiatorStatusCheck.Outcome.CLEARED, check.run())

            store.saved = credentials
            login.result = LoginResult.Failure(LoginError.INVALID_CREDENTIALS)
            repository.results += RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
            assertEquals(RadiatorStatusCheck.Outcome.CLEARED, check.run())

            assertEquals(2, notifier.clears)
            assertEquals(emptyList<List<Radiator>>(), notifier.updates)
        }

    @Test
    fun `temporary failures leave the icon as it is`() =
        runTest {
            repository.results += RadiatorsResult.Failure(RadiatorsError.NETWORK)
            assertEquals(RadiatorStatusCheck.Outcome.UNCHANGED, check.run())

            store.saved = credentials
            login.result = LoginResult.Failure(LoginError.TOO_MANY_REQUESTS)
            repository.results += RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
            assertEquals(RadiatorStatusCheck.Outcome.UNCHANGED, check.run())

            assertEquals(0, notifier.clears)
            assertEquals(emptyList<List<Radiator>>(), notifier.updates)
        }

    private class FakeRadiatorRepository : RadiatorRepository {
        val results = ArrayDeque<RadiatorsResult>()

        override suspend fun radiators() = results.removeFirst()
    }

    private class FakeLoginRepository : LoginRepository {
        var result: LoginResult = LoginResult.Success
        val attempts = mutableListOf<Credentials>()

        override suspend fun login(credentials: Credentials): LoginResult {
            attempts += credentials
            return result
        }
    }

    private class FakeNotifier : RadiatorStatusNotifier {
        val updates = mutableListOf<List<Radiator>>()
        var clears = 0

        override fun update(radiators: List<Radiator>) {
            updates += radiators
        }

        override fun clear() {
            clears++
        }
    }
}
