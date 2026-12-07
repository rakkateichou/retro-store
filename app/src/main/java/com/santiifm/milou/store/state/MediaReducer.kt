package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.StoreReducer.Result
import kotlin.math.min

/**
 * The game page's media strip and viewer, as part of [StoreReducer] (pure). On a game page, Down from Get enters
 * the strip, Left/Right move along it, Up goes back to Get, A opens the tile in the viewer. The viewer is the whole
 * top screen and takes every button: A play/pause, L1/R1 10 s back/on, Left/Right the item before/after, Y mute, B
 * close (the cursor stays on the item's tile). A video plays only when A opens it, never by itself. The player's
 * events come back as [MediaInput.Player]: its end closes the viewer, and any error goes on to the next item (a gone
 * video is stored, never offered again).
 */
internal object MediaReducer {
    /** L1/R1 in a video. */
    const val SEEK_S = 10f

    /** A video longer than this is a longplay or a walkthrough: it starts a little way in, past the boot logos. */
    const val LONGPLAY_S = 600f
    const val LONGPLAY_SHARE = 0.10f
    const val LONGPLAY_START_MAX_S = 180f

    fun items(state: StoreState, page: Page.GamePage): List<MediaItem> = MediaStrip.items(state.data, page.item.gameKey)

    /** The item the viewer shows, or null when it is closed. */
    fun viewed(state: StoreState): MediaItem? {
        val page = state.gamePage ?: return null
        if (page.media.viewer == null) return null
        return items(state, page).getOrNull(page.media.tile)
    }

    /**
     * A video is in the viewer with its sound on: the store's music waits for it (a pause keeps it waiting). From the
     * moment the viewer shows it, not its first PLAYING: the WebView takes the audio focus as its sound starts, before
     * the player's PLAYING gets here, and music still holding the focus then would take that for another app's.
     */
    fun audible(state: StoreState): Boolean {
        val playback = state.gamePage?.media?.viewer?.playback ?: return false
        return viewed(state) is MediaItem.Video && !playback.muted
    }

    /** A game page came on top (opened, or uncovered): its media load again. */
    fun opened(before: StoreState, after: StoreState): List<Effect> {
        val page = after.gamePage ?: return emptyList()
        // The same page still on top (a version cycled, the strip moved): nothing new to load.
        if (before.gamePage?.item?.id == page.item.id) return emptyList()
        val key = page.item.gameKey ?: return emptyList()
        return listOf(MediaEffect.Load(key, page.item.coverName))
    }

    // ---------- buttons ----------

    /** A press on a game page that the strip or the viewer takes; null: the page's own (Get, X, B, the tabs). */
    fun press(state: StoreState, page: Page.GamePage, b: Button): Result? {
        val m = page.media
        val items = items(state, page)
        if (m.viewer != null) return viewerPress(state, page, m.viewer, items, b)
        if (m.onStrip) {
            return when (b) {
                Button.LEFT -> Result(toTile(state, page, items, m.tile - 1))
                Button.RIGHT -> Result(toTile(state, page, items, m.tile + 1))
                Button.UP -> Result(with(state, page, PageMedia()))
                Button.DOWN -> Result(state)
                Button.A -> Result(view(state, page, items, m.tile))
                else -> null
            }
        }
        return if (b == Button.DOWN && items.isNotEmpty()) Result(toTile(state, page, items, 0)) else null
    }

    private fun viewerPress(state: StoreState, page: Page.GamePage, viewer: Viewer, items: List<MediaItem>, b: Button): Result {
        val video = items.getOrNull(page.media.tile) is MediaItem.Video
        val p = viewer.playback
        return when (b) {
            Button.B -> close(state, page)
            Button.LEFT -> Result(view(state, page, items, page.media.tile - 1))
            Button.RIGHT -> Result(view(state, page, items, page.media.tile + 1))
            Button.A -> if (video) Result(play(state, page, p.copy(paused = !p.paused))) else Result(state)
            Button.L1 -> if (video) Result(play(state, page, seekBy(p, -SEEK_S))) else Result(state)
            Button.R1 -> if (video) Result(play(state, page, seekBy(p, SEEK_S))) else Result(state)
            Button.Y -> if (video) Result(play(state, page, p.copy(muted = !p.muted))) else Result(state)
            // Nothing else: the viewer has the whole screen (no tabs, no search under it).
            else -> Result(state)
        }
    }

