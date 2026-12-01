package com.thermor.radiator.feature.radiators.autostop

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.thermor.radiator.RadiatorApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives the alarm of an automatic stop and hands it to [AutoStopWorker], which may run longer than a
 * broadcast is allowed to. Also sets the alarms again after a restart of the phone, and when the user
 * grants the exact alarm permission.
 */
class AutoStopReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            ACTION_STOP -> {
                val radiatorId = intent.data?.getQueryParameter(RADIATOR_PARAMETER) ?: return
                val request =
                    OneTimeWorkRequestBuilder<AutoStopWorker>()
                        .setInputData(Data.Builder().putString(AutoStopWorker.RADIATOR_ID, radiatorId).build())
                        // Expedited, so the stop is not deferred while the phone sleeps.
                        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                        .build()
                WorkManager
                    .getInstance(context)
                    // KEEP: a second alarm for the same stop never cancels one that is being sent.
                    .enqueueUniqueWork("auto-stop:$radiatorId", ExistingWorkPolicy.KEEP, request)
            }

            Intent.ACTION_BOOT_COMPLETED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                val application = context.applicationContext as RadiatorApplication
                // Off the main thread: the first use builds the stop graph and reads the preferences.
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        application.container.autoStop.rescheduleAll()
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_STOP = "com.thermor.radiator.action.AUTO_STOP"
        private const val RADIATOR_PARAMETER = "radiator"

        fun radiatorUri(radiatorId: String): Uri =
            Uri
                .Builder()
                .scheme("radiateur")
                .authority("auto-stop")
                .appendQueryParameter(RADIATOR_PARAMETER, radiatorId)
                .build()
    }
}
