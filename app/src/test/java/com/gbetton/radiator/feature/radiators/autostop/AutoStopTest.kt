package com.gbetton.radiator.feature.radiators.autostop

import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.radiators.data.CommandError
import com.gbetton.radiator.feature.radiators.data.CommandResult
import com.gbetton.radiator.feature.radiators.data.RadiatorController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class AutoStopTest {
    private val paris = ZoneId.of("Europe/Paris")

    // 1 December 2026, 18:30 in Paris (UTC+1).
    private val clock = Clock.fixed(Instant.parse("2026-12-01T17:30:00Z"), paris)
    private val chambre = "io://g/1#1"
    private val store = FakeStore()
    private val scheduler = FakeScheduler()
    private val controller = FakeController()
    private val login = FakeLogin()
    private val credentials = FakeCredentials()
    private val reporter = FakeReporter()
    private val autoStop =
        AutoStop(
            store = store,
            scheduler = scheduler,
            controller = controller,
            session = RememberedSession(login, credentials, AlwaysReconnect(), Dispatchers.Unconfined),
            reporter = reporter,
            clock = clock,
        )

    @Test
    fun `arming schedules a stop at the next end time, 23 00 by default`() {
        autoStop.arm(chambre, "Chambre")

        val at = Instant.parse("2026-12-01T22:00:00Z")
        assertEquals(at, store.stops[chambre])
        assertEquals(mapOf(chambre to at), scheduler.alarms)
        assertEquals("Chambre", store.titles[chambre])
    }

    @Test
    fun `a new end time schedules the stop for that radiator only`() {
        // 18:30 now: the radiator stays on 2 h 45 more.
        assertEquals(Duration.ofMinutes(165), autoStop.setEndTime(chambre, "Chambre", LocalTime.of(21, 15)))

        assertEquals(LocalTime.of(21, 15), store.endTime(chambre))
        assertEquals(LocalTime.of(23, 0), store.endTime("io://g/2#1"))
        assertEquals(Instant.parse("2026-12-01T20:15:00Z"), scheduler.alarms[chambre])
        assertEquals(setOf(chambre), scheduler.alarms.keys)
    }

    @Test
    fun `an end time already passed today stops the radiator tomorrow`() {
        autoStop.setEndTime(chambre, "Chambre", LocalTime.of(7, 0))

        assertEquals(LocalTime.of(7, 0), store.endTime(chambre))
        assertEquals(Instant.parse("2026-12-02T06:00:00Z"), scheduler.alarms[chambre])
    }

    @Test
    fun `turned on after its end time, the radiator stops about half an hour later`() {
        // 18:30 in Paris, after an end time of 17:00: 18:30 + 30 min = 19:00.
        store.endTimes[chambre] = LocalTime.of(17, 0)

        autoStop.arm(chambre, "Chambre")

        assertEquals(LocalTime.of(19, 0), store.endTime(chambre))
        assertEquals(Instant.parse("2026-12-01T18:00:00Z"), scheduler.alarms[chambre])
    }

    @Test
    fun `the scheduled stops are named by the title saved when they were scheduled`() {
        autoStop.arm(chambre, "Chambre")

        assertEquals(listOf("Chambre"), autoStop.scheduledStopTitles)

        autoStop.disarm(chambre)
        assertEquals(emptyList<String>(), autoStop.scheduledStopTitles)
    }

    @Test
    fun `turning off from the app cancels the stop and resets the end time to 23 00`() {
        autoStop.setEndTime(chambre, "Chambre", LocalTime.of(21, 15))

        autoStop.disarm(chambre)

        assertNull(store.stops[chambre])
        assertEquals(emptyMap<String, Instant>(), scheduler.alarms)
        assertEquals(LocalTime.of(23, 0), store.endTime(chambre))
    }

    @Test
    fun `rescheduling sets the alarms again, and a stop whose time passed is due now`() {
        store.stops[chambre] = Instant.parse("2026-12-01T22:00:00Z")
        store.stops["io://g/2#1"] = Instant.parse("2026-12-01T05:00:00Z")

        autoStop.rescheduleAll()

        assertEquals(
            mapOf(chambre to Instant.parse("2026-12-01T22:00:00Z"), "io://g/2#1" to Instant.now(clock)),
            scheduler.alarms,
        )
    }

    @Test
    fun `a due stop turns the radiator off, forgets the stop and resets the end time to 23 00`() =
        runTest {
            autoStop.setEndTime(chambre, "Chambre", LocalTime.of(21, 15))

            assertEquals(CommandResult.Success, autoStop.run(chambre))

            assertEquals(listOf("off $chambre"), controller.sent)
            assertNull(store.stops[chambre])
            assertEquals(LocalTime.of(23, 0), store.endTime(chambre))
            assertEquals(listOf(chambre), reporter.stopped)
        }

    @Test
    fun `a stop that is no longer recorded sends nothing, so a second alarm is harmless`() =
        runTest {
            autoStop.arm(chambre, "Chambre")
            autoStop.run(chambre)

            autoStop.run(chambre)

            assertEquals(listOf("off $chambre"), controller.sent)
        }

    @Test
    fun `an interrupted stop stays recorded, so it is sent again when the alarms are set again`() =
        runTest {
            autoStop.arm(chambre, "Chambre")
            controller.hang = true

            val job = launch { autoStop.run(chambre) }
            runCurrent()
            job.cancel()
            runCurrent()

            assertEquals(Instant.parse("2026-12-01T22:00:00Z"), store.stops[chambre])
            assertEquals(emptyList<String>(), reporter.failures)
        }

    @Test
    fun `a failed stop is recorded for the radiator card, and a later success clears it`() =
        runTest {
            autoStop.setEndTime(chambre, "Chambre", LocalTime.of(22, 30))
            controller.results += CommandResult.Failure(CommandError.REJECTED)
            autoStop.run(chambre)
            assertEquals(LocalTime.of(22, 30), store.failed[chambre])

            autoStop.arm(chambre, "Chambre")
            autoStop.run(chambre)
            assertNull(store.failed[chambre])
        }

    @Test
    fun `a failed stop keeps the end time`() =
        runTest {
            autoStop.setEndTime(chambre, "Chambre", LocalTime.of(21, 15))
            controller.results += CommandResult.Failure(CommandError.NO_CONFIRMATION)

            autoStop.run(chambre)

            assertEquals(LocalTime.of(21, 15), store.endTime(chambre))
        }

    @Test
    fun `an expired session signs in again with the remembered credentials before turning off`() =
        runTest {
            credentials.saved = Credentials("jane@example.com", "s3cret")
            autoStop.arm(chambre, "Chambre")
            controller.results += CommandResult.Failure(CommandError.SESSION_EXPIRED)

            assertEquals(CommandResult.Success, autoStop.run(chambre))

            assertEquals(1, login.attempts)
            assertEquals(listOf("off $chambre", "off $chambre"), controller.sent)
        }

    @Test
    fun `a failed stop is reported with the room and the end time`() =
        runTest {
            autoStop.setEndTime(chambre, "Chambre", LocalTime.of(22, 30))
            controller.results += CommandResult.Failure(CommandError.REJECTED)

            assertEquals(CommandResult.Failure(CommandError.REJECTED), autoStop.run(chambre))

            assertEquals(listOf("Chambre 22:30"), reporter.failures)
            assertEquals(emptyList<String>(), reporter.stopped)
        }

    @Test
    fun `without remembered credentials an expired session is reported as a failure`() =
        runTest {
            autoStop.arm(chambre, "Chambre")
            controller.results += CommandResult.Failure(CommandError.SESSION_EXPIRED)
            login.result = LoginResult.Failure(LoginError.INVALID_CREDENTIALS)

            assertEquals(CommandResult.Failure(CommandError.SESSION_EXPIRED), autoStop.run(chambre))

            assertEquals(0, login.attempts)
            assertEquals(listOf("Chambre 23:00"), reporter.failures)
        }

    @Test
    fun `the state of a radiator gives its end time, scheduled stop and failed stop`() {
        autoStop.setEndTime(chambre, "Chambre", LocalTime.of(21, 15))
        store.failed[chambre] = LocalTime.of(20, 0)

        assertEquals(
            AutoStopState(LocalTime.of(21, 15), scheduled = true, failedStop = LocalTime.of(20, 0)),
            autoStop.state(chambre),
        )

        autoStop.clearFailedStop(chambre)
        assertNull(autoStop.state(chambre).failedStop)
    }

    @Test
    fun `the exact alarm permission is asked for only once, and only when it is missing`() {
        assertEquals(false, autoStop.shouldAskExactAlarmPermission())

        scheduler.isExact = false
        assertEquals(true, autoStop.shouldAskExactAlarmPermission())
        assertEquals(false, autoStop.shouldAskExactAlarmPermission())
    }

    private class FakeStore : AutoStopStore {
        val endTimes = mutableMapOf<String, LocalTime>()
        val stops = mutableMapOf<String, Instant>()
        val titles = mutableMapOf<String, String>()

        override fun endTime(radiatorId: String) = endTimes[radiatorId] ?: DEFAULT_END_TIME

        override fun setEndTime(
            radiatorId: String,
            endTime: LocalTime,
        ) {
            endTimes[radiatorId] = endTime
        }

        override fun scheduledStop(radiatorId: String) = stops[radiatorId]

        override fun setScheduledStop(
            radiatorId: String,
            at: Instant?,
        ) {
            if (at == null) stops.remove(radiatorId) else stops[radiatorId] = at
        }

        override fun scheduledStops(): Map<String, Instant> = stops.toMap()

        override fun title(radiatorId: String) = titles[radiatorId]

        override fun setTitle(
            radiatorId: String,
            title: String,
        ) {
            titles[radiatorId] = title
        }

        val failed = mutableMapOf<String, LocalTime>()

        override fun failedStop(radiatorId: String) = failed[radiatorId]

        override fun setFailedStop(
            radiatorId: String,
            endTime: LocalTime?,
        ) {
            if (endTime == null) failed.remove(radiatorId) else failed[radiatorId] = endTime
        }

        override var exactAlarmPermissionAsked = false
    }

    private class FakeScheduler : AutoStopScheduler {
        val alarms = mutableMapOf<String, Instant>()
        override var isExact = true

        override fun schedule(
            radiatorId: String,
            at: Instant,
        ) {
            alarms[radiatorId] = at
        }

        override fun cancel(radiatorId: String) {
            alarms.remove(radiatorId)
        }
    }

    private class FakeController : RadiatorController {
        val results = ArrayDeque<CommandResult>()
        val sent = mutableListOf<String>()

        /** Makes commands wait forever, like a command still running when the work is stopped. */
        var hang = false

        override suspend fun setPower(
            radiatorId: String,
            on: Boolean,
        ): CommandResult {
            if (hang) awaitCancellation()
            sent += "${if (on) "on" else "off"} $radiatorId"
            return results.removeFirstOrNull() ?: CommandResult.Success
        }

        override suspend fun setSetpoint(
            radiatorId: String,
            celsius: Double,
        ) = CommandResult.Success
    }

    private class FakeLogin : LoginRepository {
        var result: LoginResult = LoginResult.Success
        var attempts = 0

        override suspend fun login(credentials: Credentials): LoginResult {
            attempts++
            return result
        }
    }

    private class FakeCredentials : CredentialStore {
        var saved: Credentials? = null

        override fun load() = saved

        override fun save(credentials: Credentials) {
            saved = credentials
        }

        override fun clear() {
            saved = null
        }
    }

    private class FakeReporter : AutoStopReporter {
        val stopped = mutableListOf<String>()
        val failures = mutableListOf<String>()

        override suspend fun stopped(radiatorId: String) {
            stopped += radiatorId
        }

        override fun failed(
            radiatorId: String,
            title: String,
            endTime: LocalTime,
        ) {
            failures += "$title ${endTime.formatEndTime()}"
        }
    }

    private class AlwaysReconnect : AutoReconnectStore {
        override var enabled = true
    }
}