    private fun seekBy(p: VideoPlayback, by: Float): VideoPlayback {
        val end = if (p.duration > 0f) p.duration else Float.MAX_VALUE
        val to = (p.at + by).coerceIn(0f, end)
        return p.copy(at = to, seek = Seek(to, (p.seek?.n ?: 0) + 1))
    }

    // ---------- taps ----------

    private fun tap(state: StoreState, t: MediaTap): Result {
        val page = state.gamePage ?: return Result(state)
        val items = items(state, page)
        val button = when (t) {
            is MediaTap.Tile -> {
                val index = t.itemId?.let { id -> items.indexOfFirst { it.id == id } } ?: t.index
                return if (index in items.indices) Result(view(state, page, items, index, t.leavesPage)) else Result(state)
            }
            MediaTap.PlayPause -> Button.A
            MediaTap.SeekBack -> Button.L1
            MediaTap.SeekForward -> Button.R1
            MediaTap.Mute -> Button.Y
            MediaTap.Close -> Button.B
        }
        val viewer = page.media.viewer ?: return Result(state)
        return viewerPress(state, page, viewer, items, button)
    }

    // ---------- inputs ----------

    fun reduce(state: StoreState, input: MediaInput): Result = when (input) {
        is MediaInput.PicturesReady -> {
            val existing = state.data.media.games[input.key]
            val pictures = input.pictures
            if (existing != null && existing != GameMedia()) Result(state)
            else if (pictures.shots.isEmpty() && pictures.titleShot == null) Result(state)
            else storeMedia(state, input.key, pictures.copy(picturesOnly = true))
        }
        is MediaInput.Loaded -> {
            val preview = state.data.media.games[input.key]?.takeIf { it.picturesOnly }
            storeMedia(state, input.key, input.media ?: preview ?: GameMedia())
        }
        is MediaInput.ImageFailed -> {
            val media = state.data.media
            if (input.url in media.failed) Result(state)
            else Result(settle(state.copy(data = state.data.copy(media = media.copy(failed = media.failed + input.url)))))
        }
        is MediaInput.Player -> player(state, input.videoId, input.event)
        is MediaInput.Tap -> tap(state, input.target)
    }

    private fun storeMedia(state: StoreState, key: GameKey, value: GameMedia): Result {
        val media = state.data.media
        val updated = media.copy(games = media.games + (key to value))
        return Result(settle(state.copy(data = state.data.copy(media = updated))))
    }

    private fun player(state: StoreState, videoId: String, event: PlayerEvent): Result {
        val page = state.gamePage ?: return Result(state)
        val viewer = page.media.viewer ?: return Result(state)
        // A player let go of (the viewer moved on) may still have something to say: only the one on show counts.
        if ((viewed(state) as? MediaItem.Video)?.videoId != videoId) return Result(state)
        val p = viewer.playback
        return when (event) {
            PlayerEvent.Playing -> Result(play(state, page, p.copy(started = true, paused = false)))
            PlayerEvent.Paused -> Result(play(state, page, p.copy(paused = true)))
            PlayerEvent.Ended -> close(state, page)
            is PlayerEvent.Error -> {
                // On to the next item: the video leaves the strip, and the viewer shows what comes after it.
                val media = state.data.media
                val dead = state.copy(data = state.data.copy(media = media.copy(deadVideos = media.deadVideos + videoId)))
                Result(settle(dead), if (event.gone) listOf(MediaEffect.VideoGone(videoId)) else emptyList())
            }
            PlayerEvent.Stalled -> {
                val media = state.data.media
                Result(settle(state.copy(data = state.data.copy(media = media.copy(deadVideos = media.deadVideos + videoId)))))
            }
            is PlayerEvent.Duration -> {
                if (p.startDecided) return Result(play(state, page, p.copy(duration = event.seconds)))
                val decided = p.copy(duration = event.seconds, startDecided = true)
                Result(play(state, page, if (event.seconds > LONGPLAY_S && p.at < 1f) longplayStart(decided) else decided))
            }
            is PlayerEvent.Second -> Result(play(state, page, p.copy(at = event.seconds)))
        }
    }

