package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem

/**
 * The turntable's turn: [degrees] round from the front where it rests (a multiple of 90 once a drag has settled:
 * 90 and 270 show a side, 180 the back), and whether a finger is turning it ([dragging]: [degrees] stays the turn it
 * had when the finger went down, so the zoom doesn't change meanwhile, see
 * [com.santiifm.milou.store.stage3d.turntable.TurntableZoom]). [inspect]: a tap opened the game's case and its medium
 * is out, large, for a finger to turn every way (a cartridge comes forward itself); the turn under the finger stays
 * on the turntable.
 */
data class TurnState(val degrees: Float = 0f, val dragging: Boolean = false, val inspect: Boolean = false)

/**
 * The bottom screen's turntable (dir-d.js `syncTT`): the game under the cursor stands on it while no page is over the
 * tab, and on a console's page (a game's page has its install panel, Search its keyboard; Downloads has the strip).
 * Select turns it a quarter, a drag turns it as far as the finger goes ([StoreInput.Turn]), and a game that comes onto
 * it faces front. A tap on the game inspects it ([StoreInput.Inspect]); another tap, B or Select puts it back, facing
 * front.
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
        if (state.turn.inspect) return state.copy(turn = TurnState())
        return state.copy(turn = TurnState(state.turn.degrees + SELECT_TURN))
    }

    /** B while the game on the turntable is inspected: it goes back, facing front; null when none is inspected. */
    fun back(state: StoreState): StoreState? =
        if (state.turn.inspect && item(state) != null) state.copy(turn = TurnState()) else null

    /** A tap on the game [inspect] names: it is inspected, or put back facing front; another game is left alone. */
    fun inspect(state: StoreState, inspect: StoreInput.Inspect): StoreState =
        if (item(state)?.id == inspect.id) state.copy(turn = TurnState(inspect = inspect.on)) else state

    /** A finger turned the game [turn] names; one that is no longer on the turntable is left alone. */
    fun turn(state: StoreState, turn: StoreInput.Turn): StoreState =
        if (item(state)?.id == turn.id && !state.turn.inspect) state.copy(turn = TurnState(turn.degrees, turn.dragging)) else state

    /** [after] the input that followed [before]: another game on the turntable (or none) faces front. */
    fun follow(before: StoreState, after: StoreState): StoreState =
        if (after.turn != TurnState() && item(before)?.id != item(after)?.id) after.copy(turn = TurnState()) else after
}
