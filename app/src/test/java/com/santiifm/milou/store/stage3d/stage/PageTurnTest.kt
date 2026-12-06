package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.Orient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

class PageTurnTest {
    private val ms = 1_000_000L

    /** How far [o] is turned, in degrees. */
    private fun deg(o: Orient): Float = Math.toDegrees(2.0 * atan2(sqrt(o.x * o.x + o.y * o.y + o.z * o.z).toDouble(), abs(o.w).toDouble())).toFloat()

    /** Frames every 16 ms from [from] for [durMs]: the time after the last. */
    private fun PageTurn.run(from: Long, durMs: Long, sx: Float = 0f, sy: Float = 0f, motion: Boolean = true): Long {
        var t = from
        while (t < from + durMs * ms) { frame(t, sx, sy, motion); t += 16 * ms }
        return t
    }

    @Test
    fun `an opened game turns by itself at once and at its full speed, about its vertical`() {
        val p = PageTurn()
        p.open(0L, spin = true)
        assertTrue("it wants frames", p.frame(0L, 0f, 0f, true))
        val t = p.run(0L, 1_000)
        assertEquals("its first second at full speed, no wait or ease-in", PageTurn.SPIN_DEG_S, deg(p.orient), 1.5f)
        assertEquals("about the vertical only", 0f, p.orient.x, 1e-4f)
        val before = deg(p.orient)
        p.run(t, 1_000)
        assertEquals(PageTurn.SPIN_DEG_S, deg(p.orient) - before, 1.5f)
    }

    @Test
    fun `a finger takes the game and it doesn't turn by itself again on that page`() {
        val p = PageTurn()
        p.open(0L, spin = true)
        var t = p.run(0L, 3_000)
        p.down(100f, 100f, 3_000)
        val held = p.orient
        t = p.run(t, 500)
        assertEquals("held still under the finger", held, p.orient)
        p.up(3_500, motion = true)
        t = p.run(t, 3_000)
        assertEquals(held, p.orient)
        assertFalse(p.spinning)
        assertFalse("no frames once still", p.frame(t, 0f, 0f, true))
    }

    @Test
    fun `the right stick takes it too`() {
        val p = PageTurn()
        p.open(0L, spin = true)
        var t = p.run(0L, 200, sx = 1f)
        assertFalse(p.spinning)
        t = p.run(t, 3_000)
        val still = p.orient
        p.run(t, 3_000)
        assertEquals(still, p.orient)
    }

    @Test
    fun `a finger turns it every way past a tap, and a tap doesn't`() {
        val p = PageTurn()
        p.open(0L, spin = false)
        p.down(100f, 100f, 0)
        assertFalse(p.move(103f, 102f, 10))
        assertTrue(p.orient.identity)
        assertTrue(p.move(150f, 100f, 40))
        assertTrue(p.turning)
        assertEquals(50f * PageTurn.FINGER_K, deg(p.orient), 0.5f)
        val across = p.orient
        assertTrue(p.move(150f, 150f, 80))
        assertTrue("up and down turn it about the horizontal", abs(p.orient.x) > 0.1f)
        assertTrue(across != p.orient)
    }

    @Test
    fun `let go while moving it coasts on, without motion it stops where it is`() {
        for (motion in listOf(true, false)) {
            val p = PageTurn()
            p.open(0L, spin = motion)
            p.down(100f, 100f, 0)
            var x = 100f
            for (i in 1..6) { x += 20f; p.move(x, 100f, i * 16L) }
            p.up(6 * 16L, motion)
            val let = deg(p.orient)
            p.run(100 * ms, 1_000, motion = motion)
            if (motion) assertTrue("coasts: ${deg(p.orient)} vs $let", deg(p.orient) > let + 5f)
            else assertEquals(let, deg(p.orient), 1e-3f)
            assertFalse(p.spinning)
        }
    }

    @Test
    fun `without motion it never turns by itself`() {
        val p = PageTurn()
        p.open(0L, spin = false)
        val t = p.run(0L, 5_000, motion = false)
        assertTrue(p.orient.identity)
        assertFalse(p.frame(t, 0f, 0f, false))
    }

    @Test
    fun `a new page starts unturned`() {
        val p = PageTurn()
        p.open(0L, spin = true)
        p.run(0L, 4_000)
        p.open(5_000 * ms, spin = true)
        assertTrue(p.orient.identity)
        assertTrue(p.spinning)
    }
}
