package com.santiifm.milou.store.ui.top

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.serviceLoaderEnabled
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.stage.FlatStage
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.MediaTap
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The game page's media strip and the viewer on the Thor's top screen (833 x 468 dp). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w833dp-h468dp-land")
class MediaViewTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent: MutableList<StoreInput> = java.util.Collections.synchronizedList(mutableListOf())
    private var state by mutableStateOf(StoreState())

    @Before
    fun setUp() {
        // No image loads (no network fetcher): every picture fails at once, and the test keeps its tiles.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(RuntimeEnvironment.getApplication()).serviceLoaderEnabled(false).build())
    }

    /** LocoRoco's page ([media] loaded), on the top screen; inputs recorded and reduced, but pictures never fail. */
    private fun show(media: GameMedia, vararg buttons: Button, game: Game? = null) {
        var s = if (game == null) StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Press(Button.A, atMs = 1_000)).state
        else StoreReducer.open(StoreFixtures.loaded(), StoreItem.OfGame(game)).state
        val key = (s.top as Page.GamePage).item.gameKey!!
        s = StoreReducer.reduce(s, StoreInput.MetaLoaded(mapOf(key to GameMeta(genre = "Platform", description = LONG)))).state
        s = StoreReducer.reduce(s, MediaInput.Loaded(key, media)).state
        buttons.forEachIndexed { i, b -> s = StoreReducer.reduce(s, StoreInput.Press(b, atMs = 2_000L + i * 400)).state }
        state = s
        rule.setContent {
            RetroStoreTheme {
                StoreTopScreen(state, FlatStage()) { input ->
                    sent += input
                    if (input !is MediaInput.ImageFailed) state = StoreReducer.reduce(state, input).state
                }
            }
        }
        rule.waitForIdle()
    }

    private val shots = (1..3).map { "https://images.launchbox-app.com/s$it.png" }
    private val all = GameMedia(VIDEO, shots, "https://images.launchbox-app.com/t.png")

    @Test
    fun `the strip is under the description, on the top screen, at the tiles' sizes`() {
        show(all)
        val strip = rule.onNodeWithTag("page:media", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val description = rule.onNodeWithTag("page:description", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("under the description", strip.top >= description.bottom)
        assertTrue("on the screen: ${strip.bottom}", strip.bottom <= 468.dp)
        assertEquals(104.dp, strip.bottom - strip.top)
        rule.onAllNodesWithTag("media:video", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithTag("media:shot", useUnmergedTree = true).assertCountEquals(4)
        val video = rule.onNodeWithTag("media:video", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(185.dp, video.right - video.left)
        assertEquals(strip.left, video.left)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // real text layout: the title's and the description's lines
    fun `under a long title the description gives the strip its room`() {
        val long = StoreFixtures.game(StoreFixtures.PSP, "Crisis Core Final Fantasy VII Reunion")
        show(all, game = long.copy(hasAchievements = true))
        val strip = rule.onNodeWithTag("page:media", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val description = rule.onNodeWithTag("page:description", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("under the description: $description, $strip", strip.top >= description.bottom)
        assertEquals(104.dp, strip.bottom - strip.top)
        assertTrue("on the screen: ${strip.bottom}", strip.bottom <= 468.dp)
        // Twelve lines would fit without the strip; with it, fewer.
        assertTrue("$description", description.bottom - description.top < 240.dp)
    }

    @Test
    fun `no strip and no label when the game has nothing to show`() {
        show(GameMedia())
        rule.onAllNodesWithTag("page:media", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("media:video", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `on the strip, Get gives the focus up to the tile`() {
        show(all)
        val page = { GamePageModel.of(state, state.top as Page.GamePage) }
        assertTrue(page().actionFocused)
        state = StoreReducer.reduce(state, StoreInput.Press(Button.DOWN, atMs = 9_000)).state
        assertFalse(page().actionFocused)
        assertEquals(0, page().strip!!.focused)
    }

    @Test
    fun `a tap on a tile opens the viewer on it`() {
        show(all)
        rule.onAllNodesWithTag("media:shot", useUnmergedTree = true).assertCountEquals(4)
        rule.onNodeWithTag("page:media", useUnmergedTree = true).performTouchInput { click(Offset((185f + 8f + 20f) * density, 52f * density)) }
        rule.waitForIdle()
        assertTrue(MediaInput.Tap(MediaTap.Tile(1)) in sent)
        assertEquals(MediaItem.Shot(shots[0]), MediaReducer.viewed(state))
    }

    @Test
    fun `the viewer is the whole top screen, over the header, and taps on it reach nothing under it`() {
        show(all, Button.DOWN, Button.RIGHT, Button.A)
        assertEquals(MediaItem.Shot(shots[0]), MediaReducer.viewed(state))
        val viewer = rule.onNodeWithTag("viewer", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(root, viewer)
        sent.clear()
        // Where the header's tabs and Search are, and the page's Back.
        rule.onRoot().performTouchInput {
            click(Offset(20f * density, 20f * density))
            click(Offset(780f * density, 24f * density))
            click(Offset(400f * density, 300f * density))
        }
        rule.waitForIdle()
        assertEquals(emptyList<StoreInput>(), sent.filterNot { it is MediaInput.ImageFailed })
        assertTrue("still open", state.gamePage!!.media.viewer != null)
    }

    @Test
    fun `the video's viewer is the player alone`() {
        show(all, Button.DOWN, Button.A)
        assertEquals(MediaItem.Video(VIDEO), MediaReducer.viewed(state))
        val viewer = rule.onNodeWithTag("viewer", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(viewer, rule.onNodeWithTag("viewer:video", useUnmergedTree = true).getUnclippedBoundsInRoot())
        rule.onAllNodesWithTag("viewer:picture", useUnmergedTree = true).assertCountEquals(0)
        // Nothing of the store's is drawn in the viewer, over the player.
        rule.onNodeWithTag("viewer", useUnmergedTree = true).onChildren().assertCountEquals(1)
    }

    @Test
    fun `a screenshot is as big as fits, pixel art at a whole multiple of its size`() {
        // The Thor's top screen, 1920 x 1080: SNES 256 x 224 four times over, every pixel the same square.
        assertEquals(1024f to 896f, ViewerFit.fit(256, 224, 1920f, 1080f, pixel = true))
        val (w, h) = ViewerFit.fit(256, 224, 1920f, 1080f, pixel = false)
        assertEquals(1080f, h, 0.01f)
        assertEquals(1234.29f, w, 0.01f)
        // Less than twice fits: contain-fit, even for pixel art.
        assertEquals(1080f to 1080f, ViewerFit.fit(1000, 1000, 1920f, 1080f, pixel = true))
        // Bigger than the screen: smaller, never cropped.
        assertEquals(1920f to 1080f, ViewerFit.fit(3840, 2160, 1920f, 1080f, pixel = true))
        assertEquals(0f to 0f, ViewerFit.fit(0, 0, 1920f, 1080f, pixel = true))
        // At the shape the console showed it: SNES 256 x 224 at 4:3, every row x4.
        val (sw, sh) = ViewerFit.fit(256, 224, 1920f, 1080f, pixel = true, shape = 4f / 3)
        assertEquals(896f, sh, 0.01f)
        assertEquals(896f * 4 / 3, sw, 0.01f)
        // A PS2 capture at 640 x 512 fills the height at 4:3.
        assertEquals(1440f to 1080f, ViewerFit.fit(640, 512, 1920f, 1080f, pixel = false, shape = 4f / 3))
    }

    private companion object {
        const val VIDEO = "pFKpyScxv0k"
        /** A description longer than the page has room for. */
        val LONG = List(40) { "LocoRoco rolls through a bright world, singing as it grows." }.joinToString(" ")
    }
}
