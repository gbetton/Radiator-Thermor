package com.gbetton.radiator.feature.radiators

import com.gbetton.radiator.feature.radiators.autostop.AutoStopState
import com.gbetton.radiator.feature.radiators.autostop.AutoStops
import com.gbetton.radiator.feature.radiators.data.CommandError
import com.gbetton.radiator.feature.radiators.data.CommandResult
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.RadiatorController
import com.gbetton.radiator.feature.radiators.data.RadiatorOrderStore
import com.gbetton.radiator.feature.radiators.data.RadiatorRepository
import com.gbetton.radiator.feature.radiators.data.RadiatorsError
import com.gbetton.radiator.feature.radiators.data.RadiatorsResult
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
import java.time.LocalTime
import kotlin.time.Duration.Companion.seconds

// setMain and resetMain are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class RadiatorsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRadiatorRepository()
    private val controller = FakeRadiatorController()
    private val notifier = FakeStatusNotifier()
    private val autoStops = FakeAutoStops()
    private val orderStore = FakeOrderStore()
    private val salon =
        Radiator(
            id = "io://g/1#1",
            name = "Salon",
            measuredTemperature = 20.0,
            operatingState = OperatingState.ON,
            setpoint = 21.0,
            canSwitchPower = true,
            setpointRange = 7.0..28.0,
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = RadiatorsViewModel(repository, controller, notifier, autoStops, orderStore)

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

    /** Loads [salon] once and returns the view model with it on screen. */
    private fun TestScope.loadedViewModel(): RadiatorsViewModel {
        repository.results += RadiatorsResult.Success(listOf(salon))
        val viewModel = createViewModel()
        viewModel.refresh()
        runCurrent()
        return viewModel
    }

    @Test
    fun `turning off shows the radiator off only once the command is confirmed`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            val answer = CompletableDeferred<CommandResult>()
            controller.answers += answer

            viewModel.setPower(salon.id, on = false)
            runCurrent()
            assertEquals(setOf(salon.id), viewModel.uiState.value.pendingCommands)
            assertEquals(
                OperatingState.ON,
                viewModel.uiState.value.radiators
                    .single()
                    .operatingState,
            )

            answer.complete(CommandResult.Success)
            runCurrent()
            assertEquals(emptySet<String>(), viewModel.uiState.value.pendingCommands)
            assertEquals(
                OperatingState.OFF,
                viewModel.uiState.value.radiators
                    .single()
                    .operatingState,
            )
            assertEquals(listOf("power ${salon.id} false"), controller.sent)
        }

    @Test
    fun `a failed command keeps the previous state and reports the error`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            controller.answers += CompletableDeferred(CommandResult.Failure(CommandError.REJECTED))

            viewModel.setPower(salon.id, on = false)
            runCurrent()

            val state = viewModel.uiState.value
            assertEquals(OperatingState.ON, state.radiators.single().operatingState)
            assertEquals(mapOf(salon.id to CommandError.REJECTED), state.commandErrors)
            assertEquals(emptySet<String>(), state.pendingCommands)
        }

    @Test
    fun `repeated setpoint presses send one command after the delay`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            controller.answers += CompletableDeferred(CommandResult.Success)

            viewModel.changeSetpoint(salon.id, steps = 1)
            advanceTimeBy(1.seconds)
            viewModel.changeSetpoint(salon.id, steps = 1)
            runCurrent()
            assertEquals(mapOf(salon.id to 22.0), viewModel.uiState.value.draftSetpoints)
            assertEquals(
                21.0,
                viewModel.uiState.value.radiators
                    .single()
                    .setpoint,
            )
            assertEquals(emptyList<String>(), controller.sent)

            advanceTimeBy(2.seconds)
            runCurrent()

            assertEquals(listOf("setpoint ${salon.id} 22.0"), controller.sent)
            assertEquals(
                22.0,
                viewModel.uiState.value.radiators
                    .single()
                    .setpoint,
            )
            assertEquals(emptyMap<String, Double>(), viewModel.uiState.value.draftSetpoints)
        }

    @Test
    fun `a new setpoint press while one is being confirmed clears the pending state of the first`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            controller.answers += CompletableDeferred() // Never confirmed.

            viewModel.changeSetpoint(salon.id, steps = 1)
            advanceTimeBy(3.seconds)
            runCurrent()
            assertEquals(setOf(salon.id), viewModel.uiState.value.pendingCommands)

            viewModel.changeSetpoint(salon.id, steps = 1)
            runCurrent()

            assertEquals(emptySet<String>(), viewModel.uiState.value.pendingCommands)
            assertEquals(mapOf(salon.id to 22.0), viewModel.uiState.value.draftSetpoints)
        }

    @Test
    fun `a failed setpoint goes back to the radiator's setpoint`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            controller.answers += CompletableDeferred(CommandResult.Failure(CommandError.NO_CONFIRMATION))

            viewModel.changeSetpoint(salon.id, steps = -1)
            advanceTimeBy(3.seconds)
            runCurrent()

            val state = viewModel.uiState.value
            assertEquals(21.0, state.radiators.single().setpoint)
            assertEquals(emptyMap<String, Double>(), state.draftSetpoints)
            assertEquals(mapOf(salon.id to CommandError.NO_CONFIRMATION), state.commandErrors)
        }

    @Test
    fun `the setpoint stays within the range the radiator accepts`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()

            viewModel.changeSetpoint(salon.id, steps = 20)
            runCurrent()

            assertEquals(mapOf(salon.id to 28.0), viewModel.uiState.value.draftSetpoints)
        }

    @Test
    fun `the status icon follows loads and confirmed commands, but not the loading state`() =
        runTest(dispatcher) {
            repository.results += RadiatorsResult.Success(listOf(salon))
            val viewModel = createViewModel()
            runCurrent()
            assertEquals(emptyList<List<Radiator>>(), notifier.updates)

            viewModel.refresh()
            runCurrent()
            assertEquals(listOf(listOf(salon)), notifier.updates)

            viewModel.setPower(salon.id, on = false)
            runCurrent()
            assertEquals(
                OperatingState.OFF,
                notifier.updates
                    .last()
                    .single()
                    .operatingState,
            )
        }

    @Test
    fun `signing out removes the status icon`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()

            viewModel.onSignOut()

            assertEquals(1, notifier.clears)
        }

    @Test
    fun `turning a radiator on from the app schedules its stop, turning it off cancels it`() =
        runTest(dispatcher) {
            repository.results += RadiatorsResult.Success(listOf(salon.copy(operatingState = OperatingState.OFF)))
            val viewModel = createViewModel()
            viewModel.refresh()
            runCurrent()
            assertEquals(mapOf(salon.id to LocalTime.of(23, 0)), viewModel.uiState.value.endTimes)
            assertEquals(emptySet<String>(), viewModel.uiState.value.scheduledStops)

            viewModel.setPower(salon.id, on = true)
            runCurrent()
            assertEquals(listOf("arm ${salon.id} Salon"), autoStops.calls)
            assertEquals(setOf(salon.id), viewModel.uiState.value.scheduledStops)

            viewModel.setPower(salon.id, on = false)
            runCurrent()
            assertEquals(listOf("arm ${salon.id} Salon", "disarm ${salon.id}"), autoStops.calls)
            assertEquals(emptySet<String>(), viewModel.uiState.value.scheduledStops)
        }

    @Test
    fun `a failed power command does not touch the automatic stop`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            controller.answers += CompletableDeferred(CommandResult.Failure(CommandError.REJECTED))

            viewModel.setPower(salon.id, on = false)
            runCurrent()

            assertEquals(emptyList<String>(), autoStops.calls)
        }

    @Test
    fun `changing the end time schedules the stop and asks once for the exact alarm permission`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            autoStops.exact = false

            viewModel.setEndTime(salon.id, LocalTime.of(22, 15))

            val state = viewModel.uiState.value
            assertEquals(LocalTime.of(22, 15), state.endTimes[salon.id])
            assertEquals(setOf(salon.id), state.scheduledStops)
            assertTrue(state.askExactAlarmPermission)

            viewModel.onExactAlarmPermissionAsked()
            viewModel.setEndTime(salon.id, LocalTime.of(22, 30))
            assertFalse(viewModel.uiState.value.askExactAlarmPermission)
        }

    @Test
    fun `changing the end time tells how long the radiator will stay on`() =
        runTest(dispatcher) {
            val viewModel = loadedViewModel()
            val notice = async { viewModel.endTimeNotices.first() }

            viewModel.setEndTime(salon.id, LocalTime.of(22, 0))
            runCurrent()

            assertEquals(EndTimeNotice(salon.id, "Salon", java.time.Duration.ofMinutes(150)), notice.await())
        }

    @Test
    fun `a failed automatic stop shows until the user acts on that radiator`() =
        runTest(dispatcher) {
            val bureau = salon.copy(id = "io://g/2#1", name = "Bureau")
            autoStops.failed[salon.id] = LocalTime.of(23, 0)
            autoStops.failed[bureau.id] = LocalTime.of(22, 0)
            repository.results += RadiatorsResult.Success(listOf(salon, bureau))
            val viewModel = createViewModel()
            viewModel.refresh()
            runCurrent()
            assertEquals(
                mapOf(salon.id to LocalTime.of(23, 0), bureau.id to LocalTime.of(22, 0)),
                viewModel.uiState.value.failedStops,
            )

            viewModel.changeSetpoint(salon.id, steps = 1)

            assertEquals(mapOf(bureau.id to LocalTime.of(22, 0)), viewModel.uiState.value.failedStops)
            assertEquals(mapOf(bureau.id to LocalTime.of(22, 0)), autoStops.failed)
        }

    @Test
    fun `radiators follow the saved order within their groups`() =
        runTest(dispatcher) {
            val bureau = salon.copy(id = "io://g/2#1", name = "Bureau")
            val cave = salon.copy(id = "io://g/3#1", name = "Cave", operatingState = OperatingState.OFF)
            orderStore.saved = listOf(cave.id, salon.id, bureau.id)
            repository.results += RadiatorsResult.Success(listOf(bureau, cave, salon))
            val viewModel = createViewModel()

            val job = launch { viewModel.keepRefreshed() }
            runCurrent()

            assertEquals(listOf(salon, bureau, cave), viewModel.uiState.value.orderedRadiators)
            job.cancel()
        }

    @Test
    fun `moving a radiator within its group keeps the new order`() =
        runTest(dispatcher) {
            val bureau = salon.copy(id = "io://g/2#1", name = "Bureau")
            // Absent from this answer, for example unplugged: it keeps its place for when it comes back.
            orderStore.saved = listOf("io://g/9#1", salon.id, bureau.id)
            repository.results += RadiatorsResult.Success(listOf(salon, bureau))
            val viewModel = createViewModel()
            val job = launch { viewModel.keepRefreshed() }
            runCurrent()

            viewModel.moveRadiator(bureau.id, salon.id)
            runCurrent()

            assertEquals(listOf(bureau, salon), viewModel.uiState.value.orderedRadiators)
            assertEquals(listOf(bureau.id, salon.id, "io://g/9#1"), orderStore.saved)
            // The status icon lists the rooms in the new order.
            assertEquals(2, notifier.updates.size)
            job.cancel()
        }

    @Test
    fun `a radiator cannot move into another state group`() =
        runTest(dispatcher) {
            val bureau = salon.copy(id = "io://g/2#1", name = "Bureau", operatingState = OperatingState.OFF)
            repository.results += RadiatorsResult.Success(listOf(salon, bureau))
            val viewModel = createViewModel()
            val job = launch { viewModel.keepRefreshed() }
            runCurrent()

            viewModel.moveRadiator(bureau.id, salon.id)

            assertEquals(listOf(salon, bureau), viewModel.uiState.value.orderedRadiators)
            assertEquals(emptyList<String>(), orderStore.saved)
            job.cancel()
        }

    private class FakeOrderStore : RadiatorOrderStore {
        var saved: List<String> = emptyList()

        override fun load() = saved

        override fun save(order: List<String>) {
            saved = order
        }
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

    private class FakeRadiatorController : RadiatorController {
        val answers = ArrayDeque<CompletableDeferred<CommandResult>>()
        val sent = mutableListOf<String>()

        override suspend fun setPower(
            radiatorId: String,
            on: Boolean,
        ): CommandResult {
            sent += "power $radiatorId $on"
            return answers.removeFirstOrNull()?.await() ?: CommandResult.Success
        }

        override suspend fun setSetpoint(
            radiatorId: String,
            celsius: Double,
        ): CommandResult {
            sent += "setpoint $radiatorId $celsius"
            return answers.removeFirstOrNull()?.await() ?: CommandResult.Success
        }
    }

    private class FakeStatusNotifier : RadiatorStatusNotifier {
        val updates = mutableListOf<List<Radiator>>()
        var clears = 0

        override fun update(radiators: List<Radiator>) {
            updates += radiators
        }

        override fun clear() {
            clears++
        }
    }

    private class FakeAutoStops : AutoStops {
        val endTimes = mutableMapOf<String, LocalTime>()
        val scheduled = mutableSetOf<String>()
        val calls = mutableListOf<String>()
        var exact = true
        private var asked = false

        val failed = mutableMapOf<String, LocalTime>()

        override fun state(radiatorId: String) =
            AutoStopState(
                endTime = endTimes[radiatorId] ?: LocalTime.of(23, 0),
                scheduled = radiatorId in scheduled,
                failedStop = failed[radiatorId],
            )

        override fun clearFailedStop(radiatorId: String) {
            failed -= radiatorId
        }

        override fun arm(
            radiatorId: String,
            title: String,
        ) {
            calls += "arm $radiatorId $title"
            scheduled += radiatorId
        }

        override fun disarm(radiatorId: String) {
            calls += "disarm $radiatorId"
            scheduled -= radiatorId
        }

        override fun setEndTime(
            radiatorId: String,
            title: String,
            endTime: LocalTime,
        ): java.time.Duration {
            endTimes[radiatorId] = endTime
            scheduled += radiatorId
            return java.time.Duration.ofMinutes(150)
        }

        override val scheduledStopTitles: List<String> = emptyList()

        override fun shouldAskExactAlarmPermission(): Boolean {
            if (exact || asked) return false
            asked = true
            return true
        }
    }
}
