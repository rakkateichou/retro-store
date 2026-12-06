package com.santiifm.milou.store.media

import android.os.Looper
import androidx.activity.ComponentActivity
import com.santiifm.milou.store.audio.FadeCurve
import com.santiifm.milou.store.audio.StoreMusic
import com.santiifm.milou.store.audio.StoreMusicTest.FakePlayer
import com.santiifm.milou.store.audio.TrailerHold
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The store's music and a game's video: the music fades out once the video plays with sound and comes back when it
 * stops being heard (muted, ended, gone, closed, or the viewer moved to a picture). The store's real reducer and
 * [StoreMusic] over a fake player, on virtual time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MusicDuckTest {
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val outro = TestScope(UnconfinedTestDispatcher(scope.testScheduler))
    private val players = mutableListOf<FakePlayer>()
    private val music = StoreMusic(MutableStateFlow(true), MutableStateFlow(7), scope, { scope.testScheduler.currentTime }, outro) { gaveWay ->
        FakePlayer(gaveWay).also { players += it }
    }
    private val player get() = players.last()
    private val full = FadeCurve.userGain(7)
    private val state = MutableStateFlow(StoreState())
    private val duck = MusicDuck { music.trailerSound() }
    private var clock = 1_000L

    @After
    fun tearDown() {
        scope.cancel()
        outro.cancel()
    }

    private fun advance(ms: Long) {
        scope.testScheduler.advanceTimeBy(ms)
        scope.testScheduler.runCurrent()
    }

    private fun press(vararg buttons: Button) = buttons.forEach {
        clock += 400
        set(StoreReducer.reduce(state.value, StoreInput.Press(it, atMs = clock)).state)
    }

    private fun input(i: StoreInput) = set(StoreReducer.reduce(state.value, i).state)

    private fun player(e: PlayerEvent) = input(MediaInput.Player(VIDEO, e))

    private fun set(s: StoreState) {
        state.value = s
        scope.runCurrent()
    }

    /** The music playing fully, the store on the featured game's page with its video and two shots, the duck following. */
    private fun onPage() {
        music.onStart(otherAppPlaying = false, screenOn = true)
        advance(StoreMusic.FADE_IN_MS)
        assertEquals(full, player.volume, 1e-6f)
        set(StoreFixtures.loaded())
        press(Button.A)
        val key = (state.value.top as Page.GamePage).item.gameKey!!
        input(MediaInput.Loaded(key, GameMedia(VIDEO, listOf(SHOT, SHOT2), null)))
        scope.launch { duck.follow(state) }
    }

    private fun silentAfterFade() {
        advance(StoreMusic.TRAILER_FADE_MS)
        assertFalse("the music gave way to the video", player.playing)
    }

    private fun backAfterPause() {
        advance(StoreMusic.AFTER_TRAILER_MS - 1)
        assertFalse("a moment's quiet first", player.playing)
        advance(1)
        assertTrue("the music is back", player.playing)
    }

    @Test
    fun `the music fades out as soon as the viewer shows the video, before its first PLAYING`() {
        onPage()
        press(Button.DOWN, Button.A)
        silentAfterFade()
        player(PlayerEvent.Playing)
        advance(10_000)
        assertFalse(player.playing)
        assertTrue(duck.holding)
    }

    @Test
    fun `the video taking the audio focus before its PLAYING comes isn't another app - the music comes back after it`() {
        onPage()
        press(Button.DOWN, Button.A)
        // The Thor's order: the WebView asks for the audio focus as its sound starts; the music's player hears it as a
        // loss before the player's PLAYING has come through the page's script.
        player.gaveWay()
        player(PlayerEvent.Playing)
        silentAfterFade()
        press(Button.B)
        backAfterPause()
    }

    @Test
    fun `a pause keeps the music away, a mute brings it back, unmuting sends it away again`() {
        onPage()
        press(Button.DOWN, Button.A)
        player(PlayerEvent.Playing)
        silentAfterFade()
        press(Button.A)
        player(PlayerEvent.Paused)
        advance(10_000)
        assertFalse("paused: still the video's", player.playing)
        press(Button.Y)
        backAfterPause()
        press(Button.Y)
        silentAfterFade()
        assertTrue(duck.holding)
    }

    /** The video playing with sound, the music gone; then [end], and the music comes back. */
    private fun comesBackAfter(end: () -> Unit) {
        onPage()
        press(Button.DOWN, Button.A)
        player(PlayerEvent.Playing)
        silentAfterFade()
        end()
        backAfterPause()
        assertFalse(duck.holding)
    }

    @Test
    fun `the music comes back when the video ends`() = comesBackAfter { player(PlayerEvent.Ended) }

    @Test
    fun `the music comes back when the video fails`() = comesBackAfter { player(PlayerEvent.Error(gone = false)) }

    @Test
    fun `the music comes back when the video is gone`() = comesBackAfter { player(PlayerEvent.Error(gone = true)) }

    @Test
    fun `the music comes back when the viewer closes`() = comesBackAfter { press(Button.B) }

    @Test
    fun `the music comes back when the viewer moves on to a picture`() = comesBackAfter { press(Button.RIGHT) }

    @Test
    fun `a picture in the viewer never stops the music`() {
        onPage()
        press(Button.DOWN, Button.RIGHT, Button.A)
        advance(10_000)
        assertTrue(player.playing)
        assertFalse(duck.holding)
    }

    @Test
    fun `the store's activity lets the hold go when it is destroyed`() {
        var holds = 0
        var ended = 0
        val flow = MutableStateFlow(StoreState())
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val attached = MusicDuck.attach(activity.get(), flow) { holds++; TrailerHold { ended++ } }
        val s = StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Press(Button.A, atMs = 1_400)).state
        val key = (s.top as Page.GamePage).item.gameKey!!
        var on = StoreReducer.reduce(s, MediaInput.Loaded(key, GameMedia(VIDEO, emptyList(), null))).state
        on = StoreReducer.reduce(on, StoreInput.Press(Button.DOWN, atMs = 1_800)).state
        on = StoreReducer.reduce(on, StoreInput.Press(Button.A, atMs = 2_200)).state
        on = StoreReducer.reduce(on, MediaInput.Player(VIDEO, PlayerEvent.Playing)).state
        flow.value = on
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, holds)
        assertTrue(attached.holding)
        activity.destroy()
        assertEquals("ended with the activity", 1, ended)
        assertFalse(attached.holding)
    }

    private companion object {
        const val VIDEO = "pFKpyScxv0k"
        const val SHOT = "https://images.launchbox-app.com/a.png"
        const val SHOT2 = "https://images.launchbox-app.com/b.png"
    }
}
