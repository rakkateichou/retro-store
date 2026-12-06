package com.santiifm.milou.store.media

import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.lifecycle.Lifecycle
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
    fun `a video plays only while the store is started, never from a player that got ready after it stopped`() {
        assertTrue(VideoPlayerSetup.mayPlay(Lifecycle.State.STARTED))
        assertTrue(VideoPlayerSetup.mayPlay(Lifecycle.State.RESUMED))
        assertFalse(VideoPlayerSetup.mayPlay(Lifecycle.State.CREATED))
        assertFalse(VideoPlayerSetup.mayPlay(Lifecycle.State.DESTROYED))
        // The viewer asks it wherever the player would start: when it is ready, and when the store unpauses it.
        val viewer = java.io.File("src/main/java/com/santiifm/milou/store/ui/top/MediaViewer.kt").readText()
        assertTrue(Regex("""if \(VideoPlayerSetup\.mayPlay\(lifecycle\.currentState\)\) youTubePlayer\.loadVideo\(""").containsMatchIn(viewer))
        assertTrue(Regex("""else if \(VideoPlayerSetup\.mayPlay\(lifecycle\.currentState\)\) it\.play\(\)""").containsMatchIn(viewer))
        assertEquals("loadVideo and play only there", 2, Regex("""\bloadVideo\(|\.play\(\)""").findAll(viewer).count())
    }

    @Test
    fun `the player loads from the release's own origin, with YouTube's controls and nothing autoplaying`() {
        val options = JSONObject(VideoPlayerSetup.options(context).toString())
        assertEquals("https://io.github.rakkateichou.retrostore", options.getString("origin"))
        assertEquals(1, options.getInt("controls"))
        assertEquals(0, options.getInt("rel"))
        assertEquals(3, options.getInt("iv_load_policy"))
        assertEquals(0, options.getInt("cc_load_policy"))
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
    fun `captions are turned off in the player's WebView once a video plays`() {
        val ran = mutableListOf<String>()
        val web = object : WebView(context) {
            override fun evaluateJavascript(script: String, resultCallback: android.webkit.ValueCallback<String>?) {
                ran += script
            }
        }
        val frame = FrameLayout(context).apply { addView(FrameLayout(context).apply { addView(web) }) }

        VideoPlayerSetup.captionsOff(frame)

        assertEquals(listOf(VideoPlayerSetup.CAPTIONS_OFF), ran)
        assertTrue("player.unloadModule('captions')" in VideoPlayerSetup.CAPTIONS_OFF)
        // The viewer does it on a video's first PLAYING only, so the CC button still works after that.
        val viewer = java.io.File("src/main/java/com/santiifm/milou/store/ui/top/MediaViewer.kt").readText()
        assertTrue(Regex("""if \(!captionsOff\) holder\.view\?\.let\(VideoPlayerSetup::captionsOff\)""").containsMatchIn(viewer))
        assertTrue(Regex("""holder\.view = this""").containsMatchIn(viewer))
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
