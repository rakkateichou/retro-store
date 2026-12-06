package com.santiifm.milou.store.stage3d.turntable

import android.view.View
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.Orient
import com.santiifm.milou.store.stage3d.kit.BackFacts
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.TurnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A finger on the turntable (plan #22): 0.75° for each dp sideways, shown at once; on release a quarter turn, carried
 * at most 120° further; the store hears of the start and of the turn it settles on; a touch that never moved
 * inspects the game, and while it is inspected a finger turns its medium every way.
 */
class TurntableGestureTest {
    /** What the turntable was asked to show: (game, turn, instant). */
    private class FakeRenderer : TurntableRenderer {
        val shown = mutableListOf<Triple<String, Float, Boolean>>()
        val inspects = mutableListOf<Orient?>()
        override val view: View get() = error("no view on the JVM")
        override fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean, inspect: Orient?) {
            shown += Triple(game.id, turn, instant)
            inspects += inspect
        }
        override fun release() = Unit
    }

    private val renderer = FakeRenderer()

    /** Frames by hand: the inspected medium's coast. */
    private class FakeFrames : com.santiifm.milou.store.stage3d.FrameScheduler {
        var pending: ((Long) -> Unit)? = null
        override fun post(callback: (frameTimeNanos: Long) -> Unit) { pending = callback }
        override fun cancel() { pending = null }
        fun run(at: Long): Boolean { val p = pending ?: return false; pending = null; p(at); return true }
    }

    private val frames = FakeFrames()
    private val driver = TurntableDriver(renderer, frames)
    private val game = TurntableGame("game:psp/locoroco", "LocoRoco", "psp", "LocoRoco (USA)", KitFormats.PSP, BackFacts("LocoRoco"))
    private val last get() = renderer.shown.last()

    @Test
    fun `a drag turns the object 0,75 degrees per dp at once, and the store hears of the start once`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        assertNull(driver.move(104f, 100f, 16)) // within the 6 dp of a tap
        assertEquals(Triple(game.id, 0f, false), last)
        assertEquals(StoreInput.Turn(game.id, 0f, dragging = true), driver.move(140f, 100f, 32))
        assertEquals(Triple(game.id, 30f, true), last)
        assertNull(driver.move(160f, 102f, 48))
        assertEquals(Triple(game.id, 45f, true), last)
        assertTrue(driver.turning)
    }

    @Test
    fun `a slow release settles on the nearest quarter turn, with motion`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(110f, 100f, 400)
        driver.move(180f, 100f, 2_000) // 60°, slowly
        assertEquals(StoreInput.Turn(game.id, 90f), driver.up())
        assertEquals(Triple(game.id, 90f, false), last)
        assertFalse(driver.turning)
    }

    @Test
    fun `a quick release carries on, at most 120 degrees, and still lands on a quarter`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(0f, 100f, 0)
        var x = 0f
        for (t in 1..10) { x += 60f; driver.move(x, 100f, t * 8L) } // 7.5 dp per ms
        // 450° under the finger; the fling would add 7.5 x 180 x 0.75 = 1012°, capped at 120: 570°, nearest 540.
        assertEquals(StoreInput.Turn(game.id, 540f), driver.up())
        driver.down(0f, 100f, 1_000)
        x = 0f
        for (t in 1..4) { x -= 60f; driver.move(x, 100f, 1_000 + t * 8L) }
        // From 540: back 180° under the finger, and 120 more at most: 240, nearest 270.
        assertEquals(StoreInput.Turn(game.id, 270f), driver.up())
    }

    @Test
    fun `a drag starts from the turn the object shows`() {
        driver.update(game, TurnState(180f), reduced = false)
        driver.down(100f, 100f, 0)
        assertEquals(StoreInput.Turn(game.id, 180f, dragging = true), driver.move(160f, 100f, 1_000))
        assertEquals(Triple(game.id, 225f, true), last)
    }

    @Test
    fun `a touch that never moved inspects the game, a slide or a cancelled touch does nothing`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(103f, 102f, 50)
        assertEquals(StoreInput.Inspect(game.id, on = true), driver.up())

        driver.down(100f, 100f, 100)
        driver.move(101f, 130f, 150) // up the screen: no turn and no tap
        assertNull(driver.up())

        driver.down(100f, 100f, 200)
        assertNull(driver.cancel())
        assertNull(driver.up())
    }

    @Test
    fun `inspected, a medium let go while turning coasts on the same way and stops`() {
        driver.update(game, TurnState(), reduced = false)
        driver.update(game, TurnState(inspect = true), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(110f, 100f, 16)
        driver.move(120f, 100f, 32)
        val at = renderer.inspects.last()!!
        assertNull(driver.up(40))
        var t = System.nanoTime()
        var n = 0
        while (frames.run(t)) { t += 16_000_000; n++ }
        assertTrue("it coasted for some frames: $n", n in 3..200)
        val end = renderer.inspects.last()!!
        assertTrue("turned further the same way", end != at && end.y * at.y >= 0f && kotlin.math.abs(end.y) > kotlin.math.abs(at.y))
        driver.down(100f, 100f, 1000)
        assertNull("a touch stops it", frames.pending)
    }

    @Test
    fun `inspected, the right stick turns the medium while held and it coasts on when let go`() {
        driver.update(game, TurnState(), reduced = false)
        driver.stick(1f, 0f)
        assertNull("not inspected: the stick does nothing here", frames.pending)
        driver.stick(0f, 0f)
        driver.update(game, TurnState(inspect = true), reduced = false)
        driver.stick(1f, 0f)
        var t = 1_000_000_000L
        repeat(20) { assertTrue(frames.run(t)); t += 16_000_000 }
        val held = renderer.inspects.last()!!
        assertTrue("turned right about the vertical: $held", held.y > 0.1f)
        driver.stick(0f, 0f)
        var n = 0
        while (frames.run(t)) { t += 16_000_000; n++ }
        assertTrue("it coasted for some frames: $n", n in 3..200)
        assertTrue(kotlin.math.abs(renderer.inspects.last()!!.y) > kotlin.math.abs(held.y))
        driver.stick(1f, 0f)
        driver.update(game, TurnState(), reduced = false)
        assertNull("put back, it stops", frames.pending)
    }

    @Test
    fun `inspected, a finger turns the medium every way and it stays, the store hears only a tap that puts it back`() {
        driver.update(game, TurnState(), reduced = false)
        driver.update(game, TurnState(inspect = true), reduced = false)
        assertEquals(Orient.IDENTITY, renderer.inspects.last())
        assertFalse("the inspection opens with motion", last.third)

        driver.down(100f, 100f, 0)
        assertNull(driver.move(103f, 104f, 16)) // within a tap's 6 dp
        assertEquals(Orient.IDENTITY, renderer.inspects.last())
        assertNull(driver.move(100f, 150f, 32)) // straight down: no slide, it tips
        val tipped = renderer.inspects.last()!!
        assertEquals(Orient.IDENTITY.turned(0f, 50f * TurntableDriver.INSPECT_K), tipped)
        assertTrue("at once", last.third)
        assertTrue(driver.turning)
        assertNull(driver.move(160f, 150f, 48)) // then sideways
        assertEquals(tipped.turned(60f * TurntableDriver.INSPECT_K, 0f), renderer.inspects.last())
        assertNull("lifted after a pause", driver.up(48 + com.santiifm.milou.store.stage3d.Coast.STALE_MS + 1))
        assertFalse(driver.turning)
        assertNull("nothing to carry", frames.pending)

        driver.update(game, TurnState(inspect = true), reduced = false) // the store's next frame
        assertEquals("it stays as the finger left it", tipped.turned(60f * TurntableDriver.INSPECT_K, 0f), renderer.inspects.last())

        driver.down(100f, 100f, 100)
        assertEquals(StoreInput.Inspect(game.id, on = false), driver.up())
        driver.update(game, TurnState(), reduced = false)
        assertNull("put back", renderer.inspects.last())
        driver.update(game, TurnState(inspect = true), reduced = false)
        assertEquals("the next inspection starts facing the viewer", Orient.IDENTITY, renderer.inspects.last())
    }

    @Test
    fun `a cancelled turn settles as on a release`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(200f, 100f, 2_000)
        assertEquals(StoreInput.Turn(game.id, 90f), driver.cancel())
    }

    @Test
    fun `the settled turn stays until the store has it, and the store's own turns win after`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(200f, 100f, 2_000)
        driver.update(game, TurnState(0f, dragging = true), reduced = false) // the store heard of the start
        assertEquals(Triple(game.id, 75f, true), last) // the finger's turn, not the store's 0
        driver.up()
        driver.update(game, TurnState(0f, dragging = true), reduced = false) // a frame before the store has it
        assertEquals(Triple(game.id, 90f, false), last)
        driver.update(game, TurnState(90f), reduced = false)
        assertEquals(90f, driver.turn)
        driver.update(game, TurnState(180f), reduced = false) // Select
        assertEquals(Triple(game.id, 180f, false), last)
    }

    @Test
    fun `another game on the turntable drops the finger's turn`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(200f, 100f, 2_000)
        val other = game.copy(id = "game:psp/patapon", title = "Patapon")
        driver.update(other, TurnState(), reduced = false)
        assertEquals(Triple(other.id, 0f, false), last)
        assertNull(driver.up())
    }
}
