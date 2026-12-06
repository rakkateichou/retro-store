package com.santiifm.milou.store.input

import com.santiifm.milou.store.stage3d.P2
import com.santiifm.milou.store.stage3d.stage.PageLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandUpTest {
    @Test
    fun `a hand-up is taken once, for its own game, while it is fresh`() {
        HandUp.handUp("a", -12f, 20f, 1_000)
        assertNull("another game's", HandUp.take("b", 1_100))
        assertNull("taken (or dropped) once", HandUp.take("a", 1_100))
        HandUp.handUp("a", -12f, 20f, 1_000)
        assertNull("stale", HandUp.take("a", 1_000 + HandUp.FRESH_MS + 1))
        HandUp.handUp("a", -12f, 20f, 1_000)
        assertEquals(-12f, HandUp.take("a", 1_200)!!.mmX)
    }

    @Test
    fun `millimetres per dp from the display's pixels per inch`() {
        // The Thor's top screen: 1920 px over about 133 mm at 2.3 px per dp.
        assertEquals(0.1594f, HandUp.mmPerDp(366.6f, 2.3f), 0.002f)
        assertEquals("a display that doesn't say: 160 dpi per dp", 25.4f / 160f, HandUp.mmPerDp(0f, 2f), 1e-4f)
    }

    @Test
    fun `the top screen's game starts just under its bottom edge, above where the tile left the bottom screen`() {
        val mmPerDp = 0.16f
        val place = P2(300f, 250f)
        val w = 160f
        val h = 230f
        // A tile 10 mm left of the bottom screen's middle, 12 mm wide.
        val m = PageLayout.handUpStart(-10f, 12f, mmPerDp, w, h, place, 833f, 468f)
        val k = 12f / mmPerDp / w
        assertEquals(k, m.m[0], 1e-4f)
        // The copy's middle is at place + translation (world y up = -CSS y).
        val x = place.x + m.m[12]
        val y = place.y - m.m[13]
        assertEquals(833f / 2 - 10f / mmPerDp, x, 0.01f)
        assertTrue("below the edge: its top under it", y - h * k / 2 > 468f)
    }
}
