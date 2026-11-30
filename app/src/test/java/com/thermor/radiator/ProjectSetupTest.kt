package com.thermor.radiator

import org.junit.Assert.assertEquals
import org.junit.Test

/** Smoke test proving the local JVM unit test target is wired up. */
class ProjectSetupTest {
    @Test
    fun mainActivityLivesInAppPackage() {
        assertEquals("com.thermor.radiator", MainActivity::class.java.packageName)
    }
}
