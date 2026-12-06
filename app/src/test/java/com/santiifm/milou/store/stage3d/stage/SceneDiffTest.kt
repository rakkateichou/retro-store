package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.World
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneDiffTest {
    private fun press(s: StoreState, b: Button, at: Long) = StoreReducer.reduce(s, StoreInput.Press(b, atMs = at)).state

    /** The fixtures' store with a 20-game PSP shelf, the cursor on its first game. */
    private fun onShelf(): StoreState {
        val shelves = listOf(
            StoreFixtures.shelf(ShelfKind.CONSOLE, "PlayStation Portable", StoreFixtures.PSP, *(1..20).map { "PSP Game $it" }.toTypedArray()),
            StoreFixtures.shelf(ShelfKind.CONSOLE, "Super Nintendo", StoreFixtures.SNES, "Chrono Trigger", "Super Metroid", "EarthBound"),
        )
        val loaded = StoreReducer.reduce(StoreState(), StoreInput.CatalogLoaded(StoreFixtures.featured, shelves, emptyList(), emptyList(), emptyList())).state
        return loaded
    }

    private fun focused(plan: StagePlan): List<String> =
        plan.rows.flatMap { r -> r.objects.filter { it.look.state == ObjState.FOCUS }.map { "${r.key}/${it.key}" } }

    @Test
    fun `a focus change along a shelf rebuilds nothing, it only changes two looks`() {
        val planner = ShelfPlanner()
        var state = onShelf()
        var plan = planner.plan(Scenes.of(state))
        assertEquals(World.STORE, plan.world)
        var still = 0
        for (step in 1..12) {
            state = press(state, Button.RIGHT, 2_000L + step * 400)
            val next = planner.plan(Scenes.of(state))
            val diff = PlanDiff.of(plan, next)
            val before = plan.rows.first { it.active }
            val after = next.rows.first { it.active }
            assertEquals("step $step: the old focus and the new one", 2, diff.looksChanged.size)
            assertEquals(1, focused(next).size)
            if (after.off == before.off) {
                still++
                assertFalse("step $step rebuilt something: $diff", diff.rebuilds)
            } else {
                // The track moved: what comes into view on its right is built, nothing in view goes.
                assertTrue(diff.rowsAdded.isEmpty() && diff.rowsRemoved.isEmpty())
                val edge = before.objects.maxOf { it.x }
                val added = after.objects.filter { PlanDiff.objectKey(after, it) in diff.objectsAdded }
                assertTrue("step $step: $diff", added.all { it.x > edge })
                val removed = before.objects.filter { PlanDiff.objectKey(before, it) in diff.objectsRemoved }
                assertTrue("step $step: $diff", removed.all { it.x + it.w < after.off - 40f })
            }
            plan = next
        }
        // The shelf's props take room on the track too, so it moves a step sooner than it would for games alone.
        assertTrue("most steps don't move the track ($still)", still >= 5)
    }

    @Test
    fun `a focus change to another shelf only builds what the camera brings into view`() {
        val planner = ShelfPlanner()
        var state = onShelf()
        val first = planner.plan(Scenes.of(state))
        state = press(state, Button.DOWN, 5_000)
        val second = planner.plan(Scenes.of(state))
        val diff = PlanDiff.of(first, second)
        assertTrue("$diff", diff.rowsRemoved.isEmpty() && diff.objectsRemoved.isEmpty())
        val addedRows = diff.rowsAdded
        assertTrue("$diff", diff.objectsAdded.all { k -> addedRows.any { k.startsWith("$it/") } })
        assertEquals(2, diff.looksChanged.size)
    }

    @Test
    fun `the next shelf is built before it comes into view`() {
        val planner = ShelfPlanner()
        val plan = planner.plan(Scenes.of(onShelf()))
        // The camera shows the first shelf under the header; the second is below the screen's edge but built.
        assertTrue(plan.rows.any { it.key.contains(StoreFixtures.SNES) && it.objects.isNotEmpty() })
    }

    @Test
    fun `another world is all new, the same plan again changes nothing`() {
        val planner = ShelfPlanner()
        val state = onShelf()
        val plan = planner.plan(Scenes.of(state))
        assertTrue(PlanDiff.of(null, plan).rowsAdded.isNotEmpty())
        val again = PlanDiff.of(plan, planner.plan(Scenes.of(state)))
        assertFalse(again.rebuilds)
        assertTrue(again.looksChanged.isEmpty())
        val library = planner.plan(Scenes.of(press(state, Button.R1, 9_000)))
        assertEquals(World.LIBRARY, library.world)
        assertTrue(PlanDiff.of(plan, library).rowsRemoved.isEmpty())
    }
}
