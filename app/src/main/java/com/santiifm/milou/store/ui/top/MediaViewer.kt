package com.santiifm.milou.store.ui.top

import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Size
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.santiifm.milou.store.media.VideoPlayerSetup
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ScreenShape
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.VideoPlayback
import com.santiifm.milou.store.steam.SteamPage
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.min

/** How big a screenshot is on the viewer's screen (pure, in pixels). */
object ViewerFit {
    /**
     * A [w] x [h] picture shown at [shape] (width over height, [com.santiifm.milou.store.model.ScreenShape.shot]: a
     * TV console's 4:3 whatever its pixel count) on a [boxW] x [boxH] screen: as big as fits (contain-fit), and for
     * pixel art a whole multiple of its height when twice fits, so every row of pixels is as tall as the next (SNES
     * 256 x 224 is 1195 x 896 on the Thor's 1920 x 1080 top screen).
     */
    fun fit(w: Int, h: Int, boxW: Float, boxH: Float, pixel: Boolean, shape: Float = if (h > 0) w.toFloat() / h else 0f): Pair<Float, Float> {
        if (w <= 0 || h <= 0 || shape <= 0f) return 0f to 0f
        val dw = h * shape
        val scale = min(boxW / dw, boxH / h)
        val whole = floor(scale)
        val s = if (pixel && whole >= 2f) whole else scale
        return dw * s to h * s
    }
}

/**
 * The viewer, the whole top screen while it is open (833 x 468 dp, 16:9): the video in YouTube's player, with nothing
 * drawn over it, or a screenshot on black. The buttons are the reducer's ([MediaReducer]); the player never has the
 * focus, and YouTube's own controls take touches.
 */
@Composable
fun MediaViewer(state: StoreState, onMedia: (MediaInput) -> Unit) {
    val page = state.gamePage ?: return
    val viewer = page.media.viewer ?: return
    val item = MediaReducer.viewed(state) ?: return
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("viewer"), contentAlignment = Alignment.Center) {
        when (item) {
            is MediaItem.Video -> key(item.videoId) {
                if (item.videoId.startsWith(SteamPage.TRAILERS)) SteamTrailerPlayer(item.videoId, viewer.playback, onMedia)
                else VideoPlayerHost(item.videoId, viewer.playback, onMedia)
            }
            is MediaItem.Shot -> key(item.url) { ViewerPicture(item.url, page.item.consoleId, onMedia) }
        }
    }
}

/** A screenshot, contain-fit on black; taps on it go nowhere (not to the page under the viewer). */
@Composable
private fun ViewerPicture(url: String, consoleId: String, onMedia: (MediaInput) -> Unit) {
    val pixel = ObjectFormat.isPixelArt(consoleId)
    val context = LocalPlatformContext.current
    // Its own pixels, not resized to the screen: the fit (and whole multiples for pixel art) is done here.
    val request = remember(url) { ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).build() }
    val quality = if (pixel) FilterQuality.None else FilterQuality.Medium
    val painter = rememberAsyncImagePainter(request, filterQuality = quality)
    val loaded by painter.state.collectAsState()
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxSize().testTag("viewer:picture")
            .clickable(remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        when (val s = loaded) {
            is AsyncImagePainter.State.Success -> {
                val img = s.painter.intrinsicSize
                val iw = img.width.toInt(); val ih = img.height.toInt()
                val (w, h) = ViewerFit.fit(iw, ih, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), pixel, ScreenShape.shot(consoleId, iw, ih))
                with(density) {
                    Image(painter, null, Modifier.size(w.toDp(), h.toDp()), contentScale = ContentScale.FillBounds)
                }
            }
            is AsyncImagePainter.State.Error -> LaunchedEffect(url) { onMedia(MediaInput.ImageFailed(url)) }
            else -> Unit
        }
    }
}

/** The YouTube player once it is ready; null before. */
private class PlayerHolder {
    var player: YouTubePlayer? by mutableStateOf(null)
    var view: View? = null
}

/**
 * [videoId] in YouTube's player, made when the viewer shows it and let go of when it doesn't. It starts where
 * [playback] is (0, or where it was before the viewer went to a picture and back), with sound: the owner pressed A.
 * It follows [playback]'s pause, mute and jumps, and says what happens ([PlayerEvent], the time in whole seconds).
 */
@Composable
private fun VideoPlayerHost(videoId: String, playback: VideoPlayback, onMedia: (MediaInput) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val holder = remember { PlayerHolder() }
    val start = remember { playback.at }
    val send by rememberUpdatedState { e: PlayerEvent -> onMedia(MediaInput.Player(videoId, e)) }
    val listener = remember {
        object : AbstractYouTubePlayerListener() {
            private var second = -1f
            private var captionsOff = false

            override fun onReady(youTubePlayer: YouTubePlayer) {
                holder.player = youTubePlayer
                // Ready after the store stopped: cued, not played, and the store hears it paused (the music too).
                if (VideoPlayerSetup.mayPlay(lifecycle.currentState)) youTubePlayer.loadVideo(videoId, start)
                else {
                    youTubePlayer.cueVideo(videoId, start)
                    send(PlayerEvent.Paused)
                }
            }

            override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                when (state) {
                    PlayerConstants.PlayerState.PLAYING -> {
                        // Once per video: after that the CC button is the owner's.
                        if (!captionsOff) holder.view?.let(VideoPlayerSetup::captionsOff)
                        captionsOff = true
                        send(PlayerEvent.Playing)
                    }
                    PlayerConstants.PlayerState.PAUSED -> send(PlayerEvent.Paused)
                    PlayerConstants.PlayerState.ENDED -> send(PlayerEvent.Ended)
                    else -> Unit
                }
            }

            override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                send(PlayerEvent.Error(gone = VideoPlayerSetup.isGone(error)))
            }

            override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
                send(PlayerEvent.Duration(duration))
            }

            override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                // Ten times a second from the player; the store keeps whole seconds.
                val whole = floor(second)
                if (whole != this.second) {
                    this.second = whole
                    send(PlayerEvent.Second(whole))
                }
            }
        }
    }
    AndroidView(
        factory = { context ->
            YouTubePlayerView(context).apply {
                enableAutomaticInitialization = false
                holder.view = this
                VideoPlayerSetup.neverFocused(this)
                initialize(listener, VideoPlayerSetup.options(context))
            }
        },
        onRelease = { it.release() },
        modifier = Modifier.fillMaxSize().testTag("viewer:video"),
    )
    val player = holder.player
    LaunchedEffect(player, playback.paused) {
        player?.let { if (playback.paused) it.pause() else if (VideoPlayerSetup.mayPlay(lifecycle.currentState)) it.play() }
    }
    LaunchedEffect(player, playback.muted) { player?.let { if (playback.muted) it.mute() else it.unMute() } }
    LaunchedEffect(player, playback.seek) { playback.seek?.let { player?.seekTo(it.to) } }
    // Never ready: no network, or a WebView that can't run the player. On to the next item.
    LaunchedEffect(player) { if (player == null) { delay(STALL_MS); send(PlayerEvent.Stalled) } }
    // Paused when the store stops: no background playback (YouTube's terms). The player stays, paused.
    DisposableEffect(lifecycle) {
        val stop = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) holder.player?.pause() }
        lifecycle.addObserver(stop)
        onDispose {
            lifecycle.removeObserver(stop)
            holder.player = null
        }
    }
}

/** How long the player may take to be ready (the IFrame API and YouTube's player script, about 1 MB). */
private const val STALL_MS = 20_000L
