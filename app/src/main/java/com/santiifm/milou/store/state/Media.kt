package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.GameKey

/**
 * A game's media for its page's strip (research/media.md §11), as [com.santiifm.milou.store.effects.StoreMediaSource]
 * found it: from the media index (LaunchBox), with libretro's snap and title screen for games it has few pictures of.
 */
data class GameMedia(
    /** A YouTube id, only when it can be offered now (a validated network, and YouTube says it still plays embedded). */
    val video: String? = null,
    /** Gameplay screenshots, URLs, North American and region-free ones first. */
    val shots: List<String> = emptyList(),
    /** The title screen. */
    val titleShot: String? = null,
    /** Shelf pictures are ready, but the selected game's trailer still needs its normal availability check. */
    val picturesOnly: Boolean = false,
    val videoPreview: String? = null,
)

/** Something on a game page's media strip, and in the viewer. */
sealed interface MediaItem {
    /** Stable while the page is open, so the cursor stays on its item when the strip changes. */
    val id: String

    /** The picture its tile shows: a video's YouTube thumbnail, a screenshot itself. */
    val image: String

    data class Video(val videoId: String, val preview: String? = null) : MediaItem {
        override val id: String get() = "video:$videoId"
        override val image: String get() = preview ?: thumbnail(videoId)
    }

    /** A screenshot: gameplay, or the title screen ([title]). */
    data class Shot(val url: String, val title: Boolean = false) : MediaItem {
        override val id: String get() = url
        override val image: String get() = url
    }

    companion object {
        /** YouTube's 320 x 180 thumbnail: the video tile (128 x 72 dp, over YouTube's 120 x 70 px minimum). */
        fun thumbnail(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"
    }
}

/** What the store knows of the game pages' media: per game, and what didn't load or play while the store is open. */
data class MediaData(
    /** Per game, once its page has opened; a game with nothing to show has an empty [GameMedia]. */
    val games: Map<GameKey, GameMedia> = emptyMap(),
    /** Pictures that didn't load (gone, or not cached while offline): left out, never shown broken. */
    val failed: Set<String> = emptySet(),
    /** Videos the player couldn't play: left out (the gone ones are also stored, and never offered again). */
    val deadVideos: Set<String> = emptySet(),
)

/** A game page's media strip, in order: the video, up to [MAX_SHOTS] gameplay shots, the title screen. */
object MediaStrip {
    const val MAX_SHOTS = 6

    fun items(data: StoreData, key: GameKey?): List<MediaItem> {
        val media = key?.let { data.media.games[it] } ?: return emptyList()
        val items = buildList {
            media.video?.takeIf { it !in data.media.deadVideos }?.let { add(MediaItem.Video(it, media.videoPreview)) }
            media.shots.take(MAX_SHOTS).forEach { add(MediaItem.Shot(it)) }
            media.titleShot?.let { add(MediaItem.Shot(it, title = true)) }
        }
        return items.filter { it.image !in data.media.failed }.distinctBy { it.id }
    }
}

/** Where a game page's cursor is: on Get ([tile] -1) or a tile of its media strip; and the viewer, when it is open. */
data class PageMedia(
    val tile: Int = -1,
    /** The tile's item ([MediaItem.id]), so the cursor stays on it when the strip changes. */
    val tileId: String? = null,
    /** The viewer, the whole top screen, showing the tile's item; null when closed. */
    val viewer: Viewer? = null,
) {
    val onStrip: Boolean get() = tile >= 0
}

/**
 * The open viewer: the video's playback, kept while the viewer shows the pictures next to it. [leavesPage]: it was
 * opened from a shelf's media, so closing it closes the page under it too (back where the tap was, not the page).
 */
data class Viewer(val playback: VideoPlayback = VideoPlayback(), val leavesPage: Boolean = false)

/**
 * A video's playback as the store wants it and as the player last said. The player view follows [paused], [muted]
 * and [seek]; the player's events (A, YouTube's own controls) come back as [MediaInput.Player].
 */
data class VideoPlayback(
    /** A pause (A, a tap, or YouTube's own button). */
    val paused: Boolean = false,
    /** Y. */
    val muted: Boolean = false,
    /** The player has said PLAYING since it was made: the video is under way (and heard unless [muted]). */
    val started: Boolean = false,
    /** Where it is, in whole seconds, and how long it is (0 until the player says). */
    val at: Float = 0f,
    val duration: Float = 0f,
    /** A jump the player owes. */
    val seek: Seek? = null,
    /** Whether a long video's start was decided yet (once, when its length first comes). */
    val startDecided: Boolean = false,
)

/** A jump to [to] seconds; [n] tells two jumps to the same place apart. */
data class Seek(val to: Float, val n: Int)

/** What the player says about [MediaInput.Player.videoId]. */
sealed interface PlayerEvent {
    data object Playing : PlayerEvent
    data object Paused : PlayerEvent
    data object Ended : PlayerEvent

    /** Any error; [gone]: the video itself is (deleted, private, not embeddable), not the WebView. */
    data class Error(val gone: Boolean) : PlayerEvent

    /** The player wasn't ready in time (no network, or a WebView that can't run it). */
    data object Stalled : PlayerEvent

    data class Duration(val seconds: Float) : PlayerEvent

    /** Where the video is, in whole seconds. */
    data class Second(val seconds: Float) : PlayerEvent
}

/** A tap on the media strip (top screen) or the viewer's controls (bottom screen). */
sealed interface MediaTap {
    /**
     * A tile of the strip: shows it in the viewer. [leavesPage]: a tile of the media beside a shelf, whose page opened
     * only to show it: closing the viewer goes back to the shelf ([Viewer.leavesPage]).
     */
    data class Tile(val index: Int, val leavesPage: Boolean = false, val itemId: String? = null) : MediaTap

    data object PlayPause : MediaTap

    /** 10 s back (L1). */
    data object SeekBack : MediaTap

    /** 10 s on (R1). */
    data object SeekForward : MediaTap

    data object Mute : MediaTap
    data object Close : MediaTap
}

/** The media strip's and the viewer's inputs. */
sealed interface MediaInput : StoreInput {
    data class PicturesReady(val key: GameKey, val pictures: GameMedia) : MediaInput

    /** [key]'s media came (or came again, after a media index import); null: it has none. */
    data class Loaded(val key: GameKey, val media: GameMedia?) : MediaInput

    /** A picture didn't load: its tile goes. */
    data class ImageFailed(val url: String) : MediaInput

    data class Player(val videoId: String, val event: PlayerEvent) : MediaInput

    data class Tap(val target: MediaTap) : MediaInput
}

/** The media strip's work. */
sealed interface MediaEffect : Effect {
    /** A game page opened: its media now (the strip shows what it had meanwhile). */
    data class Load(val key: GameKey, val coverName: String) : MediaEffect

    /** The player found [videoId] gone: it is never offered again. */
    data class VideoGone(val videoId: String) : MediaEffect
}
