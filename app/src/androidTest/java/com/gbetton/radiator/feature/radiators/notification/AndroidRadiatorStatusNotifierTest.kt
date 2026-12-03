package com.gbetton.radiator.feature.radiators.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.RadiatorOrderStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The status notification appears while a radiator is on and goes away when none is. */
@RunWith(AndroidJUnit4::class)
class AndroidRadiatorStatusNotifierTest {
    @get:Rule
    val notificationPermission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val orderStore = InMemoryOrderStore()
    private val notifier = AndroidRadiatorStatusNotifier(context, orderStore)
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun radiator(
        room: String,
        state: OperatingState,
    ) = Radiator(
        id = room,
        name = "Radiateur",
        measuredTemperature = null,
        operatingState = state,
        setpoint = null,
        room = room,
    )

    private fun statusNotification() =
        manager.activeNotifications.firstOrNull { it.id == AndroidRadiatorStatusNotifier.NOTIFICATION_ID }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MILLIS)
    }

    @After
    fun tearDown() {
        notifier.clear()
    }

    @Test
    fun roomsFollowTheOrderChosenByTheUser() {
        orderStore.saved = listOf("Salon", "Chambre")

        notifier.update(listOf(radiator("Chambre", OperatingState.ON), radiator("Salon", OperatingState.ON)))

        waitUntil { statusText() == "Salon, Chambre" }
        assertEquals("Salon, Chambre", statusText())
    }

    private class InMemoryOrderStore : RadiatorOrderStore {
        var saved: List<String> = emptyList()

        override fun load() = saved

        override fun save(order: List<String>) {
            saved = order
        }
    }

    @Test
    fun notificationFollowsTheRadiatorsThatAreOn() {
        notifier.update(listOf(radiator("Salon", OperatingState.ON), radiator("Chambre", OperatingState.ON)))
        // The system posts, updates and removes notifications asynchronously.
        waitUntil { statusText() == "Chambre, Salon" }
        val shown = checkNotNull(statusNotification())
        assertTrue(shown.isOngoing)
        assertEquals(AndroidRadiatorStatusNotifier.CHANNEL_ID, shown.notification.channelId)
        // A silent notification, which Android shows folded in the shade.
        val channel = checkNotNull(manager.getNotificationChannel(AndroidRadiatorStatusNotifier.CHANNEL_ID))
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertEquals("Chambre, Salon", statusText())

        notifier.update(listOf(radiator("Salon", OperatingState.ON), radiator("Chambre", OperatingState.OFF)))
        waitUntil { statusText() == "Salon" }
        assertEquals("Salon", statusText())

        notifier.update(listOf(radiator("Salon", OperatingState.OFF), radiator("Chambre", OperatingState.OFFLINE)))
        waitUntil { statusNotification() == null }
        assertNull(statusNotification())
    }

    @Test
    fun tappingTheNotificationReusesTheOpenScreen() {
        val intent = AndroidRadiatorStatusNotifier.appLaunchIntent(context)
        val launcher = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))

        assertEquals(launcher.component, intent.component)
        // CLEAR_TOP with SINGLE_TOP hands the tap to an open screen instead of starting a second one.
        val reuse = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(reuse, intent.flags and reuse)
    }

    private fun statusText(): String? =
        statusNotification()
            ?.notification
            ?.extras
            ?.getCharSequence(Notification.EXTRA_TEXT)
            ?.toString()

    private companion object {
        const val TIMEOUT_MILLIS = 3_000L
        const val POLL_MILLIS = 50L
    }
}
