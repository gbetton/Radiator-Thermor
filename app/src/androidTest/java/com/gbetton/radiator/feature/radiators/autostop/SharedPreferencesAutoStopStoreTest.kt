package com.gbetton.radiator.feature.radiators.autostop

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SharedPreferencesAutoStopStoreTest {
    private val preferences =
        ApplicationProvider
            .getApplicationContext<Context>()
            .getSharedPreferences("test_auto_stops", Context.MODE_PRIVATE)

    @After
    fun tearDown() {
        preferences.edit().clear().commit()
    }

    @Test
    fun endTimesAreKeptPerRadiatorAndDefaultTo23() {
        SharedPreferencesAutoStopStore(preferences).setEndTime("io://g/1#1", LocalTime.of(21, 30))

        // A new store reads what an earlier one saved, as after an app restart.
        val reopened = SharedPreferencesAutoStopStore(preferences)
        assertEquals(LocalTime.of(21, 30), reopened.endTime("io://g/1#1"))
        assertEquals(LocalTime.of(23, 0), reopened.endTime("io://g/2#1"))
    }

    @Test
    fun scheduledStopsAreKeptUntilRemoved() {
        val store = SharedPreferencesAutoStopStore(preferences)
        val at = Instant.parse("2026-12-01T22:00:00Z")
        store.setScheduledStop("io://g/1#1", at)

        assertEquals(mapOf("io://g/1#1" to at), SharedPreferencesAutoStopStore(preferences).scheduledStops())

        store.setScheduledStop("io://g/1#1", null)
        assertNull(store.scheduledStop("io://g/1#1"))
    }

    @Test
    fun failedStopsAreKeptUntilCleared() {
        SharedPreferencesAutoStopStore(preferences).setFailedStop("io://g/1#1", LocalTime.of(23, 0))

        val reopened = SharedPreferencesAutoStopStore(preferences)
        assertEquals(LocalTime.of(23, 0), reopened.failedStop("io://g/1#1"))

        reopened.setFailedStop("io://g/1#1", null)
        assertNull(reopened.failedStop("io://g/1#1"))
    }
}
