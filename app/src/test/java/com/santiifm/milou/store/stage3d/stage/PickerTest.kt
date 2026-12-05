package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.CssStage
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.V3
import com.santiifm.milou.store.state.TapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickerTest {
    private val stage = CssStage(833f, 468f)

    /** Where a world point shows on screen (CSS dp). */
    private fun screen(m: Mat4, x: Float = 0f, y: Float = 0f, z: Float = 0f): Pair<Float, Float> {
        val p = m.apply(x, y, z)
        val s = stage.cssProject(p[0], -p[1], p[2])
        return s.x to s.y
    }

    private val a = TapTarget.ShelfItem("shelf", "a")
    private val b = TapTarget.ShelfItem("shelf", "b")

    @Test
    fun `a tap on an object hits it, a tap beside it misses`() {
        // A focused case: stood at (300, 250) on the stage, lifted 30 dp toward the viewer, turned 14 degrees.
        val world = Mat4().translate(300f, -250f, 30f).rotateX(4f).rotateY(14f)
        val box = PickBox(a, world, V3(40f, 68f, 6f))
        val (x, y) = screen(world)
        assertEquals(a, Picker.pick(stage, x, y, listOf(box)))
        val (ex, ey) = screen(world, 38f, 60f, 6f)
        assertEquals("near its corner", a, Picker.pick(stage, ex, ey, listOf(box)))
        assertNull("beside it", Picker.pick(stage, x + 70f, y, listOf(box)))
        assertNull("over it", Picker.pick(stage, x, y - 110f, listOf(box)))
    }

    @Test
    fun `the box is where the object is drawn now, mid-glide`() {
        // The same object, its track half-way through a glide 120 dp to the left: the box moved with it.
        val before = Mat4().translate(500f, -250f, 0f)
        val now = Mat4().translate(380f, -250f, 0f)
        val boxes = listOf(PickBox(a, now, V3(40f, 68f, 6f)))
        val (x, y) = screen(now)
        assertEquals(a, Picker.pick(stage, x, y, boxes))
        val (ox, oy) = screen(before)
        assertNull("where it was before the glide", Picker.pick(stage, ox, oy, boxes))
    }

    @Test
    fun `the nearest of two overlapping objects wins`() {
        // b stands in front of a (the focused object comes forward over its neighbour).
        val back = PickBox(a, Mat4().translate(400f, -250f, 0f), V3(50f, 68f, 6f))
        val front = PickBox(b, Mat4().translate(430f, -245f, 40f), V3(50f, 68f, 6f))
        val (x, y) = screen(Mat4().translate(415f, -248f, 40f))
        assertEquals(b, Picker.pick(stage, x, y, listOf(back, front)))
        assertEquals(b, Picker.pick(stage, x, y, listOf(front, back)))
    }

    @Test
    fun `a box turned edge-on is hit on its spine only`() {
        // A spine-out case (turned 90 degrees): 6 dp deep on screen, 136 tall.
        val world = Mat4().translate(400f, -250f, 0f).rotateY(90f)
        val boxes = listOf(PickBox(a, world, V3(48f, 68f, 3f)))
        val (x, y) = screen(world)
        assertEquals(a, Picker.pick(stage, x, y, boxes))
        assertNull("where its front would be", Picker.pick(stage, x + 30f, y, boxes))
    }

    @Test
    fun `the inverse undoes a transform`() {
        val m = Mat4().translate(12f, -40f, 7f).rotateY(33f).rotateX(-12f).scale(1.7f, 1.7f, 1.7f)
        val p = m.apply(3f, 5f, -2f)
        val back = m.inverted()!!.apply(p[0], p[1], p[2])
        assertEquals(3f, back[0], 1e-3f)
        assertEquals(5f, back[1], 1e-3f)
        assertEquals(-2f, back[2], 1e-3f)
    }
}
