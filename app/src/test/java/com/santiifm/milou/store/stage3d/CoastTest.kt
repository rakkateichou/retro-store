package com.santiifm.milou.store.stage3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoastTest {
    @Test
    fun `let go while moving, it carries on the same way a little and stops`() {
        val c = Coast()
        c.track(6f, 0f, 16, 1000)
        c.track(6f, 0f, 16, 1016)
        c.release(1030)
        assertEquals(375f, c.vx, 1f)
        var total = 0f
        var frames = 0
        while (true) {
            val d = c.step(1 / 60f) ?: break
            assertTrue("the same way", d[0] > 0f)
            total += d[0]; frames++
        }
        assertEquals("about the velocity times the friction's time", 375f * Coast.TAU, total, 10f)
        assertTrue("stops within a second or two: $frames frames", frames in 10..120)
        assertFalse(c.moving)
    }

    @Test
    fun `a finger that stopped before lifting leaves nothing to carry, and a flick is capped`() {
        val c = Coast()
        c.track(10f, 0f, 16, 1000)
        c.release(1000 + Coast.STALE_MS + 1)
        assertNull(c.step(1 / 60f))

        c.track(100f, 100f, 10, 2000)
        c.release(2005)
        assertEquals(Coast.MAX, kotlin.math.hypot(c.vx, c.vy), 0.5f)
    }
}
