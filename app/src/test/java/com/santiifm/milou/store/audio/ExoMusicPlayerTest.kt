package com.santiifm.milou.store.audio

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioManager
import kotlin.random.Random

/** The real ExoPlayer's setup: what it plays and how it treats the other apps' sound. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExoMusicPlayerTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private var gaveWay = 0
    private val player = ExoMusicPlayer(app, onGaveWay = { gaveWay++ }, random = Random(3))
    private val exo = player.exo

    @After
    fun tearDown() = player.release()

    private val audio get() = shadowOf(app.getSystemService(AudioManager::class.java))

    /**
     * ExoPlayer handles the focus on its playback thread, which runs on its own here: waits (5 s at most) for
     * [done], letting the main thread take what that thread posts back.
     */
    private fun until(done: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000L
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            check(System.nanoTime() < end) { "timed out" }
            Thread.sleep(5)
        }
    }

    private fun startAndGetFocusRequest(): ShadowAudioManager.AudioFocusRequest {
        player.start()
        until { audio.lastAudioFocusRequest != null }
        return audio.lastAudioFocusRequest
    }

    @Test
    fun `the five bundled tracks, shuffled and repeated, starting silent`() {
        assertEquals(
            MusicTracks.FILES.map { "asset:///music/$it" },
            (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).localConfiguration!!.uri.toString() },
        )
        assertTrue(exo.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, exo.repeatMode)
        assertEquals(0f, exo.volume, 0f)
    }

    @Test
    fun `it plays in the shuffle's order`() {
        val twin = ShuffleDeck(MusicTracks.FILES.size, Random(3))
        val first = twin.next()
        assertEquals(first, exo.currentMediaItemIndex)
        assertEquals(
            "the track after the first is the deck's",
            twin.next(),
            exo.currentTimeline.getNextWindowIndex(first, Player.REPEAT_MODE_ALL, /* shuffleModeEnabled = */ true),
        )
    }

    @Test
    fun `game audio that asks for the focus while it plays`() {
        assertEquals(C.USAGE_GAME, exo.audioAttributes.usage)
        assertEquals(C.AUDIO_CONTENT_TYPE_MUSIC, exo.audioAttributes.contentType)
        assertEquals(null, audio.lastAudioFocusRequest)

        val request = startAndGetFocusRequest()
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, request.durationHint)
        assertEquals(android.media.AudioAttributes.USAGE_GAME, request.audioFocusRequest.audioAttributes.usage)
    }

    @Test
    fun `another app taking the focus for good stops it and says so`() {
        val request = startAndGetFocusRequest()
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        until { gaveWay > 0 }
        assertEquals(1, gaveWay)
        assertFalse(exo.playWhenReady)
    }

    @Test
    fun `a short interruption isn't giving way`() {
        val request = startAndGetFocusRequest()
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        until { exo.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS }
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        until { exo.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE }
        assertEquals(0, gaveWay)
        assertTrue(exo.playWhenReady)
    }

    @Test
    fun `stopping it pauses and gives the focus back`() {
        val request = startAndGetFocusRequest()
        player.stop()
        until { audio.lastAbandonedAudioFocusRequest != null }
        assertSame("the focus is given back", request.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        assertEquals(Player.STATE_IDLE, exo.playbackState)
        assertFalse(exo.playWhenReady)
        assertEquals("its own pause isn't giving way", 0, gaveWay)
    }
}
