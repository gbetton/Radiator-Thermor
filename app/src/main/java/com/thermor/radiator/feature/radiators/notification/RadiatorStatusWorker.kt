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
import com.thermor.radiator.feature.settings.data.RefreshIntervalStore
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
    /** Starts the check, or moves a running check to the interval saved in the settings. */
    fun start()

    fun stop()
}

/**
 * Checks the radiators at the interval chosen in the settings, while a network is available. WorkManager
 * keeps the schedule across app restarts and device reboots.
 */
class WorkManagerRadiatorStatusScheduler(
    private val context: Context,
    private val intervalStore: RefreshIntervalStore,
) : RadiatorStatusScheduler {
    override fun start() {
        val request =
            PeriodicWorkRequestBuilder<RadiatorStatusWorker>(intervalStore.load().minutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        // UPDATE applies a new interval to a running check without resetting it.
        WorkManager
            .getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    override fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private companion object {
        const val WORK_NAME = "radiator-status-check"
    }
}
