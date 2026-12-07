package com.santiifm.milou.store.ui.bottom

import org.robolectric.RuntimeEnvironment
import org.junit.Before
import coil3.serviceLoaderEnabled
import coil3.SingletonImageLoader
import coil3.ImageLoader
import android.content.Context
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeDown
import com.santiifm.milou.store.input.SendPath
import com.santiifm.milou.store.input.RightStick
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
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
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The details panel's left side (plan #22; Milou r: the game's media, and the medium sent down to be inspected) on
 * the Thor's 538 x 468 dp bottom screen, with a renderer that records what it is asked (Filament never loads in JVM
 * tests).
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
        var margin = 0f
        override fun margin(dp: Float) { margin = dp }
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
    private val sent = CopyOnWriteArrayList<StoreInput>()
    private var state by mutableStateOf(StoreState())

    @Before
    fun noImages() {
        // No image loads (no network fetcher): every picture fails at once, wherever the tests run (CI's DNS fails at
        // once, a stalled one never: either way, not in the middle of a test).
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(RuntimeEnvironment.getApplication()).serviceLoaderEnabled(false).build())
    }

    private fun show(start: StoreState) {
        state = start
        rule.setContent {
            RetroStoreTheme {
                CompositionLocalProvider(LocalTurntable provides factory) {
                    StoreBottomScreen(state) { input ->
                        sent += input
                        // Pictures are kept: a failed one would take its tile away.
                        if (input !is MediaInput.ImageFailed) state = StoreReducer.reduce(state, input).state
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    // Each press a second after the last: a single press, not the cursor running.
    private var pressedAt = 10_000L

    private fun press(b: Button, repeat: Boolean = false) {
        pressedAt += if (repeat) 50 else 1_000
        state = StoreReducer.reduce(state, StoreInput.Press(b, repeat, atMs = pressedAt)).state
        rule.waitForIdle()
    }

    private fun boundsDp() = rule.onNodeWithTag("bottom:turntable-3d").fetchSemanticsNode().boundsInRoot.let { r ->
        val d = rule.density.density
        floatArrayOf(r.left / d, r.top / d, r.right / d, r.bottom / d)
    }

    /**
     * The inspected medium's view: in the middle, larger, all of it on the screen, and as wide as the screen, so a
     * medium turned every way isn't cut off at its sides (an NES cart's corners were): the turntable in its middle as
     * large as before, the renderer told of the room beside it.
     */
    private fun assertInspected() {
        val b = boundsDp()
        assertEquals("as wide as the screen", 538f, b[2] - b[0], 0.5f)
        assertEquals(538f / 2, (b[0] + b[2]) / 2, 0.5f)
        assertEquals("all of it on the screen, the medium's top too", TurntableZoom.INSPECT_TOP, b[1], 0.5f)
        assertTrue(b[3] <= 468f)
        val room = (538f - TurntableZoom.W * TurntableZoom.SIDE) / 2
        assertEquals(room / TurntableZoom.SIDE, made.last().margin, 0.05f)
    }

    /** The medium's flight down (its wait for the top screen's to leave is a delay, which idling doesn't run). */
    private fun land(cart: Boolean = false) {
        rule.mainClock.advanceTimeBy(SendFlight.arriveMs(cart) + SendFlight.IN_MS + 100L)
        rule.waitForIdle()
    }

    private fun assertAbove() = assertTrue("above the screen: ${boundsDp().toList()}", boundsDp()[3] <= 0f)

    @Test
    fun `the game's media stand where the turntable stood, and no medium is drawn until one comes down`() {
        show(StoreFixtures.loaded())
        rule.onNodeWithTag("bottom:media").assertIsDisplayed()
        val b = rule.onNodeWithTag("bottom:media").fetchSemanticsNode().boundsInRoot
        assertEquals(TURNTABLE_X, b.left / rule.density.density, 0.5f)
        assertEquals(TurntableZoom.W, b.width / rule.density.density, 0.5f)
        assertEquals("from the screen's top edge", 0f, b.top / rule.density.density, 0.5f)
        assertEquals("down to the screen's bottom edge", 468f, b.bottom / rule.density.density, 0.5f)
        assertTrue("nothing built while the cursor moves", made.single().shown.isEmpty())
        press(Button.RIGHT)
        assertTrue(made.single().shown.isEmpty())
        assertAbove()
    }

    @Test
    fun `while the cursor runs along a shelf the bottom keeps its game until the cursor rests, a single press shows at once`() {
        show(StoreFixtures.loaded())
        fun title() = StoreReducer.current(state)!!.parts.title
        fun shows(title: String) = rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        press(Button.RIGHT)
        val second = title()
        assertTrue(shows(second))
        // A held D-pad: its repeats pass games the bottom doesn't lay out.
        press(Button.RIGHT, repeat = true)
        press(Button.LEFT, repeat = true)
        press(Button.RIGHT, repeat = true)
        val ranTo = title()
        assertTrue(ranTo != second)
        assertTrue("held on the game the cursor ran from", shows(second) && !shows(ranTo))
        rule.mainClock.advanceTimeBy(BottomView.STEADY_MS + 50)
        rule.waitForIdle()
        assertTrue("the game it rests on", shows(ranTo) && !shows(second))
    }

    @Test
    fun `the medium comes in along its line from where it was on the top screen, and lands in the middle`() {
        // Sent from the top screen's left: its line runs down and to the right.
        val slope = SendPath.aim(0f, 200f, 960f, 540f, 0.14f)
        try {
            assertTrue(slope > 0.2f)
            show(StoreFixtures.loaded())
            rule.mainClock.autoAdvance = false
            press(Button.SELECT)
            rule.mainClock.advanceTimeByFrame()
            rule.mainClock.advanceTimeBy(SendFlight.arriveMs(cart = false) + SendFlight.IN_MS / 4L)
            val b = boundsDp()
            val above = TurntableZoom.INSPECT_TOP - b[1]
            assertTrue("on its way: ${b.toList()}", above > 20f)
            assertEquals("left of the middle, on the line", 538f / 2 - above * slope, (b[0] + b[2]) / 2, 1f)
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertInspected()
        } finally {
            SendPath.aim(480f, 0f, 960f, 540f, 0.14f)
        }
    }

    @Test
    fun `pulling the media column down from its top sends the game's medium down, a short pull doesn't`() {
        show(StoreFixtures.loaded())
        val id = StoreReducer.current(state)!!.id
        rule.onNodeWithTag("bottom:media").performTouchInput { swipeDown(startY = top + 10f, endY = top + 90f, durationMillis = 400) }
        rule.waitForIdle()
        assertFalse("a short pull springs back", state.turn.inspect)
        rule.onNodeWithTag("bottom:media").performTouchInput { swipeDown(startY = top + 10f, endY = top + 420f, durationMillis = 400) }
        rule.waitForIdle()
        assertTrue(StoreInput.Inspect(id, on = true) in sent)
        assertTrue(state.turn.inspect)
    }

    @Test
    fun `Select sends the medium down from above, larger in the middle, and back up`() {
        show(StoreFixtures.loaded())
        val id = Turntable.item(state)!!.id
        rule.mainClock.autoAdvance = false
        press(Button.SELECT)
        rule.mainClock.advanceTimeByFrame()
        assertEquals(id, made.single().shown.last().first)
        assertEquals(Orient.IDENTITY, made.single().inspects.last())
        assertAbove()
        rule.mainClock.advanceTimeBy(SendFlight.arriveMs(cart = false) + SendFlight.IN_MS / 2L)
        assertTrue("on its way: ${boundsDp().toList()}", boundsDp()[1] < TurntableZoom.INSPECT_TOP && boundsDp()[3] > 0f)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertInspected()

        press(Button.SELECT)
        assertEquals(TurnState(), state.turn)
        assertAbove()
        assertNull("back in its case once out of sight", made.single().inspects.last())
    }

    @Test
    fun `a drag turns the inspected medium, and a tap sends it back up`() {
        show(StoreFixtures.loaded())
        val item = Turntable.item(state)!!
        press(Button.SELECT)
        val node = rule.onNodeWithTag("bottom:turntable-3d")
        node.performTouchInput {
            down(Offset(300f, 300f))
            for (i in 1..6) moveBy(Offset(10f, 8f), delayMillis = 30)
            up()
        }
        rule.waitForIdle()
        assertTrue("the store hears nothing of the medium's turn: $sent", sent.isEmpty())
        val fake = made.single()
        assertFalse("turned by the finger", fake.inspects.last()!!.identity)

        node.performTouchInput { down(Offset(300f, 300f)); up() }
        rule.waitForIdle()
        assertEquals(StoreInput.Inspect(item.id, on = false), sent.last())
        assertEquals(TurnState(), state.turn)
        assertAbove()
    }

    @Test
    fun `B puts an inspected game back instead of leaving the store`() {
        show(StoreFixtures.loaded())
        press(Button.SELECT)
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
        rule.onAllNodesWithTag("bottom:turntable-3d").assertCountEquals(1)
        assertEquals(2, made.size)
    }

    @Test
    fun `a console's page shows the game's media too, and Select inspects its medium`() {
        val games = listOf("Chrono Trigger", "EarthBound").map { StoreFixtures.game(StoreFixtures.SNES, it) }
        val page = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES)))
        show(StoreReducer.reduce(page, StoreInput.ConsoleLoaded(StoreFixtures.SNES, 0, games, complete = true)).state)
        rule.onNodeWithTag("bottom:console").assertIsDisplayed()
        rule.onNodeWithTag("bottom:media").assertIsDisplayed()
        val id = Turntable.item(state)!!.id
        assertEquals(StoreItem.OfGame(games[0]).id, id)
        press(Button.SELECT)
        land(cart = true)
        assertEquals(id, made.single().shown.last().first)
        assertInspected()
    }

    @Test
    fun `the trailer then the shots go down the column, and a tap opens the page's viewer on it`() {
        val loaded = StoreFixtures.loaded()
        val item = Turntable.item(loaded)!!
        val media = GameMedia(video = "abcdefghijk", shots = listOf("https://x/1.png", "https://x/2.png"), titleShot = "https://x/t.png")
        show(StoreReducer.reduce(loaded, MediaInput.Loaded(item.gameKey!!, media)).state)
        rule.onAllNodesWithTag("bottom:media:video", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithTag("bottom:media:shot", useUnmergedTree = true).assertCountEquals(3)
        val video = rule.onNodeWithTag("bottom:media:video", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val shot = rule.onAllNodesWithTag("bottom:media:shot", useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
        assertTrue("top to bottom", shot.top >= video.bottom)
        assertEquals("at rest the first lines up with the details' title", TURNTABLE_Y, video.top / rule.density.density, 0.5f)
        rule.onAllNodesWithTag("bottom:media:shot", useUnmergedTree = true)[0].performClick()
        rule.waitForIdle()
        assertEquals(item.id, (state.top as Page.GamePage).item.id)
        assertEquals(MediaItem.Shot("https://x/1.png"), MediaReducer.viewed(state))
    }

    @Test
    fun `the right stick scrolls the media with its vertical axis only while browsing`() {
        val loaded = StoreFixtures.loaded()
        val item = Turntable.item(loaded)!!
        val media = GameMedia(shots = (1..6).map { "https://x/$it.png" })
        show(StoreReducer.reduce(loaded, MediaInput.Loaded(item.gameKey!!, media)).state)
        fun offset() = rule.onNodeWithTag("bottom:media").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        fun tilt(x: Float, y: Float) {
            rule.runOnUiThread {
                RightStick.set(x, y)
                Snapshot.sendApplyNotifications()
            }
            rule.mainClock.advanceTimeBy(250)
        }
        rule.mainClock.autoAdvance = false
        try {
            tilt(1f, 0.1f)
            assertEquals(0f, offset(), 0f)
            tilt(0f, 0.5f)
            val slow = offset()
            assertTrue("a light tilt scrolls down", slow > 0f)
            tilt(0f, 1f)
            val fast = offset()
            assertTrue(fast - slow > slow)
            tilt(0f, 0f)
            assertEquals(fast, offset(), 0f)

            press(Button.SELECT)
            rule.mainClock.advanceTimeBy(SendFlight.arriveMs(cart = false) + SendFlight.IN_MS + 64L)
            tilt(0f, -1f)
            tilt(0f, 0f)
            assertTrue(state.turn.inspect)
            assertEquals(fast, offset(), 0f)
            press(Button.B)
            rule.mainClock.advanceTimeBy(SendFlight.OUT_MS + 64L)
            tilt(0f, -1f)
            assertTrue(offset() < fast)
            rule.mainClock.advanceTimeBy(1_000)
            assertEquals(0f, offset(), 0f)
            assertFalse(state.turn.inspect)
        } finally {
            rule.runOnUiThread { RightStick.set(0f, 0f) }
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun `while the game's media are looked up the column waits empty, no box art first, which shows for a game with none`() {
        val loaded = StoreFixtures.loaded()
        val key = Turntable.item(loaded)!!.gameKey!!
        show(loaded)
        rule.onAllNodesWithTag("bottom:media:cover", useUnmergedTree = true).assertCountEquals(0)
        state = StoreReducer.reduce(state, MediaInput.Loaded(key, GameMedia(shots = listOf("https://x/1.png")))).state
        rule.waitForIdle()
        rule.onAllNodesWithTag("bottom:media:shot", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithTag("bottom:media:cover", useUnmergedTree = true).assertCountEquals(0)
        state = StoreReducer.reduce(state, MediaInput.Loaded(key, GameMedia())).state
        rule.waitForIdle()
        rule.onAllNodesWithTag("bottom:media:shot", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("bottom:media:cover", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `without 3D the media are still there, and nothing to inspect`() {
        broken = true
        show(StoreFixtures.loaded())
        rule.onNodeWithTag("bottom:media").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:turntable-3d").assertCountEquals(0)
    }
}
