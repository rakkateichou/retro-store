package com.santiifm.milou.store.stage3d.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reduced motion keeps the crossfades and drops the 3D motion; screenshot mode shows the final state at once. */
class ReducedMotionTest {
    private val ms = 1_000_000L

    @Test
    fun `the modes`() {
        assertEquals(MotionMode.FULL, MotionMode.of(reduced = false, screenshots = false))
        assertEquals(MotionMode.REDUCED, MotionMode.of(reduced = true, screenshots = false))
        assertEquals(MotionMode.STILL, MotionMode.of(reduced = true, screenshots = true))
        assertEquals(MotionMode.STILL, MotionMode.of(reduced = false, screenshots = true))
    }

    @Test
    fun `a page under reduced motion doesn't fly or step back, its case opens at once, its backdrop crossfades`() {
        val m = MotionMode.REDUCED
        assertEquals(0L, PageMotion.openMs(m))
        assertEquals(0L, PageMotion.closeMs(m))
        assertTrue(PageMotion.rigReduced(m))
        assertFalse(PageMotion.stepBack(m))
        assertEquals(StageTimes.PAGE_BG_MS, PageMotion.backdropInMs(m))
        assertEquals(StageTimes.PAGE_BG_CLOSE_MS, PageMotion.backdropOutMs(m))
        assertEquals(StageTimes.PAGE_FADE_MS, PageMotion.finishMs(m, landing = true))
        // In full motion it flies and lands.
        assertEquals(StageTimes.PAGE_FLY_MS, PageMotion.openMs(MotionMode.FULL))
        assertFalse(PageMotion.rigReduced(MotionMode.FULL))
        assertEquals(StageTimes.PAGE_FINISH_MS, PageMotion.finishMs(MotionMode.FULL, landing = true))
    }

    @Test
    fun `a page in screenshot mode is at its final state at once`() {
        val m = MotionMode.STILL
        assertEquals(0L, PageMotion.openMs(m))
        assertEquals(0L, PageMotion.backdropInMs(m))
        assertEquals(0L, PageMotion.coverMs(m))
        assertEquals(0L, PageMotion.finishMs(m, landing = true))
        val bg = Fade(0f)
        bg.set(1f, 0L, PageMotion.backdropInMs(m))
        assertEquals(1f, bg.value(0L), 0f)
    }

    @Test
    fun `a world switch under reduced motion swaps under the veil without swinging`() {
        val sw = WorldSwitch(MotionMode.REDUCED, 0L, Swing.R, Swing.L)
        assertEquals(0f, sw.inK(0L), 0f)
        assertEquals(0f, sw.outK(100 * ms), 0f)
        assertTrue(sw.veil(100 * ms) > 0.5f)
        assertFalse(sw.incomingShows(100 * ms))
        assertTrue(sw.incomingShows(StageTimes.VEIL_OUT_MS * ms))
        assertTrue(sw.done((StageTimes.VEIL_OUT_MS + StageTimes.VEIL_IN_MS) * ms))
        // Full motion swings.
        val full = WorldSwitch(MotionMode.FULL, 0L, Swing.R, Swing.L)
        assertTrue(full.inK(100 * ms) > 0f)
        assertTrue(full.outK(100 * ms) > 0f)
    }

    @Test
    fun `a world switch in screenshot mode is done at once`() {
        val sw = WorldSwitch(MotionMode.STILL, 0L, Swing.R, Swing.L)
        assertEquals(0f, sw.veil(0L), 0f)
        assertTrue(sw.incomingShows(0L))
        assertTrue(sw.done(0L))
    }

    @Test
    fun `a fade picks up from where it is`() {
        val f = Fade(0f)
        f.set(1f, 0L, 260)
        val mid = f.value(130 * ms)
        f.set(0f, 130 * ms, 300, 120)
        assertEquals(mid, f.value(130 * ms), 1e-5f)
        assertEquals(mid, f.value(240 * ms), 1e-5f)
        assertEquals(0f, f.value((130 + 420) * ms), 0f)
    }
}
