package com.thermor.radiator.feature.radiators

import com.thermor.radiator.feature.radiators.data.OperatingState
import com.thermor.radiator.feature.radiators.data.Radiator
import com.thermor.radiator.feature.radiators.data.RadiatorRepository
import com.thermor.radiator.feature.radiators.data.RadiatorsError
import com.thermor.radiator.feature.radiators.data.RadiatorsResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

// setMain and resetMain are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class RadiatorsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRadiatorRepository()
    private val salon = Radiator("io://g/1#1", "Salon", 20.0, OperatingState.ON, 21.0)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = RadiatorsViewModel(repository, refreshInterval = 60.seconds)

    @Test
    fun `starts loading and shows the radiators of the first answer`() =
        runTest(dispatcher) {
            repository.results += RadiatorsResult.Success(listOf(salon))
            val viewModel = createViewModel()
            assertTrue(viewModel.uiState.value.isLoading)

            val job = launch { viewModel.keepRefreshed() }
            runCurrent()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertEquals(listOf(salon), state.radiators)
            assertNull(state.error)
            job.cancel()
        }

    @Test
    fun `refreshes every interval while kept refreshed and stops when cancelled`() =
        runTest(dispatcher) {
            val off = salon.copy(operatingState = OperatingState.OFF)
            repository.results += RadiatorsResult.Success(listOf(salon))
            repository.results += RadiatorsResult.Success(listOf(off))
            val viewModel = createViewModel()

            val job = launch { viewModel.keepRefreshed() }
            runCurrent()
            assertEquals(1, repository.calls)
            advanceTimeBy(60.seconds)
            runCurrent()

            assertEquals(2, repository.calls)
            assertEquals(listOf(off), viewModel.uiState.value.radiators)

            job.cancel()
            advanceTimeBy(300.seconds)
            assertEquals(2, repository.calls)
        }

    @Test
    fun `a failure keeps the last radiators and reports the error until the next success`() =
        runTest(dispatcher) {
            repository.results += RadiatorsResult.Success(listOf(salon))
            repository.results += RadiatorsResult.Failure(RadiatorsError.NETWORK)
            repository.results += RadiatorsResult.Success(listOf(salon))
            val viewModel = createViewModel()
            val job = launch { viewModel.keepRefreshed() }
            runCurrent()

            viewModel.refresh()
            runCurrent()
            assertEquals(RadiatorsError.NETWORK, viewModel.uiState.value.error)
            assertEquals(listOf(salon), viewModel.uiState.value.radiators)

            viewModel.refresh()
            runCurrent()
            assertNull(viewModel.uiState.value.error)
            job.cancel()
        }

    @Test
    fun `refresh shows the refreshing indicator until the answer arrives`() =
        runTest(dispatcher) {
            val answer = CompletableDeferred<RadiatorsResult>()
            repository.pending = answer
            val viewModel = createViewModel()

            viewModel.refresh()
            runCurrent()
            assertTrue(viewModel.uiState.value.isRefreshing)

            answer.complete(RadiatorsResult.Success(listOf(salon)))
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isRefreshing)
            assertEquals(listOf(salon), viewModel.uiState.value.radiators)
        }

    private class FakeRadiatorRepository : RadiatorRepository {
        val results = ArrayDeque<RadiatorsResult>()
        var pending: CompletableDeferred<RadiatorsResult>? = null
        var calls = 0

        override suspend fun radiators(): RadiatorsResult {
            calls++
            pending?.let { return it.await() }
            return results.removeFirstOrNull() ?: RadiatorsResult.Success(emptyList())
        }
    }
}
