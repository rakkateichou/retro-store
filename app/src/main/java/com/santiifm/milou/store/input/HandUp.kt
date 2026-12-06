package com.santiifm.milou.store.input

/**
 * Milou r: a game handed up from the bottom screen to the top one: a tap on the "more like this" waterfall flies the
 * game up off the bottom screen and its page opens, its game flying in from the top screen's bottom edge where the
 * tile left (the bottom screen sits under the top one's middle, so the two meet in millimetres from the middle).
 * The bottom screen says where the tile went ([handUp]); the page's stage takes it for the game it opens ([take]).
 * Main thread only.
 */
object HandUp {
    /** The game [id], its middle [mmX] millimetres right of the bottom screen's middle, [wMm] wide, at [atMs]. */
    data class From(val id: String, val mmX: Float, val wMm: Float, val atMs: Long)

    private var from: From? = null

    fun handUp(id: String, mmX: Float, wMm: Float, atMs: Long) {
        from = From(id, mmX, wMm, atMs)
    }

    /** Where the game [id] came up from, if it just did; once. */
    fun take(id: String, nowMs: Long): From? {
        val f = from ?: return null
        from = null
        return f.takeIf { it.id == id && nowMs - it.atMs in 0..FRESH_MS }
    }

    /** Millimetres per dp on a display of [xdpi] pixels per inch and [density] pixels per dp (160 dpi if it says less than 100). */
    fun mmPerDp(xdpi: Float, density: Float): Float = 25.4f * density / (if (xdpi >= 100f) xdpi else 160f * density)

    const val FRESH_MS = 1_500L
}
