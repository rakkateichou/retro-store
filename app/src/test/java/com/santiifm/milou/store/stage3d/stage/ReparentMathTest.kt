package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.CaseRig
import com.santiifm.milou.store.stage3d.CssStage
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.P2
import com.santiifm.milou.store.stage3d.RigPose
import org.junit.Assert.assertEquals
import org.junit.Test

/** The game leaving its shelf for its page: at the flight's start the page's copy shows exactly where the shelf object does. */
class ReparentMathTest {
    private val room = CssStage(SceneLayout.W, SceneLayout.H)

    private fun poseOf(px: Float, look: ObjLook): Mat4 {
        val rig = CaseRig(KitFormats.PSP, px)
        rig.set(look, 0L, instant = true)
        val p = RigPose()
        rig.sample(0L, p)
        return PageLayout.poseMatrix(p)
    }

    private fun screen(stage: CssStage, m: Mat4, x: Float, y: Float, z: Float): P2 {
        val p = m.apply(x, y, z)
        return stage.cssProject(p[0], -p[1], p[2])
    }

    private fun assertSameOnScreen(shelfPose: Mat4, k: Float, copyPose: Mat4, place: P2, wrapper: Mat4, page: CssStage, half: FloatArray) {
        val copyWorld = PageLayout.placeMatrix(place) * wrapper * copyPose
        for (sx in floatArrayOf(-1f, 1f)) for (sy in floatArrayOf(-1f, 1f)) for (sz in floatArrayOf(-1f, 1f)) {
            val x = sx * half[0]; val y = sy * half[1]; val z = sz * half[2]
            val onShelf = screen(room, shelfPose * Mat4().scale(k, k, k), x, y, z)
            val onPage = screen(page, copyWorld, x, y, z)
            assertEquals("corner ($x, $y, $z): x", onShelf.x, onPage.x, 0.05f)
            assertEquals("corner ($x, $y, $z): y", onShelf.y, onPage.y, 0.05f)
        }
    }

    @Test
    fun `at the start of the flight the copy covers the shelf object exactly, whatever the two cameras`() {
        val shelfPx = 0.76f
        val pagePx = 2.1f
        val k = shelfPx / pagePx
        val focus = ObjLook(state = ObjState.FOCUS, aim = 0.4f)
        // The focused PSP case on the second shelf, the camera glided down, the room's world at rest.
        val root = Mat4().translate(0f, 230f, 0f).translate(36f - 120f + 410f + 30f, -(286f + 166f - 1f - 68f), 20f)
        val shelfPose = root * poseOf(shelfPx, focus)
        val copyPose = poseOf(pagePx, focus)
        val w = KitFormats.PSP.w * pagePx
        val h = KitFormats.PSP.h * pagePx
        val place = PageLayout.place(cart = false, w = w, h = h)
        val page = PageLayout.stage(SceneLayout.W, SceneLayout.H, place)
        val wrapper = PageLayout.fit(room, page, place, shelfPose, k, copyPose)!!
        assertSameOnScreen(shelfPose, k, copyPose, place, wrapper, page, floatArrayOf(w / 2, h / 2, 6f))
        // The flight starts there: no jump.
        val flight = PageFlight()
        flight.snap(wrapper)
        flight.set(Mat4(), 0L, StageTimes.PAGE_FLY_MS)
        assertSameOnScreen(shelfPose, k, copyPose, place, flight.value(0L), page, floatArrayOf(w / 2, h / 2, 6f))
        // And ends on the page, the wrapper gone.
        val end = flight.value(StageTimes.PAGE_FLY_MS * 1_000_000L)
        for (i in 0..15) assertEquals(Mat4().m[i], end.m[i], 1e-5f)
    }

    @Test
    fun `the two cameras differ by a shear only, exact at every depth`() {
        val place = P2(200f, 300f)
        val page = PageLayout.stage(SceneLayout.W, SceneLayout.H, place)
        val s = PageLayout.shear(room, page)
        for (z in floatArrayOf(-200f, -30f, 0f, 40f, 160f)) {
            val p = s.apply(400f, -200f, z)
            val a = room.cssProject(400f, 200f, z)
            val b = page.cssProject(p[0], -p[1], p[2])
            assertEquals(a.x, b.x, 0.01f)
            assertEquals(a.y, b.y, 0.01f)
        }
    }

    @Test
    fun `a case stands where it has room for its lid, a cartridge where the mockup puts it`() {
        assertEquals(P2(214f, 276f), PageLayout.place(cart = true, w = 120f, h = 90f))
        assertEquals(P2(156f, 292f), PageLayout.place(cart = false, w = 120f, h = 200f))
    }
}
