package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.stage3d.CssStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [RestingPlatter]: the platter drawn in its place while the turntable zooms is where the 3D one shows at rest. */
class RestingPlatterTest {
    @Test
    fun `its faces are where the turntable's view draws the 3D platter at rest`() {
        // Turntable3d's stage: RES times the turntable, shown 1/RES at rest.
        val res = TurntableRenderer.RES
        val stage = CssStage(TurntableZoom.W * res, TurntableZoom.H * res, Turntable3d.PERSPECTIVE * res, 0.5f, Turntable3d.ORIGIN_Y)
        val n = 8
        val top = RestingPlatter.top(n)
        for (i in 0 until n) {
            val a = 2 * Math.PI * i / n
            val p = stage.cssProject(
                (Turntable3d.CX + Turntable3d.PLATTER_R * Math.cos(a).toFloat()) * res,
                Turntable3d.LINE * res,
                Turntable3d.PLATTER_R * Math.sin(a).toFloat() * res,
            )
            assertEquals(p.x / res, top[2 * i], 0.01f)
            assertEquals(p.y / res, top[2 * i + 1], 0.01f)
        }
        // Its sides at the turntable's middle span the platter's width; the near rim lies lower than the far one.
        assertEquals(Turntable3d.CX + Turntable3d.PLATTER_R, top[0], 0.01f)
        assertEquals(Turntable3d.CX - Turntable3d.PLATTER_R, top[n], 0.01f)
        assertTrue(top[5] > top[13]) // 90°, toward the viewer, and 270°
        // The bottom face is the platter's thickness lower: its near rim shows below the top's, as the edge.
        assertTrue(RestingPlatter.bottom(n)[5] > top[5])
    }
}
