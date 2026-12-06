package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.stage3d.ChoreographerScheduler
import com.santiifm.milou.store.stage3d.Coast
import com.santiifm.milou.store.stage3d.FrameScheduler
import com.santiifm.milou.store.stage3d.Orient
import com.santiifm.milou.store.stage3d.TurnDrag
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.TurnState
import kotlin.math.abs

/**
 * The turntable between the store and its [renderer] (d-kit.js `drag()` on dir-d.js's `.d-tt`): the store's state goes
 * to the renderer ([update]); a finger turns the object at once, 0.75° for each dp it moves sideways ([TurnDrag]),
 * and on release it settles on the nearest quarter turn, carried at most 120° further by the release speed. The store
 * hears only of the drag's start and of the turn it settles on (the zoom stays as it was meanwhile).
 *
 * A touch that never moved is a tap, which inspects the game ([StoreInput.Inspect]): its case opens and the medium
 * comes out, large. While it is inspected a finger turns the medium every way, [INSPECT_K] degrees per dp it moves
 * (sideways about the screen's vertical, up and down about its horizontal); let go while moving, it coasts on a little
 * and slows to a stop ([Coast]), and it stays where it stops; the store doesn't hear of that turn. The right stick
 * turns it too ([stick]), [STICK_DEG_S] at its rim, and it coasts the same when let go. Another tap puts the game back. Positions are in dp on the screen, times in ms. Main
 * thread only; pure apart from the renderer.
 */
