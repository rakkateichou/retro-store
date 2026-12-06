package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.LibraryShelf
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.World
import com.santiifm.milou.store.stage3d.CaseRig
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.MediumLift
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.RigPose
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.state.TapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Library's bookcase on the 3D stage: planks of games side by side, bookends and tags, posters where there is room. */
class LibraryBookcaseTest {
    private fun library(vararg sets: Pair<String, Int>) = StoreFixtures.loaded().let { s ->
        val games = sets.flatMap { (console, n) -> (0 until n).map { StoreFixtures.game(console, "$console game $it", owned = true) } }
        s.copy(tab = Tab.LIBRARY, data = s.data.copy(libraryGames = games))
    }

    @Test
    fun `the library plans planks of every console's games, the focused one out facing front, the rest resting as packed`() {
        // As many as fit on one plank with room for the GBA pile's wide box to come out beside it.
        val s = library(StoreFixtures.PSP to 1, StoreFixtures.GBA to 3, StoreFixtures.PSX to 1)
        val scene = Scenes.of(s)
        assertEquals(World.LIBRARY, scene.world)
        val plan = ShelfPlanner().plan(scene)
        val plank = plan.rows.first()
        assertEquals("plank:0", plank.key)
        assertEquals(SceneLayout.LIB_DEPTH, plank.depth, 0f)
        assertEquals("all three consoles on it", 5, plank.objects.size)
        assertEquals(3, plank.ends.size)
        assertEquals(3, plank.tags.size)
        assertEquals(0, plank.focus)
        assertEquals(ObjState.FOCUS, plank.objects[0].look.state)
        assertNotNull(plank.caption)
        val pack = LibraryShelf.of(LibraryShelf.groupsOfScene(scene.rows)).planks.single()
        plank.objects.drop(1).forEachIndexed { k, o ->
            val q = pack.pieces[k + 1]
            assertEquals(if (q.pose == LibraryShelf.Pose.FACE) ObjState.SHELF else ObjState.SPINE, o.look.state)
            assertEquals(q.lean, o.look.lean, 0f)
            assertEquals(q.z, o.z, 0f)
            assertTrue(o.look.dim.not())
        }
        assertTrue(plank.objects.all { it.tap is TapTarget.LibraryItem && it.label == null })
        // Posters and keychains only on the wall and lip the games leave free.
        val free = SceneLayout.PX + pack.length + pack.room
        plank.posters.forEach { assertTrue(it.cx - it.w / 2 >= free) }
        plank.keychains.forEach { assertTrue(it.x >= free) }
        assertTrue("empty bays under the bookcase", plan.rows.any { it.key.startsWith("pad:") && it.depth == SceneLayout.LIB_DEPTH })
    }

    @Test
    fun `a game leaning or lying keeps its roll and lift in its look, and stands up straight when it is the one out`() {
        // A pile: every way of a set of five has one leaning or lying.
        val s = library(StoreFixtures.PSP to 5)
        val plan = ShelfPlanner().plan(Scenes.of(s))
        val rested = plan.rows.first().objects.drop(1)
        assertTrue(rested.any { it.look.lean != 0f })
        val focused = plan.rows.first().objects.first { it.look.state == ObjState.FOCUS }
        assertEquals(0f, focused.look.lean, 0f)
        assertEquals(0f, focused.look.lift, 0f)
    }

    @Test
    fun `the rig glides to a look's lift and lean, and a game lifted off the plank throws no contact shadow there`() {
        val px = 0.7f
        val r = CaseRig(KitFormats.PSP, px)
        val t0 = 1_000_000_000L
        r.set(ObjLook(ObjState.SPINE), t0)
        r.set(ObjLook(ObjState.SPINE, lift = 20f, lean = -90f), t0 + 1_000_000)
        val mid = RigPose().also { r.sample(t0 + 60_000_000, it) }
        assertTrue(mid.lean < 0f && mid.lean > -90f)
        val end = RigPose().also { r.sample(t0 + 2_000_000_000, it) }
        assertEquals(20f, end.lift, 1e-3f)
        assertEquals(-90f, end.lean, 1e-3f)
        val h = r.h
        val d = r.d
        assertEquals(1f, MediumLift.onPlank(0f, 0f, h, d), 0f)
        assertEquals("lying on the plank", 1f, MediumLift.onPlank(d / 2 - h / 2, -90f, h, d), 1e-3f)
        assertEquals("lying on another", 0f, MediumLift.onPlank(d / 2 - h / 2 + d + 0.4f, -90f, h, d), 1e-3f)
    }

    @Test
    fun `a pose's lean turns it clockwise on the screen about its middle, after its own turn, and its lift raises it`() {
        val p = RigPose().apply { lean = 90f; lift = 5f }
        val m = PageLayout.poseMatrix(p)
        val x = m.apply(1f, 0f, 0f)
        assertEquals(0f, x[0], 1e-4f)
        assertEquals("right goes down: clockwise, lifted 5", 4f, x[1], 1e-4f)
    }
}
