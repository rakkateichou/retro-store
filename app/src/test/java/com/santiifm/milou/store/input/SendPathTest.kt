package com.santiifm.milou.store.input

import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Milou r: the line a medium sent down flies along, from where it is on the top screen to the bottom screen's middle. */
class SendPathTest {
    private val mm = 0.14f

    @Before
    fun bottom() = SendPath.bottom(mm)

    @After
    fun level() {
        SendPath.aim(480f, 0f, 960f, 540f, mm)
    }

    @Test
    fun `a medium left of the middle heads right as it drops, one right of it left, one in the middle straight down`() {
        val left = SendPath.aim(100f, 150f, 960f, 540f, mm)
        assertTrue(left > 0f)
        assertEquals("kept for the bottom screen", left, SendPath.slope, 0f)
        assertTrue(SendPath.aim(860f, 150f, 960f, 540f, mm) < 0f)
        assertEquals(0f, SendPath.aim(480f, 150f, 960f, 540f, mm), 1e-6f)
    }

    @Test
    fun `it aims at the inspected medium under the top screen's middle, past the gap between the screens`() {
        val s = SendPath.aim(100f, 150f, 960f, 540f, mm)
        // Down to the inspected middle: the rest of the top screen, the gap, and the bottom screen's 6 + 234 x 1.9 / 2 dp.
        val down = 540f - 150f + (SendPath.GAP_MM + (6f + 234f * 1.9f / 2f) * mm) / mm
        assertEquals(380f / down, s, 1e-4f)
        // A bottom screen of larger dp puts it further down: a flatter line.
        SendPath.bottom(mm * 2f)
        assertTrue(SendPath.aim(100f, 150f, 960f, 540f, mm) < s)
        SendPath.bottom(mm)
    }

    @Test
    fun `at a far side it still mostly drops`() {
        assertEquals(SendPath.MAX_SLOPE, SendPath.aim(-5000f, 530f, 960f, 540f, mm), 0f)
        assertEquals(-SendPath.MAX_SLOPE, SendPath.aim(6000f, 530f, 960f, 540f, mm), 0f)
    }
}
