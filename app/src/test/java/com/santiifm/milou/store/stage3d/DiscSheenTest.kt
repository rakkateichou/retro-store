package com.santiifm.milou.store.stage3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DiscSheenTest {
    @Test
    fun `facing the viewer the bands rest, turned or tipped they sweep, whatever the disc's scale`() {
        assertEquals(0f, DiscSheen.angle(0f, 0f, 1f), 0f)
        assertEquals(0f, DiscSheen.angle(0f, 0f, 0f), 0f)
        val turned = DiscSheen.angle(0.5f, 0f, 0.866f)
        assertEquals(DiscSheen.PER_X / 2, turned, 0.1f)
        assertEquals("a scaled disc's normal", turned, DiscSheen.angle(1.9f, 0f, 3.29f), 0.5f)
        assertNotEquals(DiscSheen.angle(0f, 0.3f, 0.95f), DiscSheen.angle(0f, -0.3f, 0.95f), 1f)
    }
}
