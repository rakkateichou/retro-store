package com.santiifm.milou.store.audio

/**
 * Retro Store: the store's background music, five Ogg Opus tracks in `assets/music/` (64 kbit/s, -20 LUFS, 17:14 in
 * all), credited in `assets/music/CREDITS.txt`. Ogg is on aapt's list of extensions it stores uncompressed, so the
 * player seeks in them without inflating.
 */
object MusicTracks {
    const val DIR = "music"

    val FILES = listOf(
        "retro-store-01-airport-lounge.ogg",
        "retro-store-02-bossa-antigua.ogg",
        "retro-store-03-lobby-time.ogg",
        "retro-store-04-comfort-games-5.ogg",
        "retro-store-05-8bit-bossa.ogg",
    )

    fun assetUri(file: String): String = "asset:///$DIR/$file"
}
