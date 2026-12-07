package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaTap
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.VideoPlayback
import kotlinx.coroutines.delay

/** Steam's H.264 trailer streams use the same playback state and bottom-screen controls as other videos. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SteamTrailerPlayer(url: String, playback: VideoPlayback, onMedia: (MediaInput) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(url, context) { ExoPlayer.Builder(context).build() }
    val dispatch by rememberUpdatedState(onMedia)

    DisposableEffect(player, lifecycle) {
        fun send(event: PlayerEvent) = dispatch(MediaInput.Player(url, event))
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) send(PlayerEvent.Playing)
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && player.duration > 0) send(PlayerEvent.Duration(player.duration / 1000f))
                if (state == Player.STATE_ENDED) send(PlayerEvent.Ended)
            }
            override fun onPlayerError(error: PlaybackException) = send(PlayerEvent.Error(gone = false))
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
                send(PlayerEvent.Paused)
            }
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        player.setMediaItem(MediaItem.fromUri(url), (playback.at * 1000).toLong())
        player.prepare()
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(factory = {
        PlayerView(it).apply {
            useController = false
            isFocusable = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            this.player = player
            setOnClickListener { dispatch(MediaInput.Tap(MediaTap.PlayPause)) }
        }
    }, onRelease = { it.player = null }, modifier = Modifier.fillMaxSize().testTag("viewer:video"))
    LaunchedEffect(player, playback.paused) {
        player.playWhenReady = !playback.paused && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }
    LaunchedEffect(player, playback.muted) { player.volume = if (playback.muted) 0f else 1f }
    LaunchedEffect(player, playback.seek) { playback.seek?.let { player.seekTo((it.to * 1000).toLong()) } }
    LaunchedEffect(player) {
        var second = -1L
        while (true) {
            val at = player.currentPosition / 1000
            if (at != second) {
                second = at
                dispatch(MediaInput.Player(url, PlayerEvent.Second(at.toFloat())))
            }
            delay(500)
        }
    }
}
