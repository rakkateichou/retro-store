package com.santiifm.milou.store.model

/**
 * A store game's facts and media, from the LaunchBox Games Database through the media index
 * ([com.santiifm.milou.store.meta.MediaRepository]). Images are full URLs.
 */
data class MediaMeta(
    val key: GameKey,
    val launchBoxId: Long,
    val genres: List<String>,
    val year: Int?,
    val developer: String?,
    val publisher: String?,
    /** Most players at once. */
    val players: Int?,
    /** A few paragraphs at most, cut at a word near 700 characters. */
    val overview: String?,
    /**
     * A YouTube id: a trailer, gameplay or a longplay. Offer it only when
     * [com.santiifm.milou.store.meta.VideoCheck.playable] says so.
     */
    val videoId: String?,
    /** Up to six gameplay screenshots, North American and region-free ones first. */
    val shots: List<String>,
    /** The title screen. */
    val titleShot: String?,
    /** A box front: the cover of games libretro has no box of, or only an Asian one for a western game (PS Vita). */
    val box: String?,
    /** A poster, or the game's advertising flyer of the time: the store hangs them on its walls. */
    val poster: String? = null,
    val trailerThumbnail: String? = null,
)
