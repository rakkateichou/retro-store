package com.santiifm.milou.store.ui.bottom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.serviceLoaderEnabled
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.MediaTap
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The bottom screen (538 x 468 dp) while the viewer is open: thumbnails and large controls; the install panel otherwise. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w538dp-h468dp-land")
class ViewerControlsTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent = mutableListOf<StoreInput>()
    private var state by mutableStateOf(StoreState())
    private val shots = (1..3).map { "https://images.launchbox-app.com/s$it.png" }

    @Before
    fun setUp() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(RuntimeEnvironment.getApplication()).serviceLoaderEnabled(false).build())
    }

    /** LocoRoco's page with its video and three shots, after [buttons]; inputs recorded and reduced (pictures kept). */
    private fun show(vararg buttons: Button, then: (StoreState) -> StoreState = { it }) {
        var s = StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Press(Button.A, atMs = 1_000)).state
        s = StoreReducer.reduce(s, MediaInput.Loaded((s.top as Page.GamePage).item.gameKey!!, GameMedia(VIDEO, shots, null))).state
        buttons.forEachIndexed { i, b -> s = StoreReducer.reduce(s, StoreInput.Press(b, atMs = 2_000L + i * 400)).state }
        state = then(s)
        rule.setContent {
            RetroStoreTheme {
                StoreBottomScreen(state) { input ->
                    if (input !is MediaInput.ImageFailed) {
                        sent += input
                        state = StoreReducer.reduce(state, input).state
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    @Test
    fun `on the page and on the strip, the bottom screen is the install panel, without media`() {
        show(Button.DOWN, Button.RIGHT)
        tag("bottom:install").assertExists()
        rule.onAllNodesWithTag("bottom:viewer", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("bottom:thumb", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `with the video open, every control is at least 48 dp and on the screen`() {
        show(Button.DOWN, Button.A) { StoreReducer.reduce(it, MediaInput.Player(VIDEO, PlayerEvent.Playing)).state }
        tag("bottom:viewer").assertExists()
        rule.onAllNodesWithTag("bottom:thumb", useUnmergedTree = true).assertCountEquals(4)
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        for (t in listOf("media:back", "media:play", "media:forward", "media:mute", "media:close")) {
            val b = tag(t).getUnclippedBoundsInRoot()
            assertTrue("$t: $b", b.right - b.left >= 48.dp && b.bottom - b.top >= 48.dp)
            assertTrue("$t on the screen: $b", b.left >= screen.left && b.right <= screen.right && b.top >= screen.top && b.bottom <= screen.bottom)
        }
    }

    @Test
    fun `the controls are the pad's buttons`() {
        show(Button.DOWN, Button.A) {
            var s = StoreReducer.reduce(it, MediaInput.Player(VIDEO, PlayerEvent.Playing)).state
            s = StoreReducer.reduce(s, MediaInput.Player(VIDEO, PlayerEvent.Duration(300f))).state
            StoreReducer.reduce(s, MediaInput.Player(VIDEO, PlayerEvent.Second(40f))).state
        }
        val playback = { state.gamePage!!.media.viewer!!.playback }
        tag("media:play").performClick()
        assertTrue(playback().paused)
        tag("media:forward").performClick()
        assertEquals(50f, playback().seek!!.to)
        tag("media:back").performClick()
        assertEquals(40f, playback().seek!!.to)
        tag("media:mute").performClick()
        assertTrue(playback().muted)
        assertEquals(
            listOf(MediaTap.PlayPause, MediaTap.SeekForward, MediaTap.SeekBack, MediaTap.Mute),
            sent.filterIsInstance<MediaInput.Tap>().map { it.target },
        )
        tag("media:close").performClick()
        rule.waitForIdle()
        assertNull(state.gamePage!!.media.viewer)
        tag("bottom:install").assertExists()
    }

    @Test
    fun `a thumbnail shows its item, and a picture has no video controls`() {
        show(Button.DOWN, Button.A)
        rule.onAllNodesWithTag("bottom:thumb", useUnmergedTree = true)[2].performClick()
        rule.waitForIdle()
        assertEquals(MediaItem.Shot(shots[1]), MediaReducer.viewed(state))
        rule.onAllNodesWithTag("media:play", useUnmergedTree = true).assertCountEquals(0)
        tag("media:close").assertExists()
    }

    private companion object {
        const val VIDEO = "pFKpyScxv0k"
    }
}
