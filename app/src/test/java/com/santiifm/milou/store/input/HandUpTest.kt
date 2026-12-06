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
    fun `the top screen's game starts just under its bottom edge, on the line from where it crossed it to its place`() {
        val mmPerDp = 0.16f
        val place = P2(300f, 250f)
        val w = 160f
        val h = 230f
        // Its line crossed the top screen's bottom edge 10 mm left of the middle; the tile was 12 mm wide.
        val m = PageLayout.handUpStart(-10f, 12f, mmPerDp, w, h, place, 833f, 468f)
        val k = 12f / mmPerDp / w
        assertEquals(k, m.m[0], 1e-4f)
        // The copy's middle is at place + translation (world y up = -CSS y).
        val x = place.x + m.m[12]
        val y = place.y - m.m[13]
        assertTrue("below the edge: its top under it", y - h * k / 2 > 468f)
        // On its way to its place (a straight line: the flight eases the translation) it crosses the edge where its
        // line did.
        val atEdge = x + (place.x - x) * (y - 468f) / (y - place.y)
        assertEquals(833f / 2 - 10f / mmPerDp, atEdge, 0.01f)
    }

    @Test
    fun `a picked tile's line runs to where the open page's game stands, across the hinge`() {
        try {
            HandUp.reset()
            assertEquals("no page has said where: straight up", HandUp.Line(0f, -16f), HandUp.aim(-16f, 40f))
            // The page's game 37 mm left of the top screen's middle and 35 mm above its bottom edge; a tile 16 mm left of
            // the bottom screen's middle, 40 mm down it.
            HandUp.target(-37f, 35f)
            val line = HandUp.aim(-16f, 40f)
            assertTrue("up and to the left: ${line.slope}", line.slope < -0.1f)
            // Up 40 mm to the bottom screen's top edge and the hinge's 28 mm, it meets the top screen; on up 35 mm, the game.
            assertEquals(-16f + line.slope * (40f + SendPath.GAP_MM), line.edgeMm, 1e-4f)
            assertEquals(-37f, line.edgeMm + line.slope * 35f, 1e-3f)
            // A game far to the side: the line is at its steepest, the tile still mostly rises.
            HandUp.target(400f, 35f)
            assertEquals(HandUp.MAX_SLOPE, HandUp.aim(-16f, 40f).slope, 1e-6f)
        } finally {
            HandUp.reset()
        }
    }
}
