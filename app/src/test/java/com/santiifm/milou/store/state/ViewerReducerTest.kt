package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The game page's media strip and the viewer, as the reducer drives them (research/media.md §11). */
class ViewerReducerTest {
    private var clock = 1_000L

    private fun StoreState.press(b: Button): StoreReducer.Result {
        clock += 400
        return StoreReducer.reduce(this, StoreInput.Press(b, atMs = clock))
    }

    private fun StoreState.go(vararg buttons: Button): StoreState = buttons.fold(this) { s, b -> s.press(b).state }

    private fun StoreState.input(i: StoreInput): StoreState = StoreReducer.reduce(this, i).state

    private fun StoreState.player(e: PlayerEvent, id: String = VIDEO) = StoreReducer.reduce(this, MediaInput.Player(id, e))

    private val StoreState.media: PageMedia get() = (top as Page.GamePage).media

    private val shots = (1..3).map { "https://images.launchbox-app.com/shot$it.png" }
    private val title = "https://images.launchbox-app.com/title.png"

    @Test
    fun `a trailer arriving during a shelf tap keeps the tapped screenshot and supersedes the preview`() {
        val shelf = StoreFixtures.loaded()
        val item = StoreReducer.current(shelf)!!
        val key = item.gameKey!!
        val pictures = MediaInput.PicturesReady(key, GameMedia(shots = shots))
        var state = shelf.input(pictures)
        assertTrue(state.data.media.games.getValue(key).picturesOnly)
        state = state.input(StoreInput.Tap(TapTarget.OpenGame(item.id)))
            .input(MediaInput.Loaded(key, GameMedia(VIDEO, shots)))
            .input(pictures)
            .input(MediaInput.Tap(MediaTap.Tile(0, leavesPage = true, itemId = shots[0])))
        assertEquals(shots[0], state.media.tileId)
        assertEquals(1, state.media.tile)
        assertEquals(VIDEO, state.data.media.games.getValue(key).video)
    }

    /** The featured game's page, its media loaded: the video, three shots, the title screen. */
    private fun page(media: GameMedia = GameMedia(VIDEO, shots, title)): StoreState {
        val s = StoreFixtures.loaded().go(Button.A)
        val page = s.top as Page.GamePage
        return s.input(MediaInput.Loaded(page.item.gameKey!!, media))
    }

    @Test
    fun `a game page loads its media when it opens, and again when it is back on top`() {
        val s = StoreFixtures.loaded()
        val opened = s.press(Button.A)
        val item = (opened.state.top as Page.GamePage).item
        assertTrue(MediaEffect.Load(item.gameKey!!, item.coverName) in opened.effects)
        // X cycles the versions: the same page, nothing to load.
        assertTrue(opened.state.press(Button.X).effects.none { it is MediaEffect })
        val search = opened.state.press(Button.Y)
        assertTrue(search.effects.none { it is MediaEffect })
        val back = search.state.press(Button.B)
        assertTrue(back.state.top is Page.GamePage)
        assertTrue(MediaEffect.Load(item.gameKey!!, item.coverName) in back.effects)
    }

    @Test
    fun `Down from Get enters the strip, Left and Right move along it, Up goes back`() {
        var s = page()
        assertEquals(-1, s.media.tile)
        s = s.go(Button.DOWN)
        assertEquals(0, s.media.tile)
        assertEquals("video:$VIDEO", s.media.tileId)
        s = s.go(Button.RIGHT, Button.RIGHT, Button.RIGHT, Button.RIGHT, Button.RIGHT, Button.RIGHT)
        assertEquals("stops at the title screen", 4, s.media.tile)
        assertEquals(title, s.media.tileId)
        s = s.go(Button.LEFT)
        assertEquals(3, s.media.tile)
        s = s.go(Button.DOWN)
        assertEquals("nothing under the strip", 3, s.media.tile)
        s = s.go(Button.UP)
        assertEquals(-1, s.media.tile)
        assertTrue("still the page", s.top is Page.GamePage)
    }

