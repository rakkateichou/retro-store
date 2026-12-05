package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.stage3d.TurnDrag
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.state.TurnState

/**
 * The turntable between the store and its [renderer] (d-kit.js `drag()` on dir-d.js's `.d-tt`): the store's state goes
 * to the renderer ([update]); a finger turns the object at once, 0.75° for each dp it moves sideways ([TurnDrag]),
 * and on release it settles on the nearest quarter turn, carried at most 120° further by the release speed. The store
 * hears only of the drag's start (it puts the zoomed turntable back in its place meanwhile) and of the turn it settles
 * on; a touch that never moved is a tap, which opens the game. Positions are in dp on the screen, times in ms. Main
 * thread only; pure apart from the renderer.
 */
class TurntableDriver(private val renderer: TurntableRenderer) {
    private var game: TurntableGame? = null
    private var state = TurnState()
    private var reduced = false
    private var drag: TurnDrag? = null
    private var live: Float? = null
    private var settling: Settling? = null

    /** A released turn the store has not taken yet: [to], over the store's turn [seen] when the finger lifted. */
    private class Settling(val to: Float, val seen: TurnState)

    /** The turn the object is shown at: the finger's, the one it settles on, or the store's. */
    val turn: Float get() = live ?: settling?.to ?: state.degrees

    /** Whether a finger turns it now (the touch is not a tap). */
    val turning: Boolean get() = live != null

    /**
     * The store's state: [game] is on the turntable, turned [turn]. Shown as it is, except while a finger turns it,
     * and after a release until the store has the turn it settles on (the state may come a frame later).
     */
    fun update(game: TurntableGame, turn: TurnState, reduced: Boolean) {
        if (game.id != this.game?.id) {
            drag = null; live = null; settling = null
        }
        this.game = game
        this.state = turn
        this.reduced = reduced
        settling?.let { if (!turn.dragging && (turn.degrees == it.to || turn != it.seen)) settling = null }
        renderer.show(game, this.turn, instant = live != null, reduced = reduced)
    }

    /** A finger went down on the turntable at ([x], [y]). */
    fun down(x: Float, y: Float, timeMs: Long) {
        if (game == null) return
        live = null
        drag = TurnDrag().also { it.down(x, y, timeMs, turn) }
    }

    /** The finger moved: the object turns with it; the store hears of the first move. */
    fun move(x: Float, y: Float, timeMs: Long): StoreInput? {
        val d = drag ?: return null
        val g = game ?: return null
        val t = d.move(x, y, timeMs) ?: return null
        val first = live == null
        live = t
        renderer.show(g, t, instant = true, reduced = reduced)
        return if (first) StoreInput.Turn(g.id, state.degrees, dragging = true) else null
    }

    /** The finger lifted: the turn it settles on (the store keeps it), a tap on the game, or nothing (a slide). */
    fun up(): StoreInput? {
        val d = drag ?: return null
        val g = game ?: return null
        drag = null
        val settled = d.up(live ?: turn)
        live = null
        if (settled == null) return if (d.slid) null else StoreInput.Tap(TapTarget.OpenGame(g.id))
        settling = Settling(settled, state)
        renderer.show(g, settled, instant = false, reduced = reduced)
        return StoreInput.Turn(g.id, settled)
    }

    /** The touch was taken away: a turn under way settles as on a release; it is never a tap. */
    fun cancel(): StoreInput? {
        if (live != null) return up()
        drag = null
        return null
    }
}
