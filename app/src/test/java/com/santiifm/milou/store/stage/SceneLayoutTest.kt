package com.santiifm.milou.store.stage

import com.santiifm.milou.store.stage.SceneLayout.HEADER_H
import com.santiifm.milou.store.stage.SceneLayout.LINE
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.OBJ_H
import com.santiifm.milou.store.stage.SceneLayout.TUP
import com.santiifm.milou.store.stage.SceneLayout.VIEW
import com.santiifm.milou.store.state.StoreFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneLayoutTest {
    /** A mixed shelf: PSP cases, SNES cartridges and PS1 jewel cases, 30 of them. */
    private val slots = SceneLayout.track(
        (0 until 30).map { i ->
            val console = listOf(StoreFixtures.PSP, StoreFixtures.SNES, StoreFixtures.PSX)[i % 3]
            SceneLayout.size(console, SizeMode.MIX)
        },
    )

    private fun assertInView(c: Int, off: Float) {
        val s = slots[c]
        // The mockup's look-ahead: 56 dp of the neighbour in view.
        val before = if (c > 0) 56f else 0f
        val after = if (c < slots.size - 1) 56f else 0f
        assertTrue("item $c starts in view (x ${s.x}, offset $off)", s.x - off >= before - 0.01f)
        assertTrue("item $c ends in view (x ${s.x + s.w}, offset $off)", s.x + s.w - off <= VIEW - after + 0.01f)
    }

    @Test
    fun `the focused item stays in view with the next one peeking, stepping right then back left`() {
        var off = 0f
        for (c in slots.indices) {
            off = SceneLayout.scrollTo(slots, c, off)
            assertInView(c, off)
        }
        for (c in slots.indices.reversed()) {
            off = SceneLayout.scrollTo(slots, c, off)
            assertInView(c, off)
        }
        assertEquals("back at the start, the track is home", 0f, off, 0.01f)
    }

    @Test
    fun `the focused item stays in view after a jump (a tap, a reload)`() {
        for (from in listOf(0, 7, 29)) {
            for (to in slots.indices) {
                val start = SceneLayout.scrollTo(slots, from, 0f)
                assertInView(to, SceneLayout.scrollTo(slots, to, start))
            }
        }
    }

    @Test
    fun `the track moves only when it has to`() {
        val off = SceneLayout.scrollTo(slots, 1, 0f)
        assertEquals("the second item is in view from the start: no scroll", 0f, off, 0.01f)
    }

    @Test
    fun `the camera keeps the focused shelf, its lifted object and its caption on screen under the header`() {
        for (row in 0 until 12) {
            val cam = SceneLayout.storeCamY(row)
            val top = SceneLayout.storeRowTop(row)
            val titleY = top - TUP - cam
            val objectTop = top + LINE - OBJ_H - TUP - cam
            val captionBottom = top + LINE + LIP + 6 + 36 - cam
            assertTrue("row $row: the title is under the header ($titleY)", titleY >= HEADER_H)
            assertTrue("row $row: the lifted object is under the title", objectTop > titleY)
            assertTrue("row $row: the caption is on screen ($captionBottom)", captionBottom <= SceneLayout.H)
        }
        assertEquals("the first shelf: the camera at the top", 0f, SceneLayout.storeCamY(0), 0f)
    }

    @Test
    fun `a glide retargeted mid-way never trails its target by more than its lag`() {
        assertEquals(400f, SceneLayout.lagged(100f, 500f, 100f), 0f)
        assertEquals(480f, SceneLayout.lagged(480f, 500f, 100f), 0f)
        assertEquals(600f, SceneLayout.lagged(900f, 500f, 100f), 0f)
    }

    @Test
    fun `the 3D grids are dir-d js syncGrid's, bays from G_TOP every G_P, cells every CELL_P, the camera on the focused row`() {
        // dir-d.js: top = G_TOP + r * G_P (58, 214); x = k * CELL_P + (CELL_W - w) / 2 (130, 112); the camera puts the focused row where the first one is, as the Store tab does.
        assertEquals(58f, SceneLayout.gridBayTop(0), 0f)
        assertEquals(58f + 3 * 214f, SceneLayout.gridBayTop(3), 0f)
        assertEquals(0f + (112f - 80f) / 2, SceneLayout.cellX(0, 80f), 0f)
        assertEquals(5 * 130f + (112f - 64f) / 2, SceneLayout.cellX(5, 64f), 0f)
        assertEquals(-SceneLayout.GRID_DROP, SceneLayout.gridCamY3d(0), 0f)
        assertEquals(214f - SceneLayout.GRID_DROP, SceneLayout.gridCamY3d(1), 0f)
        assertEquals(3 * 214f - SceneLayout.GRID_DROP, SceneLayout.gridCamY3d(3), 0f)
        assertEquals(0f, SceneLayout.tilesCamY(0), 0f)
        assertEquals("the second row of cubbies at the top too", 114f, SceneLayout.tilesCamY(1), 0f)
    }
}