    @Test
    fun `a shelf's screenshot opens its page's viewer, and B from it goes back to the shelf, not the page`() {
        var s = StoreFixtures.loaded()
        val item = StoreReducer.current(s)!!
        s = s.input(MediaInput.Loaded(item.gameKey!!, GameMedia(VIDEO, shots, title)))
        // The media column beside the shelf: its page opens with the viewer on the tile.
        s = s.input(StoreInput.Tap(TapTarget.OpenGame(item.id))).input(MediaInput.Tap(MediaTap.Tile(2, leavesPage = true)))
        assertEquals(2, s.media.tile)
        assertTrue(s.media.viewer!!.leavesPage)
        s = s.go(Button.RIGHT)
        assertTrue("moving along keeps it", s.media.viewer!!.leavesPage)
        s = s.go(Button.B)
        assertNull("back on the shelf", s.top)
        assertEquals(item.id, StoreReducer.current(s)!!.id)

        // Its close button the same; and a video that ends.
        s = s.input(StoreInput.Tap(TapTarget.OpenGame(item.id))).input(MediaInput.Tap(MediaTap.Tile(1, leavesPage = true)))
        s = s.input(MediaInput.Tap(MediaTap.Close))
        assertNull(s.top)
        s = s.input(StoreInput.Tap(TapTarget.OpenGame(item.id))).input(MediaInput.Tap(MediaTap.Tile(0, leavesPage = true)))
        s = s.player(PlayerEvent.Ended).state
        assertNull(s.top)
    }

    @Test
    fun `the page's own strip's viewer closes back to the page`() {
        var s = page().go(Button.DOWN, Button.RIGHT, Button.A)
        assertFalse(s.media.viewer!!.leavesPage)
        s = s.go(Button.B)
        assertTrue(s.top is Page.GamePage)
        assertNull(s.media.viewer)
        s = page().input(MediaInput.Tap(MediaTap.Tile(1)))
        assertTrue(s.go(Button.B).top is Page.GamePage)
    }

    @Test
    fun `without media, Down from Get does nothing`() {
        val s = page(GameMedia())
        assertEquals(PageMedia(), s.go(Button.DOWN).media)
    }

    @Test
    fun `on the strip, B goes back from the page, and X still cycles the versions`() {
        var s = page().go(Button.DOWN, Button.RIGHT)
        assertEquals(1, s.media.tile)
        val x = s.press(Button.X)
        assertTrue(x.state.top is Page.GamePage)
        s = s.go(Button.B)
        assertTrue(s.stack.isEmpty())
    }

    @Test
    fun `A on a tile opens the viewer on it, and B closes it with the cursor on that tile`() {
        var s = page().go(Button.DOWN, Button.RIGHT, Button.RIGHT)
        s = s.go(Button.A)
        assertTrue(s.media.viewer != null)
        assertEquals(MediaItem.Shot(shots[1]), MediaReducer.viewed(s))
        s = s.go(Button.RIGHT)
        assertEquals(MediaItem.Shot(shots[2]), MediaReducer.viewed(s))
        s = s.go(Button.B)
        assertNull(s.media.viewer)
        assertEquals(3, s.media.tile)
        assertTrue(s.top is Page.GamePage)
    }

    @Test
    fun `the viewer takes every button - L1, R1 and Y never leave it for a tab or Search`() {
        val shot = page().go(Button.DOWN, Button.RIGHT, Button.A)
        for (b in listOf(Button.L1, Button.R1, Button.Y, Button.X, Button.UP, Button.DOWN, Button.SELECT, Button.START)) {
            val after = shot.press(b).state
            assertEquals("$b", Tab.STORE, after.tab)
            assertEquals("$b", shot.stack, after.stack)
        }
    }

    @Test
    fun `Start in the viewer is the viewer's - the settings page doesn't open over it`() {
        val viewer = page().go(Button.DOWN, Button.A)
        val start = viewer.press(Button.START)
        assertNull("no settings over the video", start.state.settings)
        assertEquals(viewer.media, start.state.media)
        assertTrue(start.effects.none { it is SettingsEffect })
        // Closed, Start opens the settings again.
        assertTrue(viewer.go(Button.B).press(Button.START).state.settings != null)
    }

    @Test
    fun `in a video, A pauses and plays, L1 and R1 go 10 s back and on, Y mutes`() {
        var s = page().go(Button.DOWN, Button.A)
        assertEquals(MediaItem.Video(VIDEO), MediaReducer.viewed(s))
        s = s.player(PlayerEvent.Playing).state
        s = s.player(PlayerEvent.Duration(125f)).state
        s = s.player(PlayerEvent.Second(42f)).state
        s = s.go(Button.A)
        assertTrue(s.media.viewer!!.playback.paused)
        s = s.go(Button.A)
        assertFalse(s.media.viewer!!.playback.paused)
        s = s.go(Button.R1)
        assertEquals(Seek(52f, 1), s.media.viewer!!.playback.seek)
        s = s.go(Button.R1, Button.L1)
        assertEquals("presses add up before the player says where it is", Seek(52f, 3), s.media.viewer!!.playback.seek)
        s = s.go(Button.R1, Button.R1, Button.R1, Button.R1, Button.R1, Button.R1, Button.R1, Button.R1)
        assertEquals("not past the end", 125f, s.media.viewer!!.playback.seek!!.to)
        s = s.go(Button.Y)
        assertTrue(s.media.viewer!!.playback.muted)
        s = s.go(Button.Y)
        assertFalse(s.media.viewer!!.playback.muted)
        // L1 from the start stays at 0.
        val start = page().go(Button.DOWN, Button.A).go(Button.L1)
        assertEquals(0f, start.media.viewer!!.playback.seek!!.to)
    }

