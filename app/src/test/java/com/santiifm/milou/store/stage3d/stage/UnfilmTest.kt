package com.santiifm.milou.store.stage3d.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class UnfilmTest {
    @Test
    fun `the inverse undoes Filament's Filmic curve`() {
        for (i in 0..100) {
            val y = i / 100f
            assertEquals("y $y", y, Unfilm.filmic(Unfilm.inverse(y)), 1e-4f)
        }
        assertEquals(7.24f, Unfilm.GAIN, 0.01f)
    }

    @Test
    fun `a flat print shows on screen in the colours it was drawn in`() {
        // Stored through the LUT, sampled from an SRGB8 texture, times GAIN, tone mapped, sRGB encoded: as drawn.
        for (v in 0..255) {
            val shown = Unfilm.shown(Unfilm.LUT[v])
            assertTrue("$v shows as $shown", abs(shown - v) <= 3)
        }
        // Drawn as they are, with no gain: the text's white greys and the room's darks sink.
        fun raw(v: Int) = (Unfilm.linearToSrgb(Unfilm.filmic(Unfilm.srgbToLinear(v / 255f))) * 255f).toInt()
        assertTrue(raw(0xF4) < 0xF4 - 10)
        assertTrue(raw(0x1A) < 0x1A - 10)
    }

    @Test
    fun `a plain colour's factor shows as the colour`() {
        val f = Unfilm.factor(0xFFFFFFFF.toInt())
        assertEquals(1f, Unfilm.filmic(f[0]), 1e-3f)
        assertEquals(1f, f[3], 0f)
    }
}
