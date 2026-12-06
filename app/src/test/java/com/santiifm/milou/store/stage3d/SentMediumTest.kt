package com.santiifm.milou.store.stage3d

import com.santiifm.milou.store.stage.PullGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Milou r: a game sent down to the bottom screen ([ObjLook.sent]): on the shelf its case opens where it stands, its
 * medium out in front of it (which [KitObject3d] then drops off the screen), and it closes again once that's back;
 * on the bottom screen only the medium shows, its case far out of sight. And the top screen's pull.
 */
class SentMediumTest {
    private val ms = 1_000_000L
    private val t0 = 10_000 * ms

    private fun rig(f: KitFormat) = CaseRig(f, f.fit(150f, 136f)).also { it.set(ObjLook(ObjState.FOCUS), t0 - 5000 * ms) }
    private fun pose(r: CaseRig, at: Long) = RigPose().also { r.sample(at, it) }

    @Test
    fun `a sent case opens where it stands and its medium comes out in front of it`() {
        val r = rig(KitFormats.PS2)
        val focused = pose(r, t0)
        r.set(ObjLook(ObjState.FOCUS, sent = true), t0)
        val p = pose(r, t0 + 2000 * ms)
        assertEquals("where it stands", focused.tx, p.tx, 1e-3f)
        assertEquals(focused.tz, p.tz, 1e-3f)
        assertEquals(focused.ry, p.ry, 1e-3f)
        assertEquals("open", -150f, p.lid, 1e-3f)
        assertTrue(p.mediumShown && p.interior)
        assertTrue("in front of the case, clear of its walls", p.mz > r.d / 2)

        r.set(ObjLook(ObjState.FOCUS), t0 + 3000 * ms)
        val closed = pose(r, t0 + 5000 * ms)
        assertEquals(0f, closed.lid, 1e-3f)
        assertFalse(closed.mediumShown)
    }

    @Test
    fun `a sent cartridge stays as it is, it drops itself`() {
        val r = rig(KitFormats.NES)
        val focused = pose(r, t0)
        r.set(ObjLook(ObjState.FOCUS, sent = true), t0)
        assertEquals(null, r.lastTiming)
        val p = pose(r, t0 + 2000 * ms)
        assertEquals(focused.ty, p.ty, 1e-3f)
    }

    @Test
    fun `inspected on the bottom screen, the case is far out of sight and the medium where the game stood`() {
        val r = rig(KitFormats.PS2)
        r.set(ObjLook(ObjState.OPEN, inspect = true), t0, instant = true)
        val p = pose(r, t0)
        assertTrue(p.ty >= CaseRig.CASE_GONE)
        // The medium's place undoes the case's: over the object's own centre.
        assertTrue(p.ty + p.my < 0f)
        assertTrue(p.mediumShown)
    }

    @Test
    fun `a pull is a drag mostly down, or a quick flick down`() {
        assertTrue(PullGesture.pulls(10f, 60f))
        assertFalse("too short", PullGesture.pulls(0f, 40f))
        assertFalse("sideways", PullGesture.pulls(70f, 60f))
        assertFalse("up", PullGesture.pulls(0f, -80f))
        assertTrue(PullGesture.flings(2f, 24f, 50f, 900f))
        assertFalse("slow", PullGesture.flings(2f, 24f, 0f, 300f))
        assertFalse("sideways flick", PullGesture.flings(40f, 24f, 1200f, 900f))
    }
}
