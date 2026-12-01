package com.thermor.radiator.feature.settings

import com.thermor.radiator.feature.login.data.CredentialStore
import com.thermor.radiator.feature.login.data.Credentials
import com.thermor.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.thermor.radiator.feature.settings.data.RefreshInterval
import com.thermor.radiator.feature.settings.data.RefreshIntervalStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// setMain and resetMain are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val intervalStore = FakeIntervalStore()
    private val credentialStore = FakeCredentialStore()
    private val scheduler = FakeScheduler()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() =
        SettingsViewModel(intervalStore, credentialStore, scheduler, ioDispatcher = dispatcher)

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

    private class FakeIntervalStore : RefreshIntervalStore {
        var saved = RefreshInterval.DEFAULT

        override fun load() = saved

        override fun save(interval: RefreshInterval) {
            saved = interval
        }
    }

    private class FakeCredentialStore : CredentialStore {
        var saved: Credentials? = null

        override fun load(): Credentials? = saved

        override fun save(credentials: Credentials) {
            saved = credentials
        }

        override fun clear() {
            saved = null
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
