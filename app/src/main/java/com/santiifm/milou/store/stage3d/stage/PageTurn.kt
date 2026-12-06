package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.Coast
import com.santiifm.milou.store.stage3d.Orient
import com.santiifm.milou.store.stage3d.TurnDrag
import kotlin.math.abs

/**
 * Milou r: the open game's turn on the top screen's page (a case turns its medium). The right stick turns it
 * [STICK_DEG_S] at its rim; a finger on the game turns it every way, [FINGER_K] degrees per dp it moves (sideways about
 * the screen's vertical, up and down about its horizontal), past [TurnDrag.SLOP]; let go while moving, either coasts on
 * a little ([Coast]). Until one of them takes it, the game turns by itself about its vertical ([SPIN_DEG_S], from
 * [SPIN_DELAY_MS] after it opens, when the case has opened, easing in over [SPIN_RAMP_MS]); it never starts again on that
 * page. Without motion (reduced motion, screenshots) it doesn't turn by itself and stops where it is let go.
 * Times are nanoseconds for frames, ms for touches; positions in dp. Pure.
 */
class PageTurn {
    var orient = Orient.IDENTITY
        private set

    private val coast = Coast()
    private var at = 0L
    private var spinFrom = NEVER
    private var finger: Finger? = null

    private class Finger(val x0: Float, val y0: Float, var lt: Long) {
        var lx = x0
        var ly = y0
        var moved = false
    }

    /** Whether it turns by itself now (or is about to). */
    val spinning: Boolean get() = spinFrom != NEVER

    /** Whether a finger turns it. */
    val turning: Boolean get() = finger?.moved == true

    /** A game opened at [now]: it starts unturned, and turns by itself soon if [spin]. */
    fun open(now: Long, spin: Boolean) {
        orient = Orient.IDENTITY
        coast.stop()
        at = 0L
        finger = null
        spinFrom = if (spin) now + SPIN_DELAY_MS * MS else NEVER
    }

    /** The page is closing: nothing turns it any more (the game turns back on its own). */
    fun close() {
        coast.stop()
        at = 0L
        finger = null
        spinFrom = NEVER
        orient = Orient.IDENTITY
    }

    /** A finger went down on the game at ([x], [y]): it holds it still. */
    fun down(x: Float, y: Float, timeMs: Long) {
        spinFrom = NEVER
        coast.stop()
        finger = Finger(x, y, timeMs)
    }

    /** The finger moved: whether that turned the game (it has moved past a tap). */
    fun move(x: Float, y: Float, timeMs: Long): Boolean {
        val f = finger ?: return false
        if (!f.moved && abs(x - f.x0) < TurnDrag.SLOP && abs(y - f.y0) < TurnDrag.SLOP) return false
        f.moved = true
        val dx = (x - f.lx) * FINGER_K
        val dy = (y - f.ly) * FINGER_K
        orient = orient.turned(dx, dy)
        coast.track(dx, dy, timeMs - f.lt, timeMs)
        f.lx = x; f.ly = y; f.lt = timeMs
        return true
    }

    /** The finger lifted at [timeMs] (or was taken away, [timeMs] null): it coasts on if it was moving and [motion]. */
    fun up(timeMs: Long?, motion: Boolean) {
        val f = finger ?: return
        finger = null
        if (!f.moved || timeMs == null || !motion) { coast.stop(); return }
        coast.release(timeMs)
        at = 0L
    }

    /**
     * The frame at [now] with the right stick at ([sx], [sy]) (-1..1 past its dead zone): whether the game still turns
     * on its own (and needs frames). [orient] is its turn now.
     */
    fun frame(now: Long, sx: Float, sy: Float, motion: Boolean): Boolean {
        // The first frame only starts the clock.
        val dt = if (at == 0L) 0f else ((now - at) / 1e9f).coerceIn(0f, MAX_DT)
        at = now
        if (sx != 0f || sy != 0f) {
            spinFrom = NEVER
            if (finger != null) return true
            coast.set(sx * STICK_DEG_S, sy * STICK_DEG_S)
            orient = orient.turned(coast.vx * dt, coast.vy * dt)
            return true
        }
        if (finger != null) return false
        if (coast.moving) {
            val d = if (motion) coast.step(dt) else null
            if (d == null) { coast.stop(); return spin(now, dt) }
            orient = orient.turned(d[0], d[1])
            return true
        }
        return spin(now, dt)
    }

    private fun spin(now: Long, dt: Float): Boolean {
        if (spinFrom == NEVER) { at = 0L; return false }
        if (now < spinFrom) return true
        val ramp = ((now - spinFrom) / (SPIN_RAMP_MS * MS.toFloat())).coerceIn(0f, 1f)
        // Eases in: its speed rises as a smoothstep.
        val v = SPIN_DEG_S * ramp * ramp * (3 - 2 * ramp)
        if (v * dt != 0f) orient = orient.turned(v * dt, 0f)
        return true
    }

    companion object {
        private const val MS = 1_000_000L
        private const val NEVER = Long.MAX_VALUE
        private const val MAX_DT = 0.05f

        /** How fast the right stick turns the open game at its rim (degrees per second). */
        const val STICK_DEG_S = 160f

        /** Degrees the game turns per dp the finger moves. */
        const val FINGER_K = 0.6f

        /** Its own turn: a full turn in 12 s. */
        const val SPIN_DEG_S = 30f

        /** It starts once the case has opened and its medium has come up (d-kit.js `TIMES.open`: 300 + 400 ms). */
        const val SPIN_DELAY_MS = 900L
        const val SPIN_RAMP_MS = 1_200L
    }
}
