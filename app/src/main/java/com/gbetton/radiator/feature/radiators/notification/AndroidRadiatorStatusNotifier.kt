package com.gbetton.radiator.feature.radiators.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gbetton.radiator.MainActivity
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.RadiatorOrderStore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shows the heating status as an ongoing, silent notification, so its icon stays in the status bar
 * while at least one radiator is on. Tapping it opens the app. Rooms follow the order kept in [orderStore].
 */
class AndroidRadiatorStatusNotifier(
    private val context: Context,
    private val orderStore: RadiatorOrderStore,
) : RadiatorStatusNotifier {
    private val notifications = NotificationManagerCompat.from(context)

    /** The channel is set up on the first notification only: it then stays until the app is uninstalled. */
    private val channelCreated = AtomicBoolean(false)

    override fun update(radiators: List<Radiator>) {
        val status = radiators.heatingStatus(orderStore.load())
        // Android 13 and later need the user's permission to show notifications.
        val allowed =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (status == null) {
            clear()
        } else if (allowed) {
            if (channelCreated.compareAndSet(false, true)) createChannel()
            notifications.notify(NOTIFICATION_ID, build(status))
        }
    }

    override fun clear() {
        notifications.cancel(NOTIFICATION_ID)
    }

    private fun createChannel() {
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.radiators_on_channel_name),
                // Low importance: a silent notification, which Android shows folded in the shade, with no sound
                // or pop-up. Pixel phones hide the status bar icon of silent notifications unless the user turns
                // off "Hide silent notifications in status bar" in the notification settings.
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.radiators_on_channel_description)
                setShowBadge(false)
            }
        notifications.createNotificationChannel(channel)
        // A channel's importance cannot change once created, so the channels of earlier test builds are removed.
        LEGACY_CHANNEL_IDS.forEach(notifications::deleteNotificationChannel)
    }

    private fun build(status: HeatingStatus) =
        NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flame)
            .setContentTitle(
                context.resources.getQuantityString(
                    R.plurals.radiators_on_notification_title,
                    status.rooms.size,
                    status.rooms.size,
                ),
            ).setContentText(status.rooms.joinToString(", "))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openAppIntent())
            .build()

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            appLaunchIntent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        /**
         * Opens the app, reusing its window when it is already open: CLEAR_TOP with SINGLE_TOP hands the tap to
         * the existing screen instead of starting a second one on top, which would show its own copy of the
         * radiators.
         */
        fun appLaunchIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )

        /** A new id: Android restores a deleted channel's settings when a channel is created again with its id. */
        const val CHANNEL_ID = "radiators_status"

        /** Channels of earlier test builds. */
        private val LEGACY_CHANNEL_IDS = listOf("radiators_on", "radiators_heating")
        const val NOTIFICATION_ID = 1
    }
}
