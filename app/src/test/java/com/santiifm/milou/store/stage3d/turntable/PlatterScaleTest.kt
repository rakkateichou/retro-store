package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.stage3d.StageSet
import org.junit.Assert.assertEquals
import org.junit.Test

/** The platter keeps the size it shows at in place while the zoomed turntable shows an inspected medium. */
class PlatterScaleTest {
    @Test
    fun `inspected, the platter shrinks as much as the turntable zooms, otherwise it is as it was`() {
        assertEquals(1f, TurntableZoom.platterScale(inspect = true) * TurntableZoom.SIDE, 1e-6f)
        assertEquals(1f, TurntableZoom.platterScale(inspect = false), 0f)
    }

    @Test
    fun `the platter scales about its middle, its rim with it`() {
        val cx = 106f; val line = 197f; val t = 5f; val r = 90f
        for (k in listOf(1f, 1f / TurntableZoom.SIDE)) {
            val at = StageSet.platterAt(cx, line, t, k)
            val middle = at.apply(0f, 0f, 0f)
            assertEquals(cx, middle[0], 1e-3f)
            assertEquals(-line - t / 2, middle[1], 1e-3f)
            // The disc lies in its own x-y plane, turned flat: its rim's point on x goes out r * k from the middle.
            val rim = at.apply(r, 0f, 0f)
            assertEquals(cx + r * k, rim[0], 1e-3f)
            assertEquals(-line - t / 2, rim[1], 1e-3f)
        }
    }
}
