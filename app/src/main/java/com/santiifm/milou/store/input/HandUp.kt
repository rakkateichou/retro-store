package com.santiifm.milou.store.input

/**
 * Milou r: a game handed up from the bottom screen to the top one: a tap on the "more like this" waterfall flies the
 * game off the bottom screen and its page opens, its game flying in from the top screen's bottom edge. It flies along
 * one line on both screens (the owner's ask: aware of where the screens are, not just up): from the tile's middle to
 * where the page's game stands on the top screen ([target]), across the hinge between them ([SendPath.GAP_MM]; the
 * bottom screen sits under the top one's middle, so the two meet in millimetres from the middle). The bottom screen
 * aims ([aim]) and says where the line meets the top screen ([handUp]); the page's stage takes it for the game it
 * opens ([take]) and brings it in along the rest of the line. Main thread only.
 */
object HandUp {
    /** The game [id], its line meeting the top screen's bottom edge [mmX] millimetres right of its middle, [wMm] wide, at [atMs]. */
    data class From(val id: String, val mmX: Float, val wMm: Float, val atMs: Long)

    /** A tile's line up to the top screen: [slope] mm across per mm up (right positive), meeting the top screen's bottom edge [edgeMm] right of its middle. */
    data class Line(val slope: Float, val edgeMm: Float)

    private var from: From? = null

    /** Where the open page's game stands on the top screen: mm right of its middle, mm above its bottom edge. */
    private var target: FloatArray? = null

    fun handUp(id: String, mmX: Float, wMm: Float, atMs: Long) {
        from = From(id, mmX, wMm, atMs)
    }

    /** Where the game [id] came up from, if it just did; once. */
    fun take(id: String, nowMs: Long): From? {
        val f = from ?: return null
        from = null
        return f.takeIf { it.id == id && nowMs - it.atMs in 0..FRESH_MS }
    }

    /** The open page's game stands [xMm] right of the top screen's middle and [upMm] above its bottom edge. */
    fun target(xMm: Float, upMm: Float) {
        target = floatArrayOf(xMm, upMm)
    }

    /**
     * The line for a tile whose middle is [mmX] right of the bottom screen's middle and [downMm] below its top edge, to
     * the page's game ([target]): at most [MAX_SLOPE] across per mm up. Straight up while no page has said where.
     */
    fun aim(mmX: Float, downMm: Float): Line {
        val t = target
        val up = downMm + SendPath.GAP_MM + (t?.get(1) ?: 0f)
        val s = if (t == null || up < 1f) 0f else ((t[0] - mmX) / up).coerceIn(-MAX_SLOPE, MAX_SLOPE)
        return Line(s, mmX + s * (downMm + SendPath.GAP_MM))
    }

    /** Forgets the hand-up and the target (tests). */
    internal fun reset() {
        from = null
        target = null
    }

    /** Millimetres per dp on a display of [xdpi] pixels per inch and [density] pixels per dp (160 dpi if it says less than 100). */
    fun mmPerDp(xdpi: Float, density: Float): Float = 25.4f * density / (if (xdpi >= 100f) xdpi else 160f * density)

    const val FRESH_MS = 1_500L

    const val MAX_SLOPE = SendPath.MAX_SLOPE
}
