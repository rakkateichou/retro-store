package com.santiifm.milou.store.audio

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/** The player under [StoreMusic]: [ExoMusicPlayer], or a fake in tests. Main thread only. */
interface MusicPlayer {
    /** 0..1, the setting's volume times the fade. */
    var volume: Float

    /** Plays from where it stopped (the first time: the shuffle's first track). */
    fun start()

    /** Stops playing and lets go of the audio focus and the decoder; the playlist and position are kept. */
    fun stop()

    fun release()
}

/**
 * Retro Store: the music's ExoPlayer. The five tracks as one playlist, shuffled (a new order each round, see
 * [ShuffleDeck]) and repeated, without gaps between them. Game audio: it asks for the audio focus while it plays,
 * ducks under notifications, pauses for a call and stops for good when another app takes the focus, and pauses when
 * headphones are unplugged. No media session, notification or service: the store's music never shows in the
 * system's media controls.
 *
 * [onGaveWay] is called when the player stopped by itself (focus taken, headphones unplugged).
 */
class ExoMusicPlayer(
    context: Context,
    private val onGaveWay: () -> Unit,
    private val random: Random = Random.Default,
) : MusicPlayer {
    internal val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(ATTRIBUTES, /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NONE)
        .build()

    private val deck = ShuffleDeck(MusicTracks.FILES.size, random)

    init {
        val first = deck.next()
        exo.setMediaItems(MusicTracks.FILES.map { MediaItem.fromUri(MusicTracks.assetUri(it)) }, first, 0L)
        exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(deck.orderAfter(first), random.nextLong()))
        exo.shuffleModeEnabled = true
        exo.repeatMode = Player.REPEAT_MODE_ALL
        exo.volume = 0f
        exo.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason in GAVE_WAY) onGaveWay()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Each track tells the player which one comes after it.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    val order = deck.orderAfter(exo.currentMediaItemIndex)
                    exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, random.nextLong()))
                }
            }
        })
    }

    override var volume: Float
        get() = exo.volume
        set(value) {
            exo.volume = value
        }

    override fun start() {
        exo.prepare()
        exo.play()
    }

    override fun stop() {
        // A paused player keeps the audio focus; only an idle one gives it back (and frees the decoder).
        exo.pause()
        exo.stop()
    }

    override fun release() = exo.release()

    companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_GAME)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        private val GAVE_WAY = setOf(
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS,
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY,
        )
    }
}
