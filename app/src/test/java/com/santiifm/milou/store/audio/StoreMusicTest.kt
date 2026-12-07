package com.santiifm.milou.store.audio

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/** What the music does with its player over time: fades, stops, releases. Virtual time, a fake player. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreMusicTest {
    class FakePlayer(val gaveWay: () -> Unit) : MusicPlayer {
        override var volume = 0f
        var playing = false
        var released = false
        var starts = 0
        var stops = 0

        override fun start() {
            check(!released)
            playing = true
            starts++
        }

        override fun stop() {
            playing = false
            stops++
        }

        override fun release() {
            playing = false
            released = true
        }
    }

    private val scope = TestScope(UnconfinedTestDispatcher()) // runs at once, like Main.immediate

    private val musicOn = MutableStateFlow(true)
    private val volume = MutableStateFlow(7)
    private val players = mutableListOf<FakePlayer>()
    private val music = StoreMusic(musicOn, volume, scope, { scope.testScheduler.currentTime }) { gaveWay ->
        FakePlayer(gaveWay).also { players += it }
    }
    private val player get() = players.last()
    private val full = FadeCurve.userGain(7)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun advance(ms: Long) {
        scope.testScheduler.advanceTimeBy(ms)
        scope.testScheduler.runCurrent()
    }

    /** Lets the settings' collectors run. */
    private fun set(flow: MutableStateFlow<Boolean>, value: Boolean) {
        flow.value = value
        scope.runCurrent()
    }

    private fun set(flow: MutableStateFlow<Int>, value: Int) {
        flow.value = value
        scope.runCurrent()
    }

    private fun start(otherAppPlaying: Boolean = false) = music.onStart(otherAppPlaying, screenOn = true)

    private fun playingFully() {
        start()
        advance(StoreMusic.FADE_IN_MS)
        assertEquals(full, player.volume, 1e-6f)
    }

    @Test
    fun `nothing plays, and no player is made, before the store is in front`() {
        assertTrue(players.isEmpty())
        set(volume, 5)
        set(musicOn, false)
        set(musicOn, true)
        assertTrue(players.isEmpty())
    }

    @Test
    fun `it fades in over 1_5 s, evenly in decibels, to the setting's volume`() {
        start()
        assertTrue(player.playing)
        assertEquals(0f, player.volume, 0f)

        advance(StoreMusic.FADE_IN_MS / 2)
        val half = player.volume / full
        assertEquals("half way in time is half way in dB", FadeCurve.FLOOR_DB / 2, 20 * log10(half), 0.5f)
        advance(StoreMusic.FADE_IN_MS / 2)
        assertEquals(full, player.volume, 1e-6f)
    }

    @Test
    fun `leaving the front stops the player immediately and keeps its position for next time`() {
        playingFully()
        music.onStop(changingConfigurations = false)
        assertEquals(0f, player.volume, 0f)
        assertFalse(player.playing)
        assertFalse(music.playerActive)
        assertFalse("kept for the next start", player.released)

        start()
        assertEquals("the same player carries on", 1, players.size)
        assertTrue(player.playing)
    }

    @Test
    fun `a configuration change doesn't stop or fade it`() {
        playingFully()
        music.onStop(changingConfigurations = true)
        advance(1_000)
        assertTrue(player.playing)
        assertEquals(full, player.volume, 1e-6f)

        start(otherAppPlaying = true) // the new activity hears the store's own music
        advance(1_000)
        assertTrue(player.playing)
        assertEquals(1, player.starts)
    }

    @Test
    fun `another app playing at start keeps it silent`() {
        start(otherAppPlaying = true)
        advance(StoreMusic.FADE_IN_MS)
        assertTrue(players.isEmpty())
    }

    @Test
    fun `leaving during the fade in cancels it immediately`() {
        start()
        advance(StoreMusic.FADE_IN_MS / 2)
        music.onStop(changingConfigurations = false)
        assertEquals(0f, player.volume, 0f)
        assertFalse(player.playing)
    }

    @Test
    fun `a trailer fades it out over 400 ms, and it comes back 0_8 s after the trailer ends`() {
        playingFully()
        val trailer = music.trailerSound()
        advance(StoreMusic.TRAILER_FADE_MS - StoreMusic.FRAME_MS)
        assertTrue(player.playing)
        advance(StoreMusic.FRAME_MS)
        assertFalse(player.playing)

        trailer.end()
        advance(StoreMusic.AFTER_TRAILER_MS - 1)
        assertFalse("waits a moment after the trailer", player.playing)
        advance(1)
        assertTrue(player.playing)
        advance(StoreMusic.FADE_IN_MS)
        assertEquals(full, player.volume, 1e-6f)
    }

    @Test
    fun `with two trailers it comes back only after both end`() {
        playingFully()
        val first = music.trailerSound()
        val second = music.trailerSound()
        advance(1_000)
        first.end()
        first.end() // twice is once
        advance(2_000)
        assertFalse(player.playing)
        second.end()
        advance(StoreMusic.AFTER_TRAILER_MS)
        assertTrue(player.playing)
    }

    @Test
    fun `a trailer starting during the pause after the last one keeps it silent`() {
        playingFully()
        val first = music.trailerSound()
        advance(StoreMusic.TRAILER_FADE_MS)
        first.end()
        advance(StoreMusic.AFTER_TRAILER_MS / 2)
        val next = music.trailerSound()
        advance(StoreMusic.AFTER_TRAILER_MS + StoreMusic.FADE_IN_MS)
        assertFalse(player.playing)
        next.end()
        advance(StoreMusic.AFTER_TRAILER_MS)
        assertTrue(player.playing)
    }

    @Test
    fun `when another app takes the sound it stops at once and stays silent until the next start`() {
        playingFully()
        player.gaveWay()
        assertFalse(player.playing)
        advance(10_000)
        assertFalse(player.playing)

        music.onStop(changingConfigurations = false)
        start()
        assertTrue(player.playing)
    }

    @Test
    fun `screen off silences it at once, screen on fades it back in`() {
        playingFully()
        music.onScreen(false)
        assertFalse(player.playing)
        music.onScreen(true)
        assertTrue(player.playing)
        assertEquals(0f, player.volume, 0f)
        advance(StoreMusic.FADE_IN_MS)
        assertEquals(full, player.volume, 1e-6f)
    }

    @Test
    fun `switched off it fades out and lets the player go, switched on it plays again`() {
        playingFully()
        set(musicOn, false)
        advance(StoreMusic.SETTING_FADE_MS)
        assertTrue(player.released)

        set(musicOn, true)
        assertEquals("a new player", 2, players.size)
        assertTrue(player.playing)
    }

    @Test
    fun `switched off while silent, the player goes at once`() {
        playingFully()
        music.onStop(changingConfigurations = false)
        set(musicOn, false)
        assertTrue(player.released)
        start()
        assertEquals(1, players.size)
    }

    @Test
    fun `the volume setting applies at once, and 0 stops the player`() {
        playingFully()
        set(volume, 3)
        assertEquals(FadeCurve.userGain(3), player.volume, 1e-6f)
        assertTrue(player.playing)

        set(volume, 0)
        advance(StoreMusic.SETTING_FADE_MS)
        assertFalse(player.playing)
        assertFalse("still on: the player stays", player.released)

        set(volume, 10)
        assertTrue(player.playing)
        advance(StoreMusic.FADE_IN_MS)
        assertEquals(1f, player.volume, 1e-6f)
    }

    @Test
    fun `closing during a trailer fade silences and releases the player before returning`() {
        playingFully()
        val trailer = music.trailerSound()
        music.onStop(changingConfigurations = false)
        assertFalse(player.playing)
        assertEquals(0f, player.volume, 0f)
        music.release()
        trailer.end()
        scope.cancel() // the keeper's onCleared
        assertTrue(player.released)
    }

    @Test
    fun `released while silent, the player goes at once`() {
        playingFully()
        music.onStop(changingConfigurations = false)
        music.release()
        assertTrue(player.released)
    }

    @Test
    fun `released, it lets the player go and never plays again`() {
        playingFully()
        music.release()
        assertTrue(player.released)
        start()
        set(musicOn, false)
        set(musicOn, true)
        advance(5_000)
        assertEquals(1, players.size)
    }
}
