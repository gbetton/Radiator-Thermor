package com.thermor.radiator

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Checks how the installed app identifies itself to the user. */
@RunWith(AndroidJUnit4::class)
class AppIdentityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun applicationLabelIsRadiateur() {
        val label = context.applicationInfo.loadLabel(context.packageManager)
        assertEquals("Radiateur", label.toString())
    }
}
