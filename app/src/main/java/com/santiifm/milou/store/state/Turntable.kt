package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem

/**
 * The turntable's turn: [degrees] round from the front where it rests (a multiple of 90 once a drag has settled:
 * 90 and 270 show a side, 180 the back), and whether a finger is turning it ([dragging]: it is back in its place
 * meanwhile, see [com.santiifm.milou.store.stage3d.turntable.TurntableZoom]).
 */
data class TurnState(val degrees: Float = 0f, val dragging: Boolean = false)

/**
 * The bottom screen's turntable (dir-d.js `syncTT`): the game under the cursor stands on it while no page is over the
 * tab, and on a console's page (a game's page has its install panel, Search its keyboard; Downloads has the strip).
 * Select turns it a quarter, a drag turns it as far as the finger goes ([StoreInput.Turn]), and a game that comes onto
 * it faces front.
 */
object Turntable {
    /** Select: a quarter turn. */
    const val SELECT_TURN = 90f

    /** The game on the turntable, null when there is none. */
    fun item(state: StoreState): StoreItem? = when (state.top) {
        null -> if (state.tab != Tab.DOWNLOADS) StoreReducer.current(state) else null
        is Page.ConsolePage -> StoreReducer.current(state)
        else -> null
    }

    /** Select turns the game on the turntable a quarter; null when there is none (Select does nothing then). */
    fun select(state: StoreState): StoreState? {
        item(state) ?: return null
        return state.copy(turn = TurnState(state.turn.degrees + SELECT_TURN))
    }

    /** A finger turned the game [turn] names; one that is no longer on the turntable is left alone. */
    fun turn(state: StoreState, turn: StoreInput.Turn): StoreState =
        if (item(state)?.id == turn.id) state.copy(turn = TurnState(turn.degrees, turn.dragging)) else state

    /** [after] the input that followed [before]: another game on the turntable (or none) faces front. */
    fun follow(before: StoreState, after: StoreState): StoreState =
        if (after.turn != TurnState() && item(before)?.id != item(after)?.id) after.copy(turn = TurnState()) else after
}
