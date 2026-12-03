package com.gbetton.radiator.feature.settings

import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.FakeCredentialStore
import com.gbetton.radiator.feature.radiators.autostop.AutoStopState
import com.gbetton.radiator.feature.radiators.autostop.AutoStops
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.gbetton.radiator.feature.settings.data.RadiatorRemoval
import com.gbetton.radiator.feature.settings.data.RefreshInterval
import com.gbetton.radiator.feature.settings.data.RefreshIntervalStore
import com.gbetton.radiator.feature.settings.data.RemovalError
import com.gbetton.radiator.feature.settings.data.RemovalResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalTime

// setMain and resetMain are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val intervalStore = FakeIntervalStore()
    private val credentialStore = FakeCredentialStore()
    private val scheduler = FakeScheduler()
    private val removal = FakeRemoval()
    private val autoStops = FakeAutoStops()
    private val salon = Radiator("io://g/1#1", "Radiateur fenêtre", 20.0, OperatingState.ON, 21.0, room = "Salon")
    private val bureau = Radiator("io://g/2#1", "Bureau", 18.0, OperatingState.OFF, 19.0, room = "Bureau")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A view model whose settings screen shows, as when the user removes a radiator. */
    private fun createViewModel() =
        SettingsViewModel(intervalStore, credentialStore, scheduler, removal, autoStops, ioDispatcher = dispatcher)
            .apply { onShow() }

    @Test
    fun `shows the saved interval`() =
        runTest(dispatcher) {
            intervalStore.saved = RefreshInterval.ONE_HOUR
            val viewModel = createViewModel()
            advanceUntilIdle()

            assertEquals(RefreshInterval.ONE_HOUR, viewModel.uiState.value.refreshInterval)
        }

    @Test
    fun `the background check is enabled only with remembered credentials`() =
        runTest(dispatcher) {
            val withoutCredentials = createViewModel()
            advanceUntilIdle()
            assertFalse(withoutCredentials.uiState.value.backgroundCheckEnabled)

            credentialStore.saved = Credentials("jane@example.com", "s3cret")
            val withCredentials = createViewModel()
            advanceUntilIdle()
            assertTrue(withCredentials.uiState.value.backgroundCheckEnabled)
        }

    @Test
    fun `choosing an interval saves it and reschedules the running check`() =
        runTest(dispatcher) {
            credentialStore.saved = Credentials("jane@example.com", "s3cret")
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onRefreshIntervalSelected(RefreshInterval.THIRTY_MINUTES)
            advanceUntilIdle()

            assertEquals(RefreshInterval.THIRTY_MINUTES, viewModel.uiState.value.refreshInterval)
            assertEquals(RefreshInterval.THIRTY_MINUTES, intervalStore.saved)
            assertEquals(1, scheduler.starts)
        }

    @Test
    fun `choosing an interval without remembered credentials does not start the check`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onRefreshIntervalSelected(RefreshInterval.ONE_HOUR)
            advanceUntilIdle()

            assertEquals(RefreshInterval.ONE_HOUR, intervalStore.saved)
            assertEquals(0, scheduler.starts)
        }

    @Test
    fun `the radiators of the list show with their room and own name`() {
        val viewModel = createViewModel()
        viewModel.onRadiatorsChanged(listOf(salon, bureau))

        assertEquals(listOf(salon, bureau), viewModel.uiState.value.radiators)
        assertEquals("Salon · Radiateur fenêtre", salon.displayName)
        assertEquals("Bureau", bureau.displayName)
    }

    @Test
    fun `cancelling the confirmation keeps the radiator`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))

            viewModel.askRemoval(salon)
            assertEquals(salon, viewModel.uiState.value.radiatorToRemove)
            viewModel.cancelRemoval()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.radiatorToRemove)
            assertEquals(listOf(salon, bureau), viewModel.uiState.value.radiators)
            assertEquals(emptyList<String>(), removal.calls)
        }

    @Test
    fun `a confirmed removal takes the radiator off the list and cancels its automatic stop`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))

            viewModel.askRemoval(salon)
            viewModel.confirmRemoval()
            assertEquals(salon.id, viewModel.uiState.value.removingId)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(salon.id), removal.calls)
            assertEquals(listOf(salon.id), autoStops.disarmed)
            assertEquals(listOf(bureau), state.radiators)
            assertNull(state.removingId)
            assertEquals("Salon · Radiateur fenêtre", state.removedName)

            // The radiator list may still have it until it refreshes: it stays hidden.
            viewModel.onRadiatorsChanged(listOf(salon, bureau))
            assertEquals(listOf(bureau), viewModel.uiState.value.radiators)
        }

    @Test
    fun `each removal is announced, even after the settings have closed`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))
            val removals = mutableListOf<String>()
            val collector = launch { viewModel.removals.collect { removals += it } }

            viewModel.askRemoval(salon)
            viewModel.confirmRemoval()
            viewModel.onLeave()
            advanceUntilIdle()

            assertEquals(listOf(salon.id), removals)
            collector.cancel()
        }

    @Test
    fun `leaving the settings clears the outcome of the last removal`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))
            viewModel.askRemoval(salon)
            viewModel.confirmRemoval()
            advanceUntilIdle()
            viewModel.askRemoval(bureau)

            viewModel.onLeave()

            val state = viewModel.uiState.value
            assertNull(state.removedName)
            assertNull(state.removalError)
            assertNull(state.radiatorToRemove)
            assertEquals(listOf(bureau), state.radiators)
        }

    @Test
    fun `a removal that ends after the settings close leaves no message for later`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))

            viewModel.askRemoval(salon)
            viewModel.confirmRemoval()
            viewModel.onLeave()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.removedName)
            assertNull(state.removingId)
            assertEquals(listOf(bureau), state.radiators)

            removal.result = RemovalResult.Failure(RemovalError.NETWORK)
            viewModel.onShow()
            viewModel.askRemoval(bureau)
            viewModel.confirmRemoval()
            viewModel.onLeave()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.removalError)
        }

    @Test
    fun `without scheduled stops the user logs out`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))
            val logouts = mutableListOf<Unit>()
            val collector = launch { viewModel.logouts.collect { logouts += it } }

            viewModel.requestLogout()
            advanceUntilIdle()

            assertEquals(1, logouts.size)
            assertEquals(emptyList<String>(), viewModel.uiState.value.logoutBlockedBy)
            collector.cancel()
        }

    @Test
    fun `scheduled stops keep the user from logging out and are named`() =
        runTest(dispatcher) {
            autoStops.scheduled += "Salon · Radiateur fenêtre"
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon, bureau))
            val logouts = mutableListOf<Unit>()
            val collector = launch { viewModel.logouts.collect { logouts += it } }

            viewModel.requestLogout()
            advanceUntilIdle()

            assertEquals(emptyList<Unit>(), logouts)
            assertEquals(listOf("Salon · Radiateur fenêtre"), viewModel.uiState.value.logoutBlockedBy)
            viewModel.dismissLogoutBlocked()
            assertEquals(emptyList<String>(), viewModel.uiState.value.logoutBlockedBy)
            collector.cancel()
        }

    @Test
    fun `a stop scheduled for a radiator missing from the list still keeps the user from logging out`() =
        runTest(dispatcher) {
            autoStops.scheduled += "Cuisine"
            val viewModel = createViewModel()
            val logouts = mutableListOf<Unit>()
            val collector = launch { viewModel.logouts.collect { logouts += it } }

            viewModel.requestLogout()
            advanceUntilIdle()

            assertEquals(emptyList<Unit>(), logouts)
            assertEquals(listOf("Cuisine"), viewModel.uiState.value.logoutBlockedBy)
            collector.cancel()
        }

    @Test
    fun `a failed removal keeps the radiator and shows the error`() =
        runTest(dispatcher) {
            removal.result = RemovalResult.Failure(RemovalError.SESSION_EXPIRED)
            val viewModel = createViewModel()
            viewModel.onRadiatorsChanged(listOf(salon))

            viewModel.askRemoval(salon)
            viewModel.confirmRemoval()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(RemovalError.SESSION_EXPIRED, state.removalError)
            assertEquals(listOf(salon), state.radiators)
            assertEquals(emptyList<String>(), autoStops.disarmed)
            assertNull(state.removedName)
        }

    private class FakeRemoval : RadiatorRemoval {
        val calls = mutableListOf<String>()
        var result: RemovalResult = RemovalResult.Success

        override suspend fun remove(radiatorId: String): RemovalResult {
            calls += radiatorId
            return result
        }
    }

    private class FakeAutoStops : AutoStops {
        val disarmed = mutableListOf<String>()
        val scheduled = mutableSetOf<String>()

        override fun state(radiatorId: String) =
            AutoStopState(endTime = LocalTime.of(23, 0), scheduled = radiatorId in scheduled)

        override val scheduledStopTitles: List<String>
            get() = scheduled.toList()

        override fun clearFailedStop(radiatorId: String) = Unit

        override fun arm(
            radiatorId: String,
            title: String,
        ) = Unit

        override fun disarm(radiatorId: String) {
            disarmed += radiatorId
        }

        override fun setEndTime(
            radiatorId: String,
            title: String,
            endTime: LocalTime,
        ): Duration = Duration.ZERO

        override fun shouldAskExactAlarmPermission() = false
    }

    private class FakeIntervalStore : RefreshIntervalStore {
        var saved = RefreshInterval.DEFAULT

        override fun load() = saved

        override fun save(interval: RefreshInterval) {
            saved = interval
        }
    }

    private class FakeScheduler : RadiatorStatusScheduler {
        var starts = 0

        override fun start() {
            starts++
        }

        override fun stop() = Unit
    }
}
