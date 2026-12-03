package com.gbetton.radiator.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmberTest {
    private val embers = generateEmbers()

    @Test
    fun `the scene is the same on every launch`() {
        assertEquals(embers, generateEmbers())
    }

    @Test
    fun `every ember is on screen`() {
        assertTrue(embers.isNotEmpty())
        assertTrue(embers.all { it.x in 0f..1f && it.y in 0f..1f })
    }

    @Test
    fun `embers stay mostly in the lower half so content above stays readable`() {
        val lowerHalf = embers.count { it.y > 0.5f }

        assertTrue("only $lowerHalf of ${embers.size} embers in the lower half", lowerHalf > embers.size * 0.7)
    }

    @Test
    fun `top of the screen stays clear`() {
        assertTrue(embers.none { it.y < 0.1f })
    }
}
