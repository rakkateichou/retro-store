package com.santiifm.milou.store.meta

import com.santiifm.milou.store.abandonware.AbandonwareCatalog
import com.santiifm.milou.store.abandonware.AbandonwarePages
import com.santiifm.milou.data.library.CoverRepository
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.store.effects.StoreMediaSource
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.MediaMeta
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaStrip
import com.santiifm.milou.store.steam.SteamLibrary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: a game page's media strip from the media index (`game_meta`, LaunchBox's pictures and video): its video
 * when [VideoCheck] says it can be offered now, its gameplay shots and title screen, and libretro's snap and title
 * screen for games LaunchBox has fewer than two pictures of ([MediaPick]).
 *
 * Nothing at all for a console whose media index isn't there: until the index is published (its fetch is a 404) or
 * while it was never fetched, the strip stays empty and asks no image server about anything.
 */
@Singleton
class LaunchBoxMedia internal constructor(
    private val dao: GameMetaDao,
    private val videos: VideoCheck,
    /** A game's libretro box art URL by its console and box name; null when libretro has none. */
    private val libretroBox: suspend (consoleId: String, name: String) -> String?,
    override val changes: Flow<Unit>,
    private val classicPages: AbandonwarePages? = null,
) : StoreMediaSource {
    @Inject constructor(dao: GameMetaDao, videos: VideoCheck, covers: CoverRepository, db: MilouDatabase,
        classicPages: AbandonwarePages) : this(
        dao, videos, covers::libretroUrl, db.invalidationTracker.createFlow(GAME_META).map { }, classicPages,
    )

    override suspend fun media(key: GameKey, coverName: String) = resolve(key, coverName, checkVideo = true)

    /** The shelf can load pictures ahead of the cursor without making a trailer availability request. */
    suspend fun pictures(key: GameKey, coverName: String) = resolve(key, coverName, checkVideo = false)

    private suspend fun resolve(key: GameKey, coverName: String, checkVideo: Boolean): GameMedia? {
        if (dao.importOf(key.consoleId) == null) return null
        val classic = key.consoleId in AbandonwareCatalog.editions
        if (classic && checkVideo) classicPages?.page(key)
        val meta = dao.meta(key.consoleId, key.titleKey)?.toMeta()
        if (key.consoleId == SteamLibrary.PLATFORM) {
            val preview = meta?.trailerThumbnail ?: meta?.shots?.firstOrNull() ?: meta?.box
            return GameMedia(video = meta?.videoId?.takeIf { checkVideo && preview != null && videos.playable(it) },
                shots = meta?.shots.orEmpty(), videoPreview = preview)
        }
        val playable = checkVideo && meta?.videoId?.let { videos.playable(it) } == true
        val libretro = if (!classic && MediaPick.wantsLibretro(meta)) libretroBox(key.consoleId, coverName)?.let { LibretroShots.of(it) } else null
        return MediaPick.media(meta, playable, libretro)
    }

    override suspend fun videoGone(videoId: String) = videos.markDead(videoId)

    private companion object {
        const val GAME_META = "game_meta"
    }
}

/** libretro-thumbnails' gameplay snap and title screen of a game, by the name its box art was found under. */
data class LibretroShots(val snap: String, val title: String) {
    companion object {
        private const val BOX = "/Named_Boxarts/"

        /** From the box art's URL: the same name in the system's Named_Snaps and Named_Titles; null for another URL. */
        fun of(boxUrl: String): LibretroShots? {
            if (BOX !in boxUrl) return null
            return LibretroShots(boxUrl.replace(BOX, "/Named_Snaps/"), boxUrl.replace(BOX, "/Named_Titles/"))
        }
    }
}

/** Which pictures a game's strip shows (pure). */
object MediaPick {
    /** Fewer LaunchBox pictures than this, and libretro's are added (research/media.md §11). */
    const val ENOUGH = 2

    fun pictures(meta: MediaMeta?): Int =
        (meta?.shots.orEmpty().size.coerceAtMost(MediaStrip.MAX_SHOTS)) + (if (meta?.titleShot != null) 1 else 0)

    fun wantsLibretro(meta: MediaMeta?): Boolean = pictures(meta) < ENOUGH

    /**
     * The strip: the video when [videoPlayable], LaunchBox's gameplay shots and title screen; with fewer than [ENOUGH]
     * of those, libretro's snap after the shots and its title screen when LaunchBox has none ([libretro]: null when
     * libretro has no box for the game, or isn't asked).
     */
    fun media(meta: MediaMeta?, videoPlayable: Boolean, libretro: LibretroShots?): GameMedia {
        val shots = meta?.shots.orEmpty().take(MediaStrip.MAX_SHOTS)
        val extra = libretro?.takeIf { wantsLibretro(meta) }
        return GameMedia(
            video = meta?.videoId?.takeIf { videoPlayable },
            shots = (shots + listOfNotNull(extra?.snap)).take(MediaStrip.MAX_SHOTS),
            titleShot = meta?.titleShot ?: extra?.title,
        )
    }
}
