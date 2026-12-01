package com.thermor.radiator.feature.radiators.autostop

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant

/**
 * Schedules automatic stops with exact alarms that also go off while the phone sleeps. Without the
 * "Alarms & reminders" permission, Android only allows an inexact alarm, which may be a few minutes late.
 */
class AlarmManagerAutoStopScheduler(
    private val context: Context,
) : AutoStopScheduler {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Whether stops go off to the minute. Always true before Android 12, where exact alarms need no permission. */
    fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    override fun schedule(
        radiatorId: String,
        at: Instant,
    ) {
        val intent = alarmIntent(radiatorId, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        }
    }

    override fun cancel(radiatorId: String) {
        alarmIntent(radiatorId, PendingIntent.FLAG_NO_CREATE)?.let {
            alarms.cancel(it)
            it.cancel()
        }
    }

    /** One alarm per radiator: the radiator id is the intent's data, so intents of different radiators differ. */
    private fun alarmIntent(
        radiatorId: String,
        flags: Int,
    ): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AutoStopReceiver::class.java)
                .setAction(AutoStopReceiver.ACTION_STOP)
                .setData(AutoStopReceiver.radiatorUri(radiatorId)),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )
}
