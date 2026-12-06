package com.santiifm.milou.store.media

import kotlin.math.abs
import kotlin.math.max

/**
 * Milou r: a game trailer's black bars, read off its YouTube thumbnail, so the picture fills the store's 16:9 preview
 * tiles (the owner's ask: the previews only; the trailer itself plays as YouTube shows it). Some old games' trailers
 * are 16:9 videos with a 4:3 picture between bars (Pokémon Emerald's, Tekken 3's), which their thumbnail shows. The
 * picture is stretched across to fill, by at most [MAX_STRETCH] (4:3 to 16:9 and a little), so a square one isn't
 * pulled out of shape: some of its bars stay. Pure, over ARGB pixels.
 */
object TrailerFrame {
    /** The picture inside a thumbnail's bars: [left] until [right] across, [top] until [bottom] down, in pixels. */
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val w: Int get() = right - left
        val h: Int get() = bottom - top
    }

    /** The picture in [px] ([w] x [h]): inside its bars at the sides and at the top and bottom, the whole when none. */
    fun content(px: IntArray, w: Int, h: Int): Box {
        val e = edges(px, w, h)
        var l = 0
        var r = w
        if (bars(e.left, e.right, w)) {
            val a = lit(e.left) { darkShare(px, w, it, 0, h, across = false) }
            val b = lit(e.right) { darkShare(px, w, w - 1 - it, 0, h, across = false) }
            if (a >= 0 && b >= 0) { l = a; r = w - b }
        }
        var t = 0
        var bottom = h
        if (bars(e.top, e.bottom, h)) {
            val a = lit(e.top) { darkShare(px, w, it, l, r, across = true) }
            val b = lit(e.bottom) { darkShare(px, w, h - 1 - it, l, r, across = true) }
            if (a >= 0 && b >= 0) { t = a; bottom = h - b }
        }
        return Box(l, t, r, bottom)
    }

    /**
     * How a trailer of [box]'s shape fills a [target]-shaped tile: stretched across by this much (then cropped to the
     * tile), when it had bars at its sides. 1: as it is.
     */
    fun stretch(box: Box, w: Int, target: Float = SCREEN): Float {
        if (box.w >= w || box.w <= 0 || box.h <= 0) return 1f
        return (target / (box.w.toFloat() / box.h)).coerceIn(1f, MAX_STRETCH)
    }

    /** The tiles' shape: 16:9. */
    const val SCREEN = 16f / 9f

    /** The most a picture is stretched across: a 4:3 one fills 16:9 at 1.33. */
    const val MAX_STRETCH = 1.4f

    /** The dark rows and columns at each edge, at most a third of the picture each. */
    private data class Edges(val left: Int, val right: Int, val top: Int, val bottom: Int)

    private fun edges(px: IntArray, w: Int, h: Int): Edges {
        fun run(limit: Int, dark: (Int) -> Boolean): Int {
            var n = 0
            while (n < limit && dark(n)) n++
            return n
        }
        return Edges(
            left = run(w / 3) { darkLine(px, w, it, 0, h, across = false) },
            right = run(w / 3) { darkLine(px, w, w - 1 - it, 0, h, across = false) },
            top = run(h / 3) { darkLine(px, w, it, 0, w, across = true) },
            bottom = run(h / 3) { darkLine(px, w, h - 1 - it, 0, w, across = true) },
        )
    }

    /** Bars of [a] and [b] pixels at the two ends of a side [n] long: both there, and about as wide. */
    private fun bars(a: Int, b: Int, n: Int): Boolean = a >= MIN_BAR * n && b >= MIN_BAR * n && abs(a - b) <= SKEW * n

    /** The share of a line's pixels (a row [at] across, from [from] until [until], or a column down) that are dark. */
    private fun darkShare(px: IntArray, w: Int, at: Int, from: Int, until: Int, across: Boolean): Float {
        if (until <= from) return 1f
        var dark = 0
        for (i in from until until) if (isDark(if (across) px[at * w + i] else px[i * w + at])) dark++
        return dark.toFloat() / (until - from)
    }

    private fun darkLine(px: IntArray, w: Int, at: Int, from: Int, until: Int, across: Boolean) =
        darkShare(px, w, at, from, until, across) >= BAR_DARK

    /**
     * Where the picture starts past a bar of [run] dark lines (counted from its edge; [darkShare] of the line so
     * many in): a bar ends at a sharp edge, so one of the next [EDGE_LOOK] lines (JPEG blurs the edge) has light in
     * it. -1 when none does: a dark scene (Majora's Mask's mask on black) fades out to its sides instead, no bars.
     */
    private inline fun lit(run: Int, darkShare: (Int) -> Float): Int {
        for (k in run..run + EDGE_LOOK) if (1f - darkShare(k) >= EDGE_LIT) return k
        return -1
    }

    private fun isDark(argb: Int): Boolean =
        max(max((argb shr 16) and 0xFF, (argb shr 8) and 0xFF), argb and 0xFF) <= DARK

    /** A pixel this dark (its brightest channel) is black, JPEG's noise in a black bar included. */
    private const val DARK = 28

    /** A bar's line is this dark all along (JPEG's ringing at its ends). */
    private const val BAR_DARK = 0.97f

    /** The share of light in the picture's first line past a bar. */
    private const val EDGE_LIT = 0.35f

    /** How many lines past a bar its edge may blur over. */
    private const val EDGE_LOOK = 2

    /** Bars narrower than this share of the picture are its own dark edge, not bars. */
    private const val MIN_BAR = 0.03f

    /** How much a pair of bars may differ in width (a share of the picture). */
    private const val SKEW = 0.06f
}
