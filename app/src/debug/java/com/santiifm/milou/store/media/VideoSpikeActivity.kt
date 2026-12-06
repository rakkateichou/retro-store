package com.santiifm.milou.store.media

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * Milou r, dev build only: the WebView spike of plan #25 (research/media.md §5.6). Whether YouTube's IFrame player
 * plays in the Thor's WebView (`com.android.webview` 109, never updated) from the app's origin, with the store's own
 * player settings ([VideoPlayerSetup]), before the store offers videos:
 *
 *   adb shell am start -n io.github.rakkateichou.retrostore.dev/com.santiifm.milou.store.media.VideoSpikeActivity [--es id <id>]
 *
 * It plays the two videos the research measured first (LocoRoco's and Patapon's trailers, both played in desktop
 * Edge), or the one given, full screen with sound, and logs the WebView, every player event and the time to the
 * first PLAYING (tag VideoSpike). The player never has the focus: the keys are this activity's, as in the store.
 * A or Enter: play/pause; Left/Right or L1/R1: the other video; Y: mute; B or Back: close.
 */
class VideoSpikeActivity : ComponentActivity() {
    private lateinit var view: YouTubePlayerView
    private var player: YouTubePlayer? = null
    private var ids = SPIKE_IDS
    private var index = 0
    private var loadedAt = 0L
    private var playingLogged = false
    private var playing = false
    private var muted = false
    private var lastLoggedSecond = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("id")?.takeIf { it.isNotBlank() }?.let { ids = listOf(it) }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val webView = WebView.getCurrentWebViewPackage()
        Log.i(TAG, "WebView ${webView?.packageName} ${webView?.versionName}; UA ${WebSettings.getDefaultUserAgent(this)}")
        Log.i(TAG, "origin ${VideoPlayerSetup.ORIGIN}; videos $ids")

        view = YouTubePlayerView(this)
        view.enableAutomaticInitialization = false
        VideoPlayerSetup.neverFocused(view)
        lifecycle.addObserver(view)
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            },
        )
        view.initialize(listener, VideoPlayerSetup.options(this))
    }

    private val listener = object : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            Log.i(TAG, "ready after ${SystemClock.uptimeMillis() - loadedAt} ms")
            player = youTubePlayer
            load()
        }

        override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
            playing = state == PlayerConstants.PlayerState.PLAYING
            Log.i(TAG, "${ids[index]}: $state")
            if (playing && !playingLogged) {
                playingLogged = true
                Log.i(TAG, "${ids[index]}: first PLAYING ${SystemClock.uptimeMillis() - loadedAt} ms after loadVideo")
            }
        }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
            Log.w(TAG, "${ids[index]}: error $error (${if (VideoPlayerSetup.isGone(error)) "the video is gone" else "not the video's"})")
        }

        override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
            Log.i(TAG, "${ids[index]}: duration $duration s")
        }

        override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
            val s = second.toInt()
            if (s != lastLoggedSecond && s % 5 == 0) Log.i(TAG, "${ids[index]}: at $s s")
            lastLoggedSecond = s
        }
    }

    private fun load() {
        val p = player ?: return
        loadedAt = SystemClock.uptimeMillis()
        playingLogged = false
        lastLoggedSecond = -1
        Log.i(TAG, "loadVideo ${ids[index]}")
        p.loadVideo(ids[index], 0f)
    }

    /** Every key is the activity's: the WebView never has the focus, so it never sees one. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val ours = code in KEYS
        if (!ours) return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
        Log.i(TAG, "key ${KeyEvent.keyCodeToString(code)}; focused view: $currentFocus")
        val p = player
        when (code) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (playing) p?.pause() else p?.play()
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_R1 -> step(1)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_L1 -> step(-1)
            KeyEvent.KEYCODE_BUTTON_Y -> {
                muted = !muted
                if (muted) p?.mute() else p?.unMute()
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> finish()
        }
        return true
    }

    private fun step(by: Int) {
        if (ids.size < 2) return
        index = (index + by + ids.size) % ids.size
        load()
    }

    override fun onDestroy() {
        view.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VideoSpike"

        /** research/media.md §5.2's first two measured ids: LocoRoco (PSP, 165 s) and Patapon (PSP, 127 s) trailers. */
        val SPIKE_IDS = listOf("pFKpyScxv0k", "D4xkjTafCE4")

        private val KEYS = setOf(
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK,
        )
    }
}