    /** A longplay starts at a tenth of its length, at most three minutes in. */
    private fun longplayStart(p: VideoPlayback): VideoPlayback {
        val to = min(p.duration * LONGPLAY_SHARE, LONGPLAY_START_MAX_S)
        return p.copy(at = to, seek = Seek(to, (p.seek?.n ?: 0) + 1))
    }

    // ---------- moves ----------

    private fun with(state: StoreState, page: Page.GamePage, media: PageMedia): StoreState =
        StoreReducer.replaceTop(state, page.copy(media = media))

    private fun toTile(state: StoreState, page: Page.GamePage, items: List<MediaItem>, index: Int): StoreState {
        if (items.isEmpty()) return state
        val i = index.coerceIn(0, items.size - 1)
        return with(state, page, page.media.copy(tile = i, tileId = items[i].id))
    }

    /**
     * The viewer on [index] (opened on it, or moved there from another item). Leaving the video lets its player go:
     * coming back makes a new one, which goes on from where the video was.
     */
    private fun view(state: StoreState, page: Page.GamePage, items: List<MediaItem>, index: Int, leavesPage: Boolean = false): StoreState {
        if (index !in items.indices) return state
        val viewer = page.media.viewer
        val playback = when {
            viewer == null -> VideoPlayback()
            index == page.media.tile -> viewer.playback
            else -> viewer.playback.copy(started = false, paused = false, seek = null)
        }
        return with(state, page, PageMedia(index, items[index].id, Viewer(playback, viewer?.leavesPage ?: leavesPage)))
    }

    private fun play(state: StoreState, page: Page.GamePage, playback: VideoPlayback): StoreState =
        with(state, page, page.media.copy(viewer = page.media.viewer?.copy(playback = playback) ?: Viewer(playback)))

    /**
     * The viewer closes; the cursor stays on the item's tile. Opened from a shelf's media ([Viewer.leavesPage]), the
     * page goes too: back to the shelf, as B on the page would.
     */
    private fun close(state: StoreState, page: Page.GamePage): Result {
        val closed = with(state, page, page.media.copy(viewer = null))
        return if (page.media.viewer?.leavesPage == true) StoreReducer.reduce(closed, StoreInput.Press(Button.B)) else Result(closed)
    }

    /**
     * Every game page's strip cursor and viewer after its items changed: on its item if it is still there; else on
     * the item now in its place (the next one), or the last; with no items left, the viewer closes and the cursor
     * goes back to Get.
     */
    fun settle(state: StoreState): StoreState {
        if (state.stack.none { it is Page.GamePage && it.media != PageMedia() }) return state
        val stack = state.stack.map { p ->
            if (p !is Page.GamePage || p.media == PageMedia()) return@map p
            val items = items(state, p)
            val m = p.media
            if (items.isEmpty()) return@map p.copy(media = PageMedia())
            val at = m.tileId?.let { id -> items.indexOfFirst { it.id == id } } ?: -1
            if (at >= 0) return@map p.copy(media = m.copy(tile = at))
            val i = m.tile.coerceIn(0, items.size - 1)
            val playback = m.viewer?.playback?.copy(started = false, paused = false, seek = null)
            p.copy(media = PageMedia(i, items[i].id, playback?.let { Viewer(it) }))
        }
        return state.copy(stack = stack)
    }
}
