package com.thermor.radiator.feature.settings.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a device because it needs real shared preferences. */
@RunWith(AndroidJUnit4::class)
class SharedPreferencesRefreshIntervalStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("test_settings", Context.MODE_PRIVATE)

    @After
    fun tearDown() {
        preferences.edit { clear() }
    }

    @Test
    fun withoutAChoiceTheIntervalIs15Minutes() {
        assertEquals(RefreshInterval.FIFTEEN_MINUTES, SharedPreferencesRefreshIntervalStore(preferences).load())
    }

    @Test
    fun theChosenIntervalIsKeptAcrossRestarts() {
        SharedPreferencesRefreshIntervalStore(preferences).save(RefreshInterval.ONE_HOUR)

        // A new store over the same file stands for the app after a restart.
        assertEquals(RefreshInterval.ONE_HOUR, SharedPreferencesRefreshIntervalStore(preferences).load())
    }
}
