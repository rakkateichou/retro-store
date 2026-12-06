package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.state.TurnState
import kotlin.math.floor
import kotlin.math.min

/**
 * Where the turntable shows (dir-d.css `.d-tt`, `.z-side`; dir-d.js `ttZoom`): in its place in the details panel
 * while it faces front; turned to a side or the back, at the middle of the bottom screen x1.9, so the spine's and
 * the back's print can be read. The details under it dim meanwhile ([DIM]).
 *
 * The mockup put it back in its place while a finger turned it and zoomed the back less (x1.5) than a side: every
 * drag zoomed out and in again, and every quarter turn with Select zoomed, so turning it looked like selecting and
 * unselecting it. Now a drag keeps the zoom the turntable had when the finger went down (the store's turn, which
 * changes only when the drag settles), and every face but the front has the same zoom.
 *
 * As CSS has it: `translate(tx, ty) scale(scale)` about the turntable's point ([OX], [OY]), in dp. Pure.
 */
data class TurntableZoom(val scale: Float, val tx: Float, val ty: Float) {
    val zoomed: Boolean get() = scale != 1f

    /** Where the turntable's top left corner goes, relative to its place: with [scale] from there, the CSS transform. */
    val dx: Float get() = OX * (1f - scale) + tx
    val dy: Float get() = OY * (1f - scale) + ty

    /**
     * Milou r: how much wider (turntable dp, at each side) its view can be on a screen [screenW] dp wide, its place's
     * left at [slotX]: out to the nearer of the screen's sides, the same at both, so the turntable stays in its middle.
     */
    fun margin(screenW: Float, slotX: Float): Float {
        val left = slotX + dx
        val right = screenW - (left + W * scale)
        return (min(left, right) / scale).coerceAtLeast(0f)
    }

    /** Where the point ([x], [y]) of the turntable (dp from its top left) shows, relative to its place. */
    fun map(x: Float, y: Float): FloatArray = floatArrayOf(x * scale + dx, y * scale + dy)

    companion object {
        /** The turntable's size (dp). */
        const val W = 212f
        const val H = 234f

        /** dir-d.css `.d-tt { transform-origin: 106px 117px }`. */
        const val OX = 106f
        const val OY = 117f

        /** Where the mockup's turntable is on the bottom screen (`.d-tt`: left 12, top 8): the zoomed places are its. */
        const val MOCKUP_X = 12f
        const val MOCKUP_Y = 8f

        /** `.z-side`: a side's and the back's zoom. */
        const val SIDE = 1.9f

        /** Where an inspected game's zoomed turntable has its top: the whole of it on the bottom screen. */
        const val INSPECT_TOP = 6f

        /** `.d-bot.tt-z .d-bhost { opacity: .18 }`: the details while it is zoomed. */
        const val DIM = 0.18f

        /** `.d-mo .d-tt { transition: transform 320ms cubic-bezier(.2, .8, .25, 1) }`; the details fade in 240 ms. */
        const val MS = 320
        const val DIM_MS = 240

        val NONE = TurntableZoom(1f, 0f, 0f)

        /** The face a turn rests on: 0 the front, 1 and 3 a side, 2 the back (JS `Math.round` to quarters). */
        fun quarter(degrees: Float): Int = ((floor(degrees / 90f + 0.5f).toInt() % 4) + 4) % 4

        /**
         * The zoom for [turn], for a turntable whose place has its top left at ([slotX], [slotY]) dp on the bottom
         * screen: the zoomed turntable lands where the mockup's side zoom does, at the middle of the screen. While a
         * finger turns it ([TurnState.dragging]) [turn] is still the turn it had when the finger went down, so the
         * zoom stays as it was. An inspected game ([TurnState.inspect]) zooms as much, its top [INSPECT_TOP] dp below
         * the screen's: the medium floats high over the platter, where the side zoom's place would cut it off.
         */
        fun of(turn: TurnState, slotX: Float, slotY: Float): TurntableZoom = when {
            turn.inspect -> TurntableZoom(SIDE, 151f + MOCKUP_X - slotX, INSPECT_TOP - slotY - OY * (1f - SIDE))
            quarter(turn.degrees) == 0 -> NONE
            else -> TurntableZoom(SIDE, 151f + MOCKUP_X - slotX, 38f + MOCKUP_Y - slotY)
        }
    }
}
