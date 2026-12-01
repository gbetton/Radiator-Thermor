package com.thermor.radiator.feature.settings.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshIntervalTest {
    @Test
    fun `the default interval is 15 minutes`() {
        assertEquals(15L, RefreshInterval.DEFAULT.minutes)
    }

    @Test
    fun `the offered intervals are 15 minutes, 30 minutes and 1 hour`() {
        assertEquals(listOf(15L, 30L, 60L), RefreshInterval.entries.map { it.minutes })
    }

    @Test
    fun `minutes map back to their interval`() {
        RefreshInterval.entries.forEach { assertEquals(it, RefreshInterval.fromMinutes(it.minutes)) }
    }

    @Test
    fun `unknown minutes fall back to the default interval`() {
        assertEquals(RefreshInterval.DEFAULT, RefreshInterval.fromMinutes(45))
    }
}
