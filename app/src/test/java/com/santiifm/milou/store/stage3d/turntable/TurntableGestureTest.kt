package com.santiifm.milou.store.stage3d.turntable

import android.view.View
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.kit.BackFacts
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.state.TurnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A finger on the turntable (plan #22): 0.75° for each dp sideways, shown at once; on release a quarter turn, carried
 * at most 120° further; the store hears of the start and of the turn it settles on; a touch that never moved opens
 * the game.
 */
class TurntableGestureTest {
    /** What the turntable was asked to show: (game, turn, instant). */
    private class FakeRenderer : TurntableRenderer {
        val shown = mutableListOf<Triple<String, Float, Boolean>>()
        override val view: View get() = error("no view on the JVM")
        override fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean) {
            shown += Triple(game.id, turn, instant)
        }
        override fun release() = Unit
    }

    private val renderer = FakeRenderer()
    private val driver = TurntableDriver(renderer)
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
    fun `a touch that never moved opens the game, a slide or a cancelled touch does nothing`() {
        driver.update(game, TurnState(), reduced = false)
        driver.down(100f, 100f, 0)
        driver.move(103f, 102f, 50)
        assertEquals(StoreInput.Tap(TapTarget.OpenGame(game.id)), driver.up())

        driver.down(100f, 100f, 100)
        driver.move(101f, 130f, 150) // up the screen: no turn and no tap
        assertNull(driver.up())

        driver.down(100f, 100f, 200)
        assertNull(driver.cancel())
        assertNull(driver.up())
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
