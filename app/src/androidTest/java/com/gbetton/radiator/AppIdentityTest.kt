package com.gbetton.radiator

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun applicationIdDoesNotUseTheThermorBrand() {
        assertEquals("com.gbetton.radiator", context.packageName)
    }

    @Test
    fun launcherIconIsTheAdaptiveIcon() {
        // Devices configured for round icons report roundIcon as the application icon.
        val launcherIcons = setOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)
        assertTrue(context.applicationInfo.icon in launcherIcons)
        val icon = context.packageManager.getApplicationIcon(context.packageName)
        assertTrue(icon is AdaptiveIconDrawable)
    }

    @Test
    fun appTargetsAndroid17() {
        assertEquals(TARGET_SDK, context.applicationInfo.targetSdkVersion)
    }

    private companion object {
        /** Android 17. */
        const val TARGET_SDK = 37
    }
}
