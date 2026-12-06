package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaStrip
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.TapTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The store controller runs the media strip's effects: a game page's media when it opens, and after an import. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MediaEffectsTest {
    private class FakeMedia : StoreMediaSource {
        val of = HashMap<GameKey, GameMedia>()
        val asked = ArrayList<String>()
        val gone = ArrayList<String>()
        val changeFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        var broken = false

        override suspend fun media(key: GameKey, coverName: String): GameMedia? {
            asked += coverName
            if (broken) error("the media index can't be read")
            return of[key]
        }

        override suspend fun videoGone(videoId: String) {
            gone += videoId
        }

        // Like Room's: once at the start, then at each change.
        override val changes = changeFlow.onStart { emit(Unit) }
    }

    private val media = FakeMedia()
    private var state = StoreState()

    private fun TestScope.controller(): StoreController {
        lateinit var c: StoreController
        c = StoreController(FakeBackend(), backgroundScope, { state }, { input ->
            val r = StoreReducer.reduce(state, input)
            state = r.state
            r.effects.forEach(c::run)
        }, mediaSource = media)
        c.start()
        runCurrent()
        return c
    }

    private fun TestScope.send(c: StoreController, input: StoreInput) {
        val r = StoreReducer.reduce(state, input)
        state = r.state
        r.effects.forEach(c::run)
        runCurrent()
    }

    private fun strip() = MediaStrip.items(state.data, LOCOROCO.gameKey)

    @Test
    fun `a game page's media come when it opens`() = runTest {
        val c = controller()
        assertTrue("nothing asked at the start", media.asked.isEmpty())
        media.of[LOCOROCO.gameKey!!] = GameMedia("pFKpyScxv0k", listOf(SHOT), null)
        state = StoreFixtures.loaded()
        send(c, StoreInput.Tap(TapTarget.ShelfItem("FEATURED:Featured", LOCOROCO.id)))
        assertEquals(listOf(LOCOROCO.coverName), media.asked)
        assertEquals(listOf(MediaItem.Video("pFKpyScxv0k"), MediaItem.Shot(SHOT)), strip())
    }

    @Test
    fun `an import while the page is open fills its strip, once for a burst`() = runTest {
        val c = controller()
        state = StoreFixtures.loaded()
        send(c, StoreInput.Tap(TapTarget.ShelfItem("FEATURED:Featured", LOCOROCO.id)))
        assertTrue(strip().isEmpty())
        media.of[LOCOROCO.gameKey!!] = GameMedia(null, listOf(SHOT), null)
        repeat(5) { media.changeFlow.tryEmit(Unit) }
        runCurrent()
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals(listOf(MediaItem.Shot(SHOT)), strip())
        assertEquals("the open, then the burst: its first and its last", 3, media.asked.size)
    }

    @Test
    fun `a lookup that fails counts as no media, so the game's box art shows instead of nothing`() = runTest {
        val c = controller()
        state = StoreFixtures.loaded()
        media.broken = true
        send(c, StoreInput.Tap(TapTarget.ShelfItem("FEATURED:Featured", LOCOROCO.id)))
        assertEquals(listOf(LOCOROCO.coverName), media.asked)
        assertEquals(GameMedia(), state.data.media.games[LOCOROCO.gameKey!!])
    }

    @Test
    fun `a video found gone is passed on`() = runTest {
        val c = controller()
        state = StoreFixtures.loaded()
        media.of[LOCOROCO.gameKey!!] = GameMedia("pFKpyScxv0k", listOf(SHOT), null)
        send(c, StoreInput.Tap(TapTarget.ShelfItem("FEATURED:Featured", LOCOROCO.id)))
        send(c, StoreInput.Press(Button.DOWN, atMs = 10_000))
        send(c, StoreInput.Press(Button.A, atMs = 10_400))
        send(c, MediaInput.Player("pFKpyScxv0k", PlayerEvent.Error(gone = true)))
        assertEquals(listOf("pFKpyScxv0k"), media.gone)
    }

    private companion object {
        val LOCOROCO = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco"))
        const val SHOT = "https://images.launchbox-app.com/a.png"
    }
}
