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
import com.santiifm.milou.store.stage3d.turntable.TurntableGame
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.state.TurnState
import com.santiifm.milou.store.state.Turntable
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertEquals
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
        var released = false
        override fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean) {
            shown += game.id to turn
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
        assertEquals(TurntableZoom.W * TurntableZoom.BACK, b[2] - b[0], 0.5f)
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
    fun `a tap on it opens the game`() {
        show(StoreFixtures.loaded())
        val item = Turntable.item(state)!!
        rule.onNodeWithTag("bottom:turntable-3d").performTouchInput { down(Offset(100f, 150f)); up() }
        rule.waitForIdle()
        assertEquals(listOf<StoreInput>(StoreInput.Tap(TapTarget.OpenGame(item.id))), sent.filter { it !is StoreInput.Turn })
        assertEquals(item.id, (state.top as Page.GamePage).item.id)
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
