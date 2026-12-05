package com.santiifm.milou.store.media

import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants.PlayerError
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The store's YouTube player settings: what the WebView spike tries on the device is what the store plays with. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoPlayerSetupTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `the player loads from the release's own origin, with YouTube's controls and nothing autoplaying`() {
        val options = JSONObject(VideoPlayerSetup.options(context).toString())
        assertEquals("https://com.santiifm.milou", options.getString("origin"))
        assertEquals(1, options.getInt("controls"))
        assertEquals(0, options.getInt("rel"))
        assertEquals(3, options.getInt("iv_load_policy"))
        assertEquals(0, options.getInt("fs"))
        assertEquals("the player starts a video only when the store loads one", 0, options.optInt("autoplay", 0))
    }

    @Test
    fun `the player's view and its WebView never take the focus`() {
        val frame = FrameLayout(context).apply { addView(WebView(context)) }
        VideoPlayerSetup.neverFocused(frame)
        assertFalse(frame.isFocusable)
        assertFalse(frame.isFocusableInTouchMode)
        assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, frame.descendantFocusability)
        assertFalse("a focus request reaches the WebView", frame.requestFocus())
    }

    @Test
    fun `only a deleted, private or unembeddable video is gone`() {
        assertTrue(VideoPlayerSetup.isGone(PlayerError.VIDEO_NOT_FOUND))
        assertTrue(VideoPlayerSetup.isGone(PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER))
        for (other in PlayerError.entries - setOf(PlayerError.VIDEO_NOT_FOUND, PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER)) {
            assertFalse("$other is the WebView's or the device's, not the video's", VideoPlayerSetup.isGone(other))
        }
    }
}
