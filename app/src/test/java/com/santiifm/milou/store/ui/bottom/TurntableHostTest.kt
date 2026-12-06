package com.santiifm.milou.store.ui.bottom

import android.content.Context
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.Orient
import com.santiifm.milou.store.stage3d.turntable.TurntableGame
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.TurnState
import com.santiifm.milou.store.state.Turntable
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The details panel's turntable (plan #22) on the Thor's 538 x 468 dp bottom screen, with a renderer that records what
 * it is asked (Filament never loads in JVM tests).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w538dp-h468dp-land")
class TurntableHostTest {
    @get:Rule
    val rule = createComposeRule()

    private class Fake(context: Context) : TurntableRenderer {
        override val view = View(context)
        val shown = mutableListOf<Pair<String, Float>>()
        val inspects = mutableListOf<Orient?>()
        var released = false
        override fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean, inspect: Orient?) {
            shown += game.id to turn
            inspects += inspect
        }
        override fun release() { released = true }
    }

    private val made = mutableListOf<Fake>()
    private var broken = false
    private val factory = TurntableRenderer.Factory { c ->
        if (broken) throw UnsatisfiedLinkError("no Filament here")
        Fake(c).also { made += it }
    }
    private val sent = mutableListOf<StoreInput>()
    private var state by mutableStateOf(StoreState())

    private fun show(start: StoreState) {
        state = start
        rule.setContent {
            RetroStoreTheme {
                CompositionLocalProvider(LocalTurntable provides factory) {
                    StoreBottomScreen(state) { input ->
                        sent += input
                        state = StoreReducer.reduce(state, input).state
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(b: Button) {
        state = StoreReducer.reduce(state, StoreInput.Press(b, atMs = 10_000)).state
        rule.waitForIdle()
    }

    private fun boundsDp() = rule.onNodeWithTag("bottom:turntable-3d").fetchSemanticsNode().boundsInRoot.let { r ->
        val d = rule.density.density
        floatArrayOf(r.left / d, r.top / d, r.right / d, r.bottom / d)
    }

    @Test
    fun `the game under the cursor stands on the 3D turntable, in its place`() {
        show(StoreFixtures.loaded())
        rule.onNodeWithTag("bottom:turntable").assertIsDisplayed()
        val id = Turntable.item(state)!!.id
        assertEquals(id to 0f, made.single().shown.last())
        val b = boundsDp()
        assertEquals(TURNTABLE_X, b[0], 0.5f)
        assertEquals(TURNTABLE_Y, b[1], 0.5f)
        assertEquals(TurntableZoom.W, b[2] - b[0], 0.5f)
        assertEquals(TurntableZoom.H, b[3] - b[1], 0.5f)
    }

    @Test
    fun `Select turns it, and on a side or its back it comes larger to the middle of the screen`() {
        show(StoreFixtures.loaded())
        val id = Turntable.item(state)!!.id
        press(Button.SELECT)
        assertEquals(id to 90f, made.single().shown.last())
        var b = boundsDp()
        assertEquals(TurntableZoom.W * TurntableZoom.SIDE, b[2] - b[0], 0.5f)
        assertEquals(538f / 2, (b[0] + b[2]) / 2, 0.5f)
        press(Button.SELECT)
        assertEquals(id to 180f, made.single().shown.last())
        b = boundsDp()
        assertEquals("the back as large as a side: no zoom between quarters", TurntableZoom.W * TurntableZoom.SIDE, b[2] - b[0], 0.5f)
        assertEquals(538f / 2, (b[0] + b[2]) / 2, 0.5f)
        press(Button.SELECT); press(Button.SELECT)
        b = boundsDp()
        assertEquals("facing front again, back in its place", TURNTABLE_X, b[0], 0.5f)
    }

    @Test
    fun `a drag turns it and settles on a quarter, which the store keeps`() {
        show(StoreFixtures.loaded())
        val id = Turntable.item(state)!!.id
        rule.onNodeWithTag("bottom:turntable-3d").performTouchInput {
            down(Offset(60f, 150f))
            for (i in 1..8) moveBy(Offset(12f, 0f), delayMillis = 40)
            up()
        }
        rule.waitForIdle()
        val turns = sent.filterIsInstance<StoreInput.Turn>()
        assertEquals(StoreInput.Turn(id, 0f, dragging = true), turns.first())
        val settled = turns.last()
        assertEquals(false, settled.dragging)
        assertEquals(0f, settled.degrees % 90f)
        assertTrue("turned: $settled", settled.degrees >= 90f)
        assertEquals(TurnState(settled.degrees), state.turn)
        val fake = made.single()
        assertTrue("the object followed the finger: ${fake.shown}", fake.shown.any { it.second > 0f && it.second % 90f != 0f })
        assertEquals(id to settled.degrees, fake.shown.last())
    }

    @Test
    fun `a tap inspects the game larger in the middle, a drag then turns its medium, and a tap puts it back`() {
        show(StoreFixtures.loaded())
        val item = Turntable.item(state)!!
        val node = rule.onNodeWithTag("bottom:turntable-3d")
        node.performTouchInput { down(Offset(100f, 150f)); up() }
        rule.waitForIdle()
        assertEquals(listOf<StoreInput>(StoreInput.Inspect(item.id, on = true)), sent.toList())
        assertEquals(TurnState(inspect = true), state.turn)
        assertNull("no game page", state.top)
        val fake = made.single()
        assertEquals(Orient.IDENTITY, fake.inspects.last())
        var b = boundsDp()
        assertEquals(TurntableZoom.W * TurntableZoom.SIDE, b[2] - b[0], 0.5f)
        assertEquals(538f / 2, (b[0] + b[2]) / 2, 0.5f)
        assertEquals("all of it on the screen, the medium's top too", TurntableZoom.INSPECT_TOP, b[1], 0.5f)
        assertTrue(b[3] <= 468f)

        node.performTouchInput {
            down(Offset(300f, 300f))
            for (i in 1..6) moveBy(Offset(10f, 8f), delayMillis = 30)
            up()
        }
        rule.waitForIdle()
        assertEquals("the store hears nothing of the medium's turn", 1, sent.size)
        assertFalse("turned by the finger", fake.inspects.last()!!.identity)

        node.performTouchInput { down(Offset(300f, 300f)); up() }
        rule.waitForIdle()
        assertEquals(StoreInput.Inspect(item.id, on = false), sent.last())
        assertEquals(TurnState(), state.turn)
        assertNull(fake.inspects.last())
        b = boundsDp()
        assertEquals("back in its place", TURNTABLE_X, b[0], 0.5f)
    }

    @Test
    fun `B puts an inspected game back instead of leaving the store`() {
        show(StoreFixtures.loaded())
        rule.onNodeWithTag("bottom:turntable-3d").performTouchInput { down(Offset(100f, 150f)); up() }
        rule.waitForIdle()
        val r = StoreReducer.reduce(state, StoreInput.Press(Button.B, atMs = 10_000))
        assertEquals(TurnState(), r.state.turn)
        assertTrue(r.effects.isEmpty())
    }

    @Test
    fun `a game's page takes the turntable away and gives its renderer back`() {
        show(StoreFixtures.loaded())
        press(Button.A)
        rule.onAllNodesWithTag("bottom:turntable-3d").assertCountEquals(0)
        assertTrue(made.single().released)
        press(Button.B)
        rule.onNodeWithTag("bottom:turntable-3d").assertIsDisplayed()
        assertEquals(2, made.size)
    }

    @Test
    fun `a console's page stands the game under the cursor on the turntable, which Select turns and zooms`() {
        val games = listOf("Chrono Trigger", "EarthBound").map { StoreFixtures.game(StoreFixtures.SNES, it) }
        val page = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES)))
        show(StoreReducer.reduce(page, StoreInput.ConsoleLoaded(StoreFixtures.SNES, 0, games, complete = true)).state)
        rule.onNodeWithTag("bottom:console").assertIsDisplayed()
        val id = Turntable.item(state)!!.id
        assertEquals(StoreItem.OfGame(games[0]).id, id)
        assertEquals(id to 0f, made.single().shown.last())
        var b = boundsDp()
        assertEquals("in the details' place", TURNTABLE_X, b[0], 0.5f)
        assertEquals(TURNTABLE_Y, b[1], 0.5f)
        assertEquals(TurntableZoom.W, b[2] - b[0], 0.5f)

        press(Button.SELECT)
        assertEquals(id to 90f, made.single().shown.last())
        b = boundsDp()
        assertEquals(TurntableZoom.W * TurntableZoom.SIDE, b[2] - b[0], 0.5f)
        assertEquals(538f / 2, (b[0] + b[2]) / 2, 0.5f)
    }

    @Test
    fun `without 3D the box art stands in its place`() {
        broken = true
        show(StoreFixtures.loaded())
        rule.onNodeWithTag("bottom:turntable").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:turntable-3d").assertCountEquals(0)
    }
}
