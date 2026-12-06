package com.santiifm.milou.store.stage3d

import kotlin.math.exp
import kotlin.math.hypot

/**
 * A turn's remaining velocity once what turned it lets go (a finger lifts, a stick goes back to the middle): it goes
 * on turning the same way and slows to a stop, [TAU] seconds of friction. [track] learns the velocity from the moves
 * (degrees right and down over a time); a pause before the release leaves nothing to carry. Pure.
 */
class Coast {
    /** Degrees per second, right (about the vertical) and down (about the horizontal). */
    var vx = 0f
        private set
    var vy = 0f
        private set
    private var lastMs = Long.MIN_VALUE

    val moving: Boolean get() = hypot(vx, vy) > STOP

    /** A move of ([dx], [dy]) degrees at [timeMs], [dtMs] after the last one. */
    fun track(dx: Float, dy: Float, dtMs: Long, timeMs: Long) {
        if (dtMs <= 0) { lastMs = timeMs; return }
        val k = if (lastMs == Long.MIN_VALUE || timeMs - lastMs > STALE_MS) 1f else SMOOTH
        vx = vx * (1 - k) + dx * 1000f / dtMs * k
        vy = vy * (1 - k) + dy * 1000f / dtMs * k
        lastMs = timeMs
    }

    /** Sets the velocity outright (a stick held at a slant). */
    fun set(vx: Float, vy: Float) {
        this.vx = vx; this.vy = vy
    }

    /** Let go at [timeMs]: the velocity of the last moves, unless the finger had stopped; capped at [MAX]. */
    fun release(timeMs: Long) {
        if (lastMs == Long.MIN_VALUE || timeMs - lastMs > STALE_MS) { stop(); return }
        val v = hypot(vx, vy)
        if (v > MAX) { vx *= MAX / v; vy *= MAX / v }
        lastMs = Long.MIN_VALUE
    }

    fun stop() {
        vx = 0f; vy = 0f; lastMs = Long.MIN_VALUE
    }

    /** The turn over the next [dtS] seconds as it slows (degrees right, down); null once it has stopped. */
    fun step(dtS: Float): FloatArray? {
        if (!moving) { stop(); return null }
        val decay = exp(-dtS / TAU)
        // The integral of v * e^(-t/TAU) over dt.
        val k = TAU * (1 - decay)
        val out = floatArrayOf(vx * k, vy * k)
        vx *= decay; vy *= decay
        return out
    }

    companion object {
        /** Seconds for the velocity to fall to 1/e: a short carry, not a spin. */
        const val TAU = 0.25f
        /** Below this (degrees per second) it has stopped. */
        const val STOP = 6f
        /** The most it carries (degrees per second). */
        const val MAX = 720f
        /** A move older than this when the finger lifts: the finger had stopped. */
        const val STALE_MS = 90L
        /** How much a new move counts in the velocity. */
        const val SMOOTH = 0.6f
    }
}
