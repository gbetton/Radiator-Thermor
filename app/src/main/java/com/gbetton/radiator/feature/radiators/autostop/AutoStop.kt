package com.gbetton.radiator.feature.radiators.autostop

import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.radiators.data.CommandError
import com.gbetton.radiator.feature.radiators.data.CommandResult
import com.gbetton.radiator.feature.radiators.data.RadiatorController
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Turns radiators off at their end time, once after they are turned on from the app (issue #5).
 * Scheduling a stop records it in [store] and sets an alarm; when the alarm goes off, [run] sends the off
 * command, signing in again with the remembered credentials if the app was closed, and tells [reporter]
 * how it went.
 */
class AutoStop(
    private val store: AutoStopStore,
    private val scheduler: AutoStopScheduler,
    private val controller: RadiatorController,
    private val session: RememberedSession,
    private val reporter: AutoStopReporter,
    private val clock: Clock = Clock.systemDefaultZone(),
) : AutoStops {
    override fun state(radiatorId: String): AutoStopState =
        AutoStopState(
            endTime = store.endTime(radiatorId),
            scheduled = store.scheduledStop(radiatorId) != null,
            failedStop = store.failedStop(radiatorId),
        )

    override val scheduledStopTitles: List<String>
        get() = store.scheduledStops().keys.map { store.title(it) ?: it }

    override fun clearFailedStop(radiatorId: String) {
        store.setFailedStop(radiatorId, null)
    }

    override fun shouldAskExactAlarmPermission(): Boolean {
        if (scheduler.isExact || store.exactAlarmPermissionAsked) return false
        store.exactAlarmPermissionAsked = true
        return true
    }

    /** Schedules a stop of the radiator at its next end time, replacing any earlier one. */
    override fun arm(
        radiatorId: String,
        title: String,
    ) {
        val now = ZonedDateTime.now(clock)
        // Turned on after its end time: the radiator gets an end time half an hour or so from now.
        if (!isUpcoming(store.endTime(radiatorId), now)) store.setEndTime(radiatorId, endTimeSoonAfter(now))
        scheduleAt(radiatorId, title)
    }

    /** Schedules the radiator's stop at the next occurrence of its end time. */
    private fun scheduleAt(
        radiatorId: String,
        title: String,
    ): Instant {
        val at = nextStopAfter(store.endTime(radiatorId), ZonedDateTime.now(clock)).toInstant()
        store.setTitle(radiatorId, title)
        store.setScheduledStop(radiatorId, at)
        scheduler.schedule(radiatorId, at)
        return at
    }

    /**
     * Cancels the radiator's scheduled stop when it is turned off from the app. Its end time goes back to
     * 23:00, as after every stop.
     */
    override fun disarm(radiatorId: String) {
        store.setScheduledStop(radiatorId, null)
        scheduler.cancel(radiatorId)
        store.setEndTime(radiatorId, DEFAULT_END_TIME)
    }

    /**
     * Changes the radiator's end time and schedules a stop at it: later today, or tomorrow when the time has
     * already passed today.
     */
    override fun setEndTime(
        radiatorId: String,
        title: String,
        endTime: LocalTime,
    ): Duration {
        store.setEndTime(radiatorId, endTime)
        return Duration.between(Instant.now(clock), scheduleAt(radiatorId, title))
    }

    /**
     * Sets the alarms of the recorded stops again: alarms are lost when the phone restarts or the app is
     * force-stopped, and exact ones become possible when the user grants the permission. Called at every app
     * start for that reason. Stops whose time passed meanwhile are due now.
     */
    fun rescheduleAll() {
        val now = Instant.now(clock)
        store.scheduledStops().forEach { (radiatorId, at) -> scheduler.schedule(radiatorId, maxOf(at, now)) }
    }

    /**
     * Sends the off command of a stop that is due, if it is still recorded. Returns the outcome, reported to the
     * user on failure.
     */
    suspend fun run(radiatorId: String): CommandResult {
        // Nothing recorded: the stop was cancelled or already done (an alarm can go off twice, for example
        // when it is set again at app start while it is going off).
        if (store.scheduledStop(radiatorId) == null) return CommandResult.Success
        val endTime = store.endTime(radiatorId)
        val first = controller.setPower(radiatorId, on = false)
        val result =
            if (first == CommandResult.Failure(CommandError.SESSION_EXPIRED)) offAfterSigningIn(radiatorId) else first
        // Only once the outcome is known: if the work is interrupted before, the stop stays recorded and is sent
        // again when the alarms are set again (at the next app start or phone restart).
        store.setScheduledStop(radiatorId, null)
        if (result is CommandResult.Failure) {
            // Kept for the radiator card, in case the failure notification could not be shown.
            store.setFailedStop(radiatorId, endTime)
            reporter.failed(radiatorId, store.title(radiatorId) ?: radiatorId, endTime)
        } else {
            // Once off, the radiator's end time goes back to 23:00 for the next time it is turned on.
            store.setEndTime(radiatorId, DEFAULT_END_TIME)
            store.setFailedStop(radiatorId, null)
            reporter.stopped(radiatorId)
        }
        return result
    }

    private suspend fun offAfterSigningIn(radiatorId: String): CommandResult {
        val error =
            when (val login = session.signInAgain()) {
                null -> CommandError.SESSION_EXPIRED
                LoginResult.Success -> return controller.setPower(radiatorId, on = false)
                is LoginResult.Failure -> login.error.toCommandError()
            }
        return CommandResult.Failure(error)
    }
}

private fun LoginError.toCommandError(): CommandError =
    when (this) {
        LoginError.INVALID_CREDENTIALS -> CommandError.SESSION_EXPIRED
        LoginError.NETWORK -> CommandError.NETWORK
        LoginError.TOO_MANY_REQUESTS, LoginError.SERVICE_UNAVAILABLE -> CommandError.SERVICE_UNAVAILABLE
    }

/** Automatic stop of one radiator, as the radiator list shows it. */
data class AutoStopState(
    /** 23:00 unless the user changed it. */
    val endTime: LocalTime,
    /** Whether a stop is scheduled. */
    val scheduled: Boolean,
    /** End time of the last automatic stop if it failed, or null. */
    val failedStop: LocalTime? = null,
)

/** What the radiator list uses of automatic stops. */
interface AutoStops {
    /** The radiator's end time, whether its stop is scheduled, and its last failed stop. */
    fun state(radiatorId: String): AutoStopState

    /** Forgets the radiator's failed stop, once the user acts on the radiator again. */
    fun clearFailedStop(radiatorId: String)

    fun arm(
        radiatorId: String,
        title: String,
    )

    fun disarm(radiatorId: String)

    /** A time already passed today stops the radiator tomorrow. Returns how long until the stop. */
    fun setEndTime(
        radiatorId: String,
        title: String,
        endTime: LocalTime,
    ): Duration

    /**
     * True only the first time it is asked while stops cannot go off to the minute: the app then sends the
     * user to the "Alarms & reminders" settings once.
     */
    fun shouldAskExactAlarmPermission(): Boolean

    /** Names of the radiators whose automatic stop is scheduled, as saved when it was scheduled. */
    val scheduledStopTitles: List<String>
}

/** Sets and cancels the alarms of automatic stops. */
interface AutoStopScheduler {
    /** Whether alarms go off to the minute (exact alarms are allowed). */
    val isExact: Boolean

    fun schedule(
        radiatorId: String,
        at: Instant,
    )

    fun cancel(radiatorId: String)
}

/** Reports how automatic stops went. */
interface AutoStopReporter {
    /** The radiator was turned off. */
    suspend fun stopped(radiatorId: String)

    /** The radiator could not be turned off: the user is told. */
    fun failed(
        radiatorId: String,
        title: String,
        endTime: LocalTime,
    )
}
