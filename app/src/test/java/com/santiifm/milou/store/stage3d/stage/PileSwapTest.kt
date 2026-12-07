package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.LibraryShelf
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage3d.CaseRig
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.RigPose
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Library: from one game of a pile to another of it, the one out lies back down before the next comes out. */
class PileSwapTest {
    private var t = 10_000L
    private val ms = 1_000_000L

    private fun press(s: StoreState, b: Button) = StoreReducer.reduce(s, StoreInput.Press(b, atMs = t.also { t += 400 })).state

    private fun plank(s: StoreState): PlacedRow = ShelfPlanner().plan(Scenes.of(s)).rows.first { it.focus >= 0 }

    private fun PileSwap.looks(row: PlacedRow, now: Long, motion: Boolean) =
        looks(row, now, motion) { _, _ -> error("an ordinary selection should animate its return") }

    /** A shelf with the cursor on the first game of a pile of at least [size] games. */
    private fun onPile(console: String = GC, size: Int = 2): StoreState {
        for (n in 2..8) {
            val games = (0 until n).map { StoreFixtures.game(console, "game $it", owned = true) }
            var s = StoreFixtures.loaded().let { it.copy(tab = Tab.LIBRARY, data = it.data.copy(libraryGames = games)) }
            val row = plank(s)
            if (row.objects.groupBy { it.pile }.none { (p, os) -> p >= 0 && os.size >= size }) continue
            repeat(n) {
                val r = plank(s)
                if (r.objects[r.focus].pile >= 0) return s
                s = press(s, Button.RIGHT)
            }
        }
        error("no pile")
    }

    @Test
    fun `from one game of a pile to the next, the one out lies back down on the pile first and the next comes out after`() {
        var s = onPile()
        val a = plank(s)
        val pile = a.objects[a.focus].pile
        s = press(s, Button.RIGHT)
        val b = plank(s)
        assertEquals("the next game of the same pile", pile, b.objects[b.focus].pile)
        assertNotEquals(a.focus, b.focus)

        val gate = PileSwap()
        assertEquals(a.objects.map { it.look }, gate.looks(a, 0L, motion = true))
        val t1 = 5_000 * ms
        val waiting = gate.looks(b, t1, motion = true)
        val back = b.objects.indexOfFirst { it.key == a.objects[a.focus].key }
        val stack = b.objects.indices.filter { b.objects[it].pile == pile && it != back }
        assertEquals(ObjState.SPINE, waiting[back].state)
        assertEquals("the one out lies down again", -90f, waiting[back].lean, 0f)
        stack.forEach { i ->
            assertEquals("keep the game at its level", a.objects[i].look.lift, waiting[i].lift, 0f)
            assertEquals(-90f, waiting[i].lean, 0f)
            assertEquals(if (i == b.focus) ObjState.SPINE_FOCUS else ObjState.SPINE, waiting[i].state)
            val o = b.objects[i]
            assertTrue("on top of ${o.key}", waiting[back].lift - waiting[i].lift >= o.d + LibraryShelf.PILE_GAP - 0.01f)
        }
        b.objects.indices.filter { b.objects[it].pile != pile }.forEach { i ->
            assertEquals("the rest of the plank as it will be", b.objects[i].look, waiting[i])
        }
        assertTrue(gate.waiting)
        val incoming = CaseRig(KitFormats.GC, b.objects[b.focus].px)
        incoming.set(a.objects[b.focus].look, 0L)
        incoming.set(waiting[b.focus], t1)
        val firstFrame = RigPose().also { incoming.sample(t1 + 16 * ms, it) }
        assertEquals(1f, firstFrame.ringSpine, 0f)
        assertTrue("already pulling out", firstFrame.tz > 0f)
        assertEquals("slides beneath the next case", a.objects[b.focus].look.lift, firstFrame.lift - firstFrame.ty, 0f)
        assertNull(gate.due(t1 + PileSwap.WAIT_MS * ms / 2))
        assertEquals("a re-plan meanwhile keeps the wait", waiting, gate.looks(b, t1 + 10 * ms, motion = true))
        assertSame(b, gate.due(t1 + PileSwap.WAIT_MS * ms))
        assertFalse(gate.waiting)
        assertNull("once", gate.due(t1 + PileSwap.WAIT_MS * ms))
        assertEquals(ObjState.FOCUS, b.objects[b.focus].look.state)
    }

