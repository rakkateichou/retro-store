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
 * Milou r: the bottom screen shows the game's media there, not the turntable: a game pulled down on the top screen
 * ([StoreInput.Pull]) or Select sends its medium down to be inspected; a tap on it, B or Select puts it back. A game
 * that comes onto it faces front.
 */
object Turntable {
    /** The game on the turntable, null when there is none. */
    fun item(state: StoreState): StoreItem? = when (state.top) {
        null -> if (state.tab != Tab.DOWNLOADS) StoreReducer.current(state) else null
        is Page.ConsolePage -> StoreReducer.current(state)
        else -> null
    }

    /**
     * Select (Milou r): the game's medium comes down to the bottom screen to be inspected, or goes back; null when
     * there is no game (Select does nothing then). The bottom screen shows the game's media, not a turntable, so
     * there is nothing to turn a quarter.
     */
    fun select(state: StoreState): StoreState? {
        item(state) ?: return null
        return state.copy(turn = TurnState(inspect = !state.turn.inspect))
    }

    /** A game pulled down on the top screen ([StoreInput.Pull]), with the cursor on it now: it is inspected. */
    fun pull(state: StoreState, id: String): StoreState =
        if (item(state)?.id == id) state.copy(turn = TurnState(inspect = true)) else state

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
        // A pull moves the cursor and inspects the game it moved to: that turn is the new game's.
        if (after.turn != TurnState() && after.turn == before.turn && item(before)?.id != item(after)?.id) after.copy(turn = TurnState()) else after
}
