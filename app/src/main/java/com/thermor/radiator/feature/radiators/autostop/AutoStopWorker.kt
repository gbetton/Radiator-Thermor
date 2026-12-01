package com.thermor.radiator.feature.radiators.autostop

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.thermor.radiator.R
import com.thermor.radiator.RadiatorApplication

/** Sends the off command of an automatic stop that is due. */
class AutoStopWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val radiatorId = inputData.getString(RADIATOR_ID) ?: return Result.failure()
        (applicationContext as RadiatorApplication).container.autoStop.run(radiatorId)
        // A failure is reported to the user; retrying later could turn the radiator off at an unexpected time.
        return Result.success()
    }

    /** Only used before Android 12, where expedited work runs as a foreground service with a notification. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification =
            NotificationCompat
                .Builder(applicationContext, AndroidAutoStopReporter.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_flame)
                .setContentTitle(applicationContext.getString(R.string.autostop_running))
                .setSilent(true)
                .build()
        AndroidAutoStopReporter.createChannel(applicationContext)
        return ForegroundInfo(FOREGROUND_NOTIFICATION_ID, notification)
    }

    companion object {
        const val RADIATOR_ID = "radiator_id"
        private const val FOREGROUND_NOTIFICATION_ID = 3
    }
}
