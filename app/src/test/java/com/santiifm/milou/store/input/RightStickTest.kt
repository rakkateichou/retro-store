package com.santiifm.milou.store.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RightStickTest {
    @Test
    fun `the dead zone reads as the middle, the rim as one, and a move tells the page`() {
        assertEquals(0f, RightStick.dead(0.1f), 0f)
        assertEquals(0f, RightStick.dead(-RightStick.DEAD), 0f)
        assertEquals(1f, RightStick.dead(1f), 1e-6f)
        assertEquals(-0.5f, RightStick.dead(-(RightStick.DEAD + (1 - RightStick.DEAD) / 2)), 1e-5f)
        var told = 0
        var also = 0
        val stop = RightStick.listen { told++ }
        val stopAlso = RightStick.listen { also++ }
        RightStick.set(0.9f, 0f)
        assertTrue(RightStick.held)
        RightStick.set(0.05f, 0.1f)
        assertFalse(RightStick.held)
        assertEquals(2, told)
        assertEquals("every listener hears", 2, also)
        stopAlso()
        RightStick.set(0.9f, 0f)
        assertEquals(3, told)
        assertEquals("one that stopped doesn't", 2, also)
        stop()
        RightStick.set(0f, 0f)
    }
}
