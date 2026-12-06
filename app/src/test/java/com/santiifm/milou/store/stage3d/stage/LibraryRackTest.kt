package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.SceneLayout.RACK_GAP
import com.santiifm.milou.store.stage.SceneLayout.RACK_ROOM
import com.santiifm.milou.store.stage.SceneRow
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.stage.StageScene
import com.santiifm.milou.store.stage.World
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.TapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Library as racks: spines side by side, the focused game pulled out facing front with room on either side. */
class LibraryRackTest {
    private val w = listOf(100f, 100f, 100f, 100f)
    private val d = listOf(12f, 12f, 12f, 12f)

    @Test
    fun `spines stand side by side, a gap apart`() {
        val r = RackLayout.of(w, d, focus = -1)
        val c = r.slots.map { it.centre }
        assertEquals(listOf(6f, 22f, 38f, 54f), c)
        assertTrue(r.slots.all { it.shift == 0f })
        assertEquals(60f, r.length, 1e-4f)
    }

    @Test
    fun `the focused game comes out with room on both sides, the ones after it moved over`() {
        val r = RackLayout.of(w, d, focus = 1)
        val (a, f, b) = Triple(r.slots[0], r.slots[1], r.slots[2])
        assertEquals(0f, a.shift, 0f)
        assertEquals(f.shift * 2, b.shift, 1e-4f)
        assertEquals("clear on the left", RACK_ROOM, f.left - a.right, 1e-3f)
        assertEquals("clear on the right", RACK_ROOM, b.left - f.right, 1e-3f)
        assertEquals(100f, f.right - f.left, 1e-3f)
        assertEquals(r.slots[3].right, r.length, 1e-4f)
        assertTrue(RACK_GAP > 0f)
    }

    @Test
    fun `the track keeps a short rack at the start and a long one's focus in the middle`() {
        assertEquals(0f, RackLayout.scroll(RackLayout.of(w, d, 3), 3, 50f), 0f)
        val many = List(200) { 100f }
        val depths = List(200) { 12f }
        val r = RackLayout.of(many, depths, 100)
        val off = RackLayout.scroll(r, 100, 0f)
        val f = r.slots[100]
        assertEquals(SceneLayout.VIEW / 2, (f.left + f.right) / 2 - off, 1e-3f)
        assertEquals(r.length - SceneLayout.VIEW, RackLayout.scroll(r.copy(), 199, 0f).coerceAtMost(r.length - SceneLayout.VIEW), 1e-3f)
    }

    @Test
    fun `the library tab plans racks of spines, the focused game facing front, taps open it, no labels`() {
        val s = StoreFixtures.loaded()
        val rows = s.data.shelves.filter { it.items.size >= 2 }.take(2)
        assertEquals(2, rows.size)
        val scene = StageScene(World.LIBRARY, "library", rows = rows.map { r ->
            SceneRow(r.key, r.title, r.items.map { Scenes.obj(s.data, it) }, 0, SizeMode.RACK, labels = true)
        }, row = 0)
        val plan = ShelfPlanner().plan(scene)
        val first = plan.rows.first()
        assertTrue(first.rack)
        assertTrue(first.objects.all { it.label == null })
        assertEquals(ObjState.FOCUS, first.objects[first.focus].look.state)
        assertTrue(first.objects.filterIndexed { i, _ -> i != first.focus }.all { it.look.state == ObjState.SPINE })
        assertTrue(first.objects.all { it.tap is TapTarget.LibraryItem })
        assertTrue(first.rackLength > 0f)
        plan.rows.drop(1).forEach { r -> assertTrue("other racks: all spines", r.objects.all { it.look.state == ObjState.SPINE }) }
    }
}