class TurntableDriver(
    private val renderer: TurntableRenderer,
    /** The frames the inspected medium coasts on. */
    private val frames: FrameScheduler = ChoreographerScheduler(),
) {
    private var game: TurntableGame? = null
    private var state = TurnState()
    private var reduced = false
    private var drag: TurnDrag? = null
    private var live: Float? = null
    private var settling: Settling? = null

    /** The inspected medium's turn under the finger (none while the game isn't inspected). */
    private var orient = Orient.IDENTITY

    /** An inspection's touch: where the finger last was, and whether it has moved past a tap. */
    private var free: FreeDrag? = null

    private class FreeDrag(val x0: Float, val y0: Float, var lt: Long) {
        var lx = x0
        var ly = y0
        var moved = false
    }

    /** The inspected medium's remaining turn after the finger lets go, and the last frame's time. */
    private val coast = Coast()
    private var coastAt = 0L
    private var coasting = false

    private fun stopCoast() {
        coast.stop()
        if (coasting) frames.cancel()
        coasting = false
    }

    /** The right stick, -1..1 each way past its dead zone. */
    private var sx = 0f
    private var sy = 0f

    /** The right stick is at ([x], [y]): while the game is inspected (and no finger is on it) it turns the medium. */
    fun stick(x: Float, y: Float) {
        sx = x; sy = y
        if ((x == 0f && y == 0f) || game == null || !state.inspect || free != null || coasting) return
        coastAt = 0L
        coasting = true
        frames.post(::coastFrame)
    }

    private fun coastFrame(nowNanos: Long) {
        coasting = false
        val g = game ?: return
        if (!state.inspect) return
        // The first frame only starts the clock (the frames' clock is the scheduler's own).
        val dt = if (coastAt == 0L) 0f else ((nowNanos - coastAt) / 1e9f).coerceIn(0f, 0.05f)
        coastAt = nowNanos
        val d = if (sx != 0f || sy != 0f) {
            coast.set(sx * STICK_DEG_S, sy * STICK_DEG_S)
            floatArrayOf(coast.vx * dt, coast.vy * dt)
        } else if (reduced) null else coast.step(dt)
        if (d == null) { coast.stop(); return }
        orient = orient.turned(d[0], d[1])
        renderer.show(g, turn, instant = true, reduced = reduced, inspect = orient)
        coasting = true
        frames.post(::coastFrame)
    }

    /** Whether the game is inspected (the store's state). */
    val inspecting: Boolean get() = state.inspect

    /** A released turn the store has not taken yet: [to], over the store's turn [seen] when the finger lifted. */
    private class Settling(val to: Float, val seen: TurnState)

    /** The turn the object is shown at: the finger's, the one it settles on, or the store's. */
    val turn: Float get() = live ?: settling?.to ?: state.degrees

    /** Whether a finger turns it now (the touch is not a tap). */
    val turning: Boolean get() = live != null || free?.moved == true

    /**
     * The store's state: [game] is on the turntable, turned [turn]. Shown as it is, except while a finger turns it,
     * and after a release until the store has the turn it settles on (the state may come a frame later).
     */
    fun update(game: TurntableGame, turn: TurnState, reduced: Boolean) {
        if (game.id != this.game?.id) {
            drag = null; live = null; settling = null; free = null
            stopCoast()
        }
        if (!turn.inspect) {
            orient = Orient.IDENTITY
            free = null
            stopCoast()
        } else if (!this.state.inspect) {
            drag = null; live = null; settling = null
        }
        this.game = game
        this.state = turn
        this.reduced = reduced
        settling?.let { if (!turn.dragging && (turn.degrees == it.to || turn != it.seen)) settling = null }
        show(game, instant = live != null)
    }

    private fun show(game: TurntableGame, instant: Boolean) =
        renderer.show(game, turn, instant = instant, reduced = reduced, inspect = if (state.inspect) orient else null)

    /** A finger went down on the turntable at ([x], [y]). */
    fun down(x: Float, y: Float, timeMs: Long) {
        if (game == null) return
        if (state.inspect) {
            stopCoast()
            free = FreeDrag(x, y, timeMs)
            return
        }
        live = null
        drag = TurnDrag().also { it.down(x, y, timeMs, turn) }
    }

    /** The finger moved: the object turns with it; the store hears of the first move. */
    fun move(x: Float, y: Float, timeMs: Long): StoreInput? {
        free?.let { f ->
            val g = game ?: return null
            if (!f.moved && abs(x - f.x0) < TurnDrag.SLOP && abs(y - f.y0) < TurnDrag.SLOP) return null
            f.moved = true
            val dx = (x - f.lx) * INSPECT_K
            val dy = (y - f.ly) * INSPECT_K
            orient = orient.turned(dx, dy)
            coast.track(dx, dy, timeMs - f.lt, timeMs)
            f.lx = x; f.ly = y; f.lt = timeMs
            renderer.show(g, turn, instant = true, reduced = reduced, inspect = orient)
            return null
        }
        val d = drag ?: return null
        val g = game ?: return null
        val t = d.move(x, y, timeMs) ?: return null
        val first = live == null
        live = t
        show(g, instant = true)
        return if (first) StoreInput.Turn(g.id, state.degrees, dragging = true) else null
    }

    /** The finger lifted (at [timeMs]): the turn it settles on (the store keeps it), a tap on the game, or nothing (a slide). */
    fun up(timeMs: Long? = null): StoreInput? {
        free?.let { f ->
            free = null
            val g = game ?: return null
            if (!f.moved) return StoreInput.Inspect(g.id, on = false)
            coast.release(timeMs ?: f.lt)
            if (coast.moving && !reduced) {
                coastAt = 0L
                coasting = true
                frames.post(::coastFrame)
            } else coast.stop()
            return null
        }
        val d = drag ?: return null
        val g = game ?: return null
        drag = null
        val settled = d.up(live ?: turn)
        live = null
        if (settled == null) return if (d.slid) null else StoreInput.Inspect(g.id, on = true)
        settling = Settling(settled, state)
        show(g, instant = false)
        return StoreInput.Turn(g.id, settled)
    }

    /** The touch was taken away: a turn under way settles as on a release; it is never a tap. */
    fun cancel(): StoreInput? {
        free = null
        stopCoast()
        if (live != null) return up()
        drag = null
        return null
    }

    companion object {
        /** Degrees an inspected medium turns per dp the finger moves. */
        const val INSPECT_K = 0.6f

        /** How fast the right stick turns the inspected medium at its rim (degrees per second), as on the game page. */
        const val STICK_DEG_S = 160f
    }
}
