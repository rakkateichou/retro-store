package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.CaseRig
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.RigPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B half-way through a page's opening (or A half-way through its closing) turns the game round without a jump. */
class OpenCloseInterruptTest {
    private val ms = 1_000_000L
    private val shelf = Mat4().translate(-180f, 90f, -40f).rotateY(20f).scale(0.4f, 0.4f, 0.4f)

    private fun assertSame(a: Mat4, b: Mat4, what: String) {
        for (i in 0..15) assertEquals("$what [$i]", a.m[i], b.m[i], 1e-4f)
    }

    @Test
    fun `B during the flight to the page flies home from where the game is`() {
        val f = PageFlight()
        f.snap(shelf)
        f.set(Mat4(), 0L, StageTimes.PAGE_FLY_MS)
        val mid = 200 * ms
        val before = f.value(mid)
        f.set(shelf, mid, StageTimes.PAGE_BACK_MS, StageTimes.PAGE_BACK_DELAY_MS, PageFlight.CLOSE)
        assertSame(before, f.value(mid), "at the press")
        assertSame(before, f.value(mid + 90 * ms), "while the lid starts to close")
        assertTrue(f.running(mid + 300 * ms))
        val end = mid + (StageTimes.PAGE_BACK_DELAY_MS + StageTimes.PAGE_BACK_MS) * ms
        assertSame(shelf, f.value(end), "home")
        assertFalse(f.running(end))
    }

    @Test
    fun `the flight home lands where the shelf object is at the end, not where it was at the press`() {
        // The room steps forward again while the game flies home: the shelf object's place moves meanwhile.
        val f = PageFlight()
        f.snap(Mat4())
        val stepped = Mat4().translate(0f, -20f, -120f).times(shelf)
        f.set(stepped, 0L, StageTimes.PAGE_BACK_MS, StageTimes.PAGE_BACK_DELAY_MS, PageFlight.CLOSE)
        val before = f.value(50 * ms)
        f.retarget(shelf)
        assertSame(before, f.value(50 * ms), "a retarget during the delay doesn't jump")
        val end = (StageTimes.PAGE_BACK_DELAY_MS + StageTimes.PAGE_BACK_MS) * ms
        assertSame(shelf, f.value(end), "landed on the shelf object's place now")
        assertFalse(f.running(end))
    }

    @Test
    fun `A during the flight home flies back to the page from where the game is`() {
        val f = PageFlight()
        f.snap(Mat4())
        f.set(shelf, 0L, StageTimes.PAGE_BACK_MS, StageTimes.PAGE_BACK_DELAY_MS, PageFlight.CLOSE)
        val mid = 300 * ms
        val before = f.value(mid)
        f.set(Mat4(), mid, StageTimes.PAGE_FLY_MS)
        assertSame(before, f.value(mid), "at the press")
        assertSame(Mat4(), f.value(mid + StageTimes.PAGE_FLY_MS * ms), "on the page")
    }

    @Test
    fun `the case's lid turns back from where it is, at once`() {
        val rig = CaseRig(KitFormats.PSP, 2.1f)
        rig.set(ObjLook(state = ObjState.FOCUS), 0L, instant = true)
        rig.set(ObjLook(state = ObjState.OPEN), 0L)
        val mid = 260 * ms
        val p = RigPose()
        rig.sample(mid, p)
        val lid = p.lid
        val ry = p.ry
        assertTrue("half open: $lid", lid < -5f && lid > -150f)
        rig.set(ObjLook(state = ObjState.FOCUS), mid)
        rig.sample(mid, p)
        assertEquals(lid, p.lid, 0.01f)
        assertEquals(ry, p.ry, 0.01f)
        rig.sample(mid + 40 * ms, p)
        assertTrue("closing at once, not after the close's delays: ${p.lid}", p.lid > lid)
    }
}
