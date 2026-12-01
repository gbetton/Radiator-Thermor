package com.thermor.radiator.feature.radiators.autostop

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.thermor.radiator.R
import com.thermor.radiator.feature.radiators.notification.AndroidRadiatorStatusNotifier
import java.time.LocalTime

/**
 * Notifies, with the normal notification sound, that an automatic stop failed; tapping it opens the app.
 * After a successful stop, [onStopped] gets the stopped radiator, so the status bar icon follows at once
 * without waiting for the next check.
 */
class AndroidAutoStopReporter(
    private val context: Context,
    private val onStopped: suspend (radiatorId: String) -> Unit,
) : AutoStopReporter {
    override suspend fun stopped(radiatorId: String) {
        onStopped(radiatorId)
    }

    override fun failed(
        radiatorId: String,
        title: String,
        endTime: LocalTime,
    ) {
        val allowed =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        createChannel(context)
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_flame)
                .setContentTitle(context.getString(R.string.autostop_failed_title, title))
                .setContentText(context.getString(R.string.autostop_failed_text, endTime.formatEndTime()))
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        AndroidRadiatorStatusNotifier.appLaunchIntent(context),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                ).build()
        // One notification per radiator, so failures of two radiators do not replace each other.
        NotificationManagerCompat.from(context).notify(radiatorId, NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "auto_stop_failures"
        private const val NOTIFICATION_ID = 2

        fun createChannel(context: Context) {
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.autostop_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.autostop_channel_description) }
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }
    }
}
