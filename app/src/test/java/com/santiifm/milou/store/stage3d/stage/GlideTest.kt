package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage3d.Glide
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GlideTest {
    private val ms = 1_000_000L

    private fun press(s: StoreState, b: Button, at: Long) = StoreReducer.reduce(s, StoreInput.Press(b, atMs = at)).state

    private fun shelf(): StoreState {
        val shelves = listOf(StoreFixtures.shelf(ShelfKind.CONSOLE, "PlayStation Portable", StoreFixtures.PSP, *(1..30).map { "PSP Game $it" }.toTypedArray()))
        val loaded = StoreReducer.reduce(StoreState(), StoreInput.CatalogLoaded(StoreFixtures.featured, shelves, emptyList(), emptyList(), emptyList())).state
        return press(loaded, Button.DOWN, 1_000)
    }

    @Test
    fun `presses closer than 150 ms glide fast, the focused shelf's track only`() {
        val planner = ShelfPlanner()
        var s = shelf()
        s = press(s, Button.RIGHT, 5_000)
        val slow = planner.plan(Scenes.of(s))
        assertFalse(slow.fast)
        assertEquals(240L, StageGlides.trackMs(slow.rows.first { it.active }.fast))
        s = press(s, Button.RIGHT, 5_000 + Glide.FAST_PRESS_MS - 40)
        val fast = planner.plan(Scenes.of(s))
        assertTrue(fast.fast)
        val row = fast.rows.first { it.active }
        assertTrue(row.fast)
        assertEquals(150L, StageGlides.trackMs(row.fast))
        assertEquals(260L, StageGlides.cameraMs(fast.fast))
        assertTrue("other shelves keep their pace", fast.rows.filter { !it.active }.none { it.fast })
    }

    @Test
    fun `a held D-pad's track trails its target by about one object at most, and catches up`() {
        val planner = ShelfPlanner()
        var s = shelf()
        val g = Glide(0f)
        var now = 0L
        for (i in 1..20) {
            now += 90 * ms // a held D-pad's repeat
            s = press(s, Button.RIGHT, 10_000L + i * 90)
            val row = planner.plan(Scenes.of(s)).rows.first { it.active }
            StageGlides.retarget(g, row.off, now, StageGlides.trackMs(row.fast), StageGlides.trackLag(row.focusW), MotionMode.FULL)
            val lag = StageGlides.trackLag(row.focusW)
            assertTrue("press $i: lag ${abs(g.value(now) - row.off)} <= $lag", abs(g.value(now) - row.off) <= lag + 0.01f)
            assertEquals(row.focusW!! + SceneLayout.GAP + 24f, lag, 0.01f)
        }
        val target = g.target
        assertEquals("at rest 150 ms after the last press", target, g.value(now + 150 * ms), 0.01f)
        assertFalse(g.running(now + 150 * ms))
    }

    @Test
    fun `without motion the glides jump`() {
        val g = Glide(0f)
        StageGlides.retarget(g, 300f, 0L, 240L, 0f, MotionMode.REDUCED)
        assertEquals(300f, g.value(0L), 0f)
        assertFalse(g.running(0L))
        StageGlides.retarget(g, 600f, 0L, 240L, 0f, MotionMode.STILL)
        assertEquals(600f, g.value(0L), 0f)
        StageGlides.retarget(g, 900f, 0L, 240L, 0f, MotionMode.FULL)
        assertTrue(g.running(1L))
        assertEquals(600f, g.value(0L), 0.01f)
    }

    @Test
    fun `the camera trails a held D-pad by at most 1_6 bays`() {
        val g = Glide(0f)
        var now = 0L
        for (row in 1..6) {
            now += 80 * ms
            StageGlides.retarget(g, SceneLayout.storeCamY(row), now, StageGlides.cameraMs(true), StageGlides.CAMERA_LAG, MotionMode.FULL, StageGlides.CAMERA_EASE)
            assertTrue(abs(g.value(now) - SceneLayout.storeCamY(row)) <= SceneLayout.BAY * 1.6f + 0.01f)
        }
    }

    @Test
    fun `one step between shelves glides all the way from where the camera was, with no jump`() {
        val g = Glide(SceneLayout.storeCamY(1))
        StageGlides.retarget(g, SceneLayout.storeCamY(2), 0L, StageGlides.cameraMs(false), StageGlides.CAMERA_LAG, MotionMode.FULL, StageGlides.CAMERA_EASE)
        assertEquals("starts where it was", SceneLayout.storeCamY(1), g.value(0L), 0.01f)
        // A gentle start: after one frame it has gone a small part of the bay, not most of it.
        assertTrue(g.value(16 * ms) - SceneLayout.storeCamY(1) < SceneLayout.BAY * 0.05f)
        assertEquals(SceneLayout.storeCamY(2), g.value(StageGlides.cameraMs(false) * ms), 0.01f)
    }
}
