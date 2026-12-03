package com.gbetton.radiator.feature.radiators.autostop

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalTime

/** The Android parts of automatic stops: the alarm of each radiator, and the failure notification. */
@RunWith(AndroidJUnit4::class)
class AutoStopAndroidTest {
    @get:Rule
    val notificationPermission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val radiator = "io://0000-0000-0000/1#1"

    private fun pendingAlarm(radiatorId: String): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AutoStopReceiver::class.java)
                .setAction(AutoStopReceiver.ACTION_STOP)
                .setData(AutoStopReceiver.radiatorUri(radiatorId)),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )

    @Test
    fun eachRadiatorHasItsOwnAlarmUntilCancelled() {
        val scheduler = AlarmManagerAutoStopScheduler(context)
        // Far in the future, so the alarm cannot go off during the test.
        scheduler.schedule(radiator, Instant.now().plusSeconds(86_400))

        assertNotNull(pendingAlarm(radiator))
        assertNull(pendingAlarm("io://0000-0000-0000/2#1"))

        scheduler.cancel(radiator)
        assertNull(pendingAlarm(radiator))
    }

    @Test
    fun aFailedStopIsNotifiedWithTheRoomAndTheEndTime() {
        val manager = context.getSystemService(NotificationManager::class.java)
        AndroidAutoStopReporter(context, onStopped = {}).failed(radiator, "Chambre", LocalTime.of(23, 0))

        val deadline = System.currentTimeMillis() + 3_000
        var shown = manager.activeNotifications.firstOrNull { it.tag == radiator }
        while (shown == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
            shown = manager.activeNotifications.firstOrNull { it.tag == radiator }
        }
        val extras = checkNotNull(shown).notification.extras
        assertEquals("Chambre toujours allumé", extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("L’arrêt de 23:00 a échoué.", extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        manager.cancel(radiator, shown.id)
    }
}