    @Test
    fun `YouTube's own pause and play show in the store's state`() {
        var s = page().go(Button.DOWN, Button.A).player(PlayerEvent.Playing).state
        s = s.player(PlayerEvent.Paused).state
        assertTrue(s.media.viewer!!.playback.paused)
        s = s.player(PlayerEvent.Playing).state
        assertFalse(s.media.viewer!!.playback.paused)
    }

    @Test
    fun `the video's end returns to its tile`() {
        var s = page().go(Button.DOWN, Button.A).player(PlayerEvent.Playing).state
        s = s.player(PlayerEvent.Ended).state
        assertNull(s.media.viewer)
        assertEquals(0, s.media.tile)
        assertEquals("video:$VIDEO", s.media.tileId)
    }

    @Test
    fun `a gone video skips to the next item, leaves the strip and is stored`() {
        val s = page().go(Button.DOWN, Button.A)
        val r = s.player(PlayerEvent.Error(gone = true))
        assertEquals(listOf<Effect>(MediaEffect.VideoGone(VIDEO)), r.effects)
        assertEquals(MediaItem.Shot(shots[0]), MediaReducer.viewed(r.state))
        assertTrue(VIDEO in r.state.data.media.deadVideos)
        assertTrue(MediaStrip.items(r.state.data, (r.state.top as Page.GamePage).item.gameKey).none { it is MediaItem.Video })
        assertFalse("a picture has no sound", r.state.media.viewer!!.playback.started)
    }

    @Test
    fun `an error that isn't the video's skips it for now, without storing it`() {
        val r = page().go(Button.DOWN, Button.A).player(PlayerEvent.Error(gone = false))
        assertTrue(r.effects.none { it is MediaEffect.VideoGone })
        assertEquals(MediaItem.Shot(shots[0]), MediaReducer.viewed(r.state))
        val stalled = page().go(Button.DOWN, Button.A).player(PlayerEvent.Stalled)
        assertTrue(stalled.effects.none { it is MediaEffect.VideoGone })
        assertEquals(MediaItem.Shot(shots[0]), MediaReducer.viewed(stalled.state))
    }

    @Test
    fun `a video alone that fails closes the viewer, and the cursor goes back to Get`() {
        val s = page(GameMedia(VIDEO)).go(Button.DOWN, Button.A).player(PlayerEvent.Error(gone = true)).state
        assertEquals(PageMedia(), s.media)
    }

    @Test
    fun `a longplay starts at a tenth of its length, three minutes in at most, once`() {
        var s = page().go(Button.DOWN, Button.A).player(PlayerEvent.Playing).state
        s = s.player(PlayerEvent.Duration(1_000f)).state
        assertEquals(Seek(100f, 1), s.media.viewer!!.playback.seek)
        s = s.player(PlayerEvent.Paused).state.player(PlayerEvent.Playing).state.player(PlayerEvent.Duration(1_000f)).state
        assertEquals("the player says its length at every PLAYING", Seek(100f, 1), s.media.viewer!!.playback.seek)

        val hours = page().go(Button.DOWN, Button.A).player(PlayerEvent.Playing).state.player(PlayerEvent.Duration(5 * 3_600f)).state
        assertEquals(180f, hours.media.viewer!!.playback.seek!!.to)

        val trailer = page().go(Button.DOWN, Button.A).player(PlayerEvent.Playing).state.player(PlayerEvent.Duration(600f)).state
        assertNull("600 s is still a trailer", trailer.media.viewer!!.playback.seek)
    }

    @Test
    fun `leaving the video lets its player go, coming back goes on from where it was`() {
        var s = page().go(Button.DOWN, Button.A).player(PlayerEvent.Playing).state.player(PlayerEvent.Second(30f)).state
        s = s.go(Button.RIGHT)
        val away = s.media.viewer!!.playback
        assertFalse(away.started)
        assertEquals(30f, away.at)
        assertTrue("a picture: no audible video", !MediaReducer.audible(s))
        // The let-go player's last words count for nothing.
        assertEquals(s, s.player(PlayerEvent.Paused).state)
        s = s.go(Button.LEFT)
        assertEquals(MediaItem.Video(VIDEO), MediaReducer.viewed(s))
        assertEquals(30f, s.media.viewer!!.playback.at)
        assertNull(s.media.viewer!!.playback.seek)
    }

