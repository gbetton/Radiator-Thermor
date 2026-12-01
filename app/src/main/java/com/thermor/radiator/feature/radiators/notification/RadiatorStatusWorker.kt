package com.thermor.radiator.feature.radiators.notification

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thermor.radiator.RadiatorApplication
import java.util.concurrent.TimeUnit

/** Runs a [RadiatorStatusCheck] in the background. */
class RadiatorStatusWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as RadiatorApplication).container.radiatorStatusCheck.run()
        // A failed read is retried at the next period anyway.
        return Result.success()
    }
}

/** Starts and stops the background status check. */
interface RadiatorStatusScheduler {
    fun start()

    fun stop()
}

/**
 * Checks the radiators every 15 minutes, the shortest period Android allows for background work, while
 * a network is available. WorkManager keeps the schedule across app restarts and device reboots.
 */
class WorkManagerRadiatorStatusScheduler(
    private val context: Context,
) : RadiatorStatusScheduler {
    override fun start() {
        val request =
            PeriodicWorkRequestBuilder<RadiatorStatusWorker>(CHECK_PERIOD_MINUTES, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        WorkManager
            .getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private companion object {
        const val WORK_NAME = "radiator-status-check"
        const val CHECK_PERIOD_MINUTES = 15L
    }
}
