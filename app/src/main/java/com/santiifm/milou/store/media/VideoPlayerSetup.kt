package com.santiifm.milou.store.media

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.lifecycle.Lifecycle
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions

/**
 * Milou r: how the store plays a game's video (a YouTube id from the media index): YouTube's IFrame player in the
 * system WebView, through android-youtube-player (research/media.md §5.4), which is what YouTube's terms allow.
 *
 * The player shows YouTube's own controls (touch works on them), no related videos from other channels, no
 * annotations, no fullscreen button (the viewer is the whole top screen already), from youtube-nocookie.com. Its page
 * loads from [ORIGIN], the Referer YouTube requires of embedded players (error 153 without one).
 */
object VideoPlayerSetup {
    /**
     * The release's own application id as an origin, also in the dev build (`io.github.rakkateichou.retrostore.dev`),
     * so what is tried on the device is what the release sends.
     */
    const val ORIGIN = "https://io.github.rakkateichou.retrostore"

    fun options(context: Context): IFramePlayerOptions = IFramePlayerOptions.Builder(context)
        .controls(1)
        .rel(0)
        .ivLoadPolicy(3)
        .ccLoadPolicy(0)
        .fullscreen(0)
        .privacyEnhancedMode(true)
        .origin(ORIGIN)
        .build()

    /**
     * Makes the player's view and everything in it (the WebView) never take the focus: a focused WebView eats the
     * D-pad and Enter. The store's reducer handles every key and drives the player through its API instead.
     */
    fun neverFocused(view: View) {
        view.isFocusable = false
        view.isFocusableInTouchMode = false
        if (view is ViewGroup) view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }

    /**
     * Captions off when a video starts. `cc_load_policy=0` only stops forcing them: YouTube still shows them when the
     * video has default captions or when its language isn't the WebView's (the Thor's locale). Unloading the IFrame
     * API's captions module (`player` is the library page's global) hides them; the CC button still turns them on.
     */
    const val CAPTIONS_OFF =
        "if (window.player && player.unloadModule) { player.unloadModule('captions'); player.unloadModule('cc'); }"

    /** Runs [CAPTIONS_OFF] in the player's WebView (the [view] or one inside it). */
    fun captionsOff(view: View) {
        if (view is WebView) view.evaluateJavascript(CAPTIONS_OFF, null)
        else if (view is ViewGroup) for (i in 0 until view.childCount) captionsOff(view.getChildAt(i))
    }

    /**
     * Whether a player error means the video itself is gone: deleted (100), private, or not embeddable (101 and 150,
     * which the IFrame player also gives deleted videos: research/media.md §5.2). Such a video is never offered again.
     * The other errors (a bad request, the HTML5 player, the Referer, anything unknown) can be the WebView's or the
     * device's, not the video's: it is skipped this time only, so a broken WebView doesn't bury every video for good.
     */
    fun isGone(error: PlayerConstants.PlayerError): Boolean =
        error == PlayerConstants.PlayerError.VIDEO_NOT_FOUND ||
            error == PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER

    /**
     * No background playback (YouTube's terms): the player plays only while the store is started. One that gets ready
     * after the store stopped (Home, or the screen off, during the player's load) is cued instead, paused.
     */
    fun mayPlay(state: Lifecycle.State): Boolean = state.isAtLeast(Lifecycle.State.STARTED)
}