    @Test
    fun `a video is audible from when the viewer shows it until it is muted, ends or the viewer closes and a pause keeps it`() {
        var s = page().go(Button.DOWN, Button.A)
        assertTrue("loading: the music already gives way, before the WebView takes the audio focus", MediaReducer.audible(s))
        s = s.player(PlayerEvent.Playing).state
        assertTrue(MediaReducer.audible(s))
        s = s.go(Button.A).player(PlayerEvent.Paused).state
        assertTrue("a pause keeps the music waiting", MediaReducer.audible(s))
        s = s.go(Button.Y)
        assertFalse(MediaReducer.audible(s))
        s = s.go(Button.Y)
        assertTrue(MediaReducer.audible(s))
        assertFalse(MediaReducer.audible(s.go(Button.B)))
        assertFalse(MediaReducer.audible(s.player(PlayerEvent.Ended).state))
    }

    @Test
    fun `taps - a tile opens the viewer on it, the bottom screen's buttons are the pad's`() {
        var s = page()
        s = s.input(MediaInput.Tap(MediaTap.Tile(2)))
        assertEquals(MediaItem.Shot(shots[1]), MediaReducer.viewed(s))
        s = s.input(MediaInput.Tap(MediaTap.Tile(0))).player(PlayerEvent.Playing).state.player(PlayerEvent.Second(20f)).state
        assertEquals(MediaItem.Video(VIDEO), MediaReducer.viewed(s))
        s = s.input(MediaInput.Tap(MediaTap.PlayPause))
        assertTrue(s.media.viewer!!.playback.paused)
        s = s.input(MediaInput.Tap(MediaTap.SeekForward))
        assertEquals(30f, s.media.viewer!!.playback.seek!!.to)
        s = s.input(MediaInput.Tap(MediaTap.SeekBack))
        assertEquals(20f, s.media.viewer!!.playback.seek!!.to)
        s = s.input(MediaInput.Tap(MediaTap.Mute))
        assertTrue(s.media.viewer!!.playback.muted)
        s = s.input(MediaInput.Tap(MediaTap.Close))
        assertNull(s.media.viewer)
        assertEquals(0, s.media.tile)
    }

    @Test
    fun `a picture that doesn't load leaves the strip, the cursor stays on its item or takes the next`() {
        var s = page().go(Button.DOWN, Button.RIGHT, Button.RIGHT) // shots[1]
        s = s.input(MediaInput.ImageFailed(shots[0]))
        assertEquals(1, s.media.tile)
        assertEquals("on its item", shots[1], s.media.tileId)
        s = s.input(MediaInput.ImageFailed(shots[1]))
        assertEquals("the next one", shots[2], s.media.tileId)
        s = s.go(Button.A).input(MediaInput.ImageFailed(shots[2]))
        assertEquals("the viewer goes on to the title screen", MediaItem.Shot(title, title = true), MediaReducer.viewed(s))
    }

    @Test
    fun `the strip is the video, at most six gameplay shots, then the title screen`() {
        val eight = (1..8).map { "https://images.launchbox-app.com/s$it.png" }
        val s = page(GameMedia(VIDEO, eight, title))
        val items = MediaStrip.items(s.data, (s.top as Page.GamePage).item.gameKey)
        assertEquals(listOf(MediaItem.Video(VIDEO)) + eight.take(6).map { MediaItem.Shot(it) } + MediaItem.Shot(title, true), items)
    }

    @Test
    fun `the page's media come again and the cursor stays on its item`() {
        var s = page().go(Button.DOWN, Button.RIGHT, Button.RIGHT)
        val key = (s.top as Page.GamePage).item.gameKey!!
        s = s.input(MediaInput.Loaded(key, GameMedia(null, shots, title)))
        assertEquals(1, s.media.tile)
        assertEquals(shots[1], s.media.tileId)
        s = s.input(MediaInput.Loaded(key, null))
        assertEquals("nothing left: back on Get", PageMedia(), s.media)
    }

    @Test
    fun `another game's page doesn't share the strip's cursor`() {
        val s = page().go(Button.DOWN, Button.RIGHT)
        val other = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Super Metroid"))
        val opened = StoreReducer.open(s, other).state
        assertEquals(PageMedia(), (opened.top as Page.GamePage).media)
    }

    private companion object {
        const val VIDEO = "pFKpyScxv0k"
    }
}
