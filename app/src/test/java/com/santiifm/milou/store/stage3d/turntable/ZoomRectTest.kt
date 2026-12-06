package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.state.TurnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the turntable shows (plan #22, dir-d.css `.d-tt.z-side`): x1.9 on a side or its back, at the middle of the
 * bottom screen where the mockup puts a side, wherever its place is; in its place facing front. A finger turning it
 * doesn't change the zoom (the store's turn stays the one the drag started from).
 */
class ZoomRectTest {
    private val screenW = 538f
    private val slotX = 16f
    private val slotY = 16f

    /** The zoomed turntable's rect on the screen: left, top, right, bottom (dp). */
    private fun rect(z: TurntableZoom, x: Float = slotX, y: Float = slotY): FloatArray {
        val a = z.map(0f, 0f); val b = z.map(TurntableZoom.W, TurntableZoom.H)
        return floatArrayOf(x + a[0], y + a[1], x + b[0], y + b[1])
    }

    /** CSS: `translate(tx, ty) scale(s)` about (106, 117) of the mockup's `.d-tt` at (12, 8) on the screen. */
    private fun mockup(s: Float, tx: Float, ty: Float, px: Float, py: Float) =
        floatArrayOf(12f + 106f + (px - 106f) * s + tx, 8f + 117f + (py - 117f) * s + ty)

    @Test
    fun `facing front it stays in its place, and a drag keeps the zoom it started with`() {
        for (d in listOf(0f, 360f, -360f, 720f, 30f, -40f)) assertEquals("$d°", TurntableZoom.NONE, TurntableZoom.of(TurnState(d), slotX, slotY))
        for (d in listOf(0f, 90f, 180f, 270f)) {
            assertEquals("dragging from $d°", TurntableZoom.of(TurnState(d), slotX, slotY), TurntableZoom.of(TurnState(d, dragging = true), slotX, slotY))
        }
        val r = rect(TurntableZoom.NONE)
        assertEquals(listOf(16f, 16f, 228f, 250f), r.toList())
        assertFalse(TurntableZoom.NONE.zoomed)
    }

    @Test
    fun `on a side or its back it comes x1,9 to the middle, every face but the front alike`() {
        for (d in listOf(90f, 270f, -90f, 450f, 100f, 180f, -180f, 540f, 160f)) {
            val z = TurntableZoom.of(TurnState(d), slotX, slotY)
            assertEquals("$d°", 1.9f, z.scale)
            val r = rect(z)
            assertEquals("centred", screenW / 2, (r[0] + r[2]) / 2, 0.01f)
            val m = mockup(1.9f, 151f, 38f, 106f, 197f) // the object's foot on the platter
            val p = z.map(106f, 197f)
            assertEquals(m[0], slotX + p[0], 0.01f)
            assertEquals(m[1], slotY + p[1], 0.01f)
        }
    }

    @Test
    fun `the inspected medium's view may widen to the nearer side of the screen, the same at both, none on a narrow one`() {
        val z = TurntableZoom.of(TurnState(inspect = true), slotX, slotY)
        val m = z.margin(538f, slotX)
        val left = slotX + z.dx - m * z.scale
        val right = slotX + z.dx + (TurntableZoom.W + m) * z.scale
        assertTrue("past the turntable: $m", m > 30f)
        assertTrue("on the screen: $left..$right", left >= -0.01f && right <= 538.01f)
        assertEquals("out to its nearer side", 0f, minOf(left, 538f - right), 0.01f)
        assertEquals(0f, z.margin(300f, slotX), 0f)
    }

    @Test
    fun `a place elsewhere still zooms to the same spot`() {
        val a = rect(TurntableZoom.of(TurnState(180f), 16f, 16f), 16f, 16f)
        val b = rect(TurntableZoom.of(TurnState(180f), 30f, 40f), 30f, 40f)
        for (i in 0..3) assertEquals(a[i], b[i], 0.01f)
    }

    @Test
    fun `quarters round as JavaScript's Math round does`() {
        assertEquals(0, TurntableZoom.quarter(44.9f))
        assertEquals(1, TurntableZoom.quarter(45f))
        assertEquals(0, TurntableZoom.quarter(-45f))
        assertEquals(3, TurntableZoom.quarter(-45.1f))
        assertEquals(2, TurntableZoom.quarter(-180f))
    }
}
