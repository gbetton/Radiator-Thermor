package com.gbetton.radiator.feature.radiators.data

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
class SharedPreferencesRadiatorOrderStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("test_radiators", Context.MODE_PRIVATE)

    @After
    fun tearDown() {
        preferences.edit { clear() }
    }

    @Test
    fun withoutAChoiceThereIsNoSavedOrder() {
        assertEquals(emptyList<String>(), SharedPreferencesRadiatorOrderStore(preferences).load())
    }

    @Test
    fun theChosenOrderIsKeptAcrossRestarts() {
        SharedPreferencesRadiatorOrderStore(preferences).save(listOf("io://g/2#1", "io://g/1#1"))

        // A new store over the same file stands for the app after a restart.
        assertEquals(listOf("io://g/2#1", "io://g/1#1"), SharedPreferencesRadiatorOrderStore(preferences).load())
    }

    @Test
    fun anUnreadableOrderFallsBackToTheDefaultOrder() {
        preferences.edit { putString("order", "not json") }

        assertEquals(emptyList<String>(), SharedPreferencesRadiatorOrderStore(preferences).load())
    }
}