    @Test
    fun `quick presses move the pickup to each spine and the latest selection keeps the original deadline`() {
        val s = onPile(StoreFixtures.PSX, size = 3)
        val a = plank(s)
        val next = press(s, Button.RIGHT)
        val b = plank(next)
        val c = plank(press(next, Button.RIGHT))
        val gate = PileSwap()
        gate.looks(a, 0, true)
        assertEquals(ObjState.SPINE_FOCUS, gate.looks(b, ms, true)[b.focus].state)
        val redirected = gate.looks(c, 40 * ms, true)
        assertEquals(ObjState.SPINE, redirected[b.focus].state)
        assertEquals(ObjState.SPINE_FOCUS, redirected[c.focus].state)
        // A data update can arrive at the deadline before the next animation frame.
        assertEquals(c.objects.map { it.look }, gate.looks(c, ms + PileSwap.WAIT_MS * ms, true))
        assertFalse(gate.waiting)
    }

    @Test
    fun `rapid presses start each pickup immediately with the selected case clear of the rest`() {
        var s = onPile()
        val gate = PileSwap()
        gate.looks(plank(s), 0L, motion = true)
        var now = s.lastMoveAt
        for (key in listOf(Button.RIGHT, Button.LEFT, Button.RIGHT, Button.LEFT)) {
            now += 60
            s = StoreReducer.reduce(s, StoreInput.Press(key, atMs = now)).state
            val row = plank(s)
            assertTrue(row.fast)
            val placed = mutableMapOf<String, ObjLook>()
            val looks = gate.looks(row, now * ms, motion = true) { o, pose -> placed[o.key] = pose }
            val selected = row.objects[row.focus]
            assertFalse(gate.waiting)
            assertEquals(ObjState.FOCUS, looks[row.focus].state)
            val top = placed.getValue(selected.key)
            assertEquals(-90f, top.lean, 0f)
            row.objects.filter { it.pile == selected.pile && it.key != selected.key }.forEach { o ->
                assertTrue(top.lift - placed.getValue(o.key).lift >= o.d + LibraryShelf.PILE_GAP - 0.01f)
            }
        }
        assertNull(gate.due(now * ms))
    }

    @Test
    fun `reversing during pickup cancels the stale selection`() {
        val s = onPile()
        val a = plank(s)
        val b = plank(press(s, Button.RIGHT))
        val gate = PileSwap()
        gate.looks(a, 0, true)
        gate.looks(b, ms, true)
        assertEquals(a.objects.map { it.look }, gate.looks(a, 45 * ms, true))
        assertNull(gate.due(400 * ms))
    }

    @Test
    fun `anywhere else, and with the stage kept still, the game comes out at once`() {
        var s = onPile()
        val a = plank(s)
        s = press(s, Button.LEFT)
        val before = plank(s)
        val gate = PileSwap()
        gate.looks(before, 0L, motion = true)
        assertEquals("into the pile from outside it", a.objects.map { it.look }, gate.looks(a, ms, motion = true))
        assertFalse(gate.waiting)
        s = press(press(s, Button.RIGHT), Button.RIGHT)
        val b = plank(s)
        assertNotNull(b.objects[b.focus].rest)
        val still = PileSwap()
        still.looks(a, 0L, motion = false)
        assertEquals(b.objects.map { it.look }, still.looks(b, ms, motion = false))
        assertFalse(still.waiting)
    }

    private companion object {
        const val GC = "nintendo_gamecube"
    }
}
