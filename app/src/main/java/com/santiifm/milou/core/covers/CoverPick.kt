package com.santiifm.milou.core.covers

/** Milou r: which cover a game gets, from libretro's box and the media index's LaunchBox box front (pure). */
object CoverPick {
    /**
     * libretro's box when there is one and its region suits the game ([libretroFits], [LibretroThumbnails.regionFits]);
     * else LaunchBox's [box] (North American and region-free ones first); else libretro's box from elsewhere.
     */
    fun pick(libretro: String?, libretroFits: Boolean, box: String?): String? =
        if (libretro != null && libretroFits) libretro else box ?: libretro
}
