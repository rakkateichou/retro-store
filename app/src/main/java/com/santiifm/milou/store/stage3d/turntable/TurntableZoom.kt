package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.state.TurnState
import kotlin.math.floor

/**
 * Where the turntable shows (dir-d.css `.d-tt`, `.z-back`, `.z-side`; dir-d.js `ttZoom`): in its place in the details
 * panel while it faces front or a finger turns it; resting on its back, at the middle of the bottom screen x1.5;
 * resting on a side, there x1.9, so the back's and the spine's print can be read. The details under it dim meanwhile
 * ([DIM]).
 *
 * As CSS has it: `translate(tx, ty) scale(scale)` about the turntable's point ([OX], [OY]), in dp. Pure.
 */
data class TurntableZoom(val scale: Float, val tx: Float, val ty: Float) {
    val zoomed: Boolean get() = scale != 1f

    /** Where the turntable's top left corner goes, relative to its place: with [scale] from there, the CSS transform. */
    val dx: Float get() = OX * (1f - scale) + tx
    val dy: Float get() = OY * (1f - scale) + ty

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

        /** `.z-back` and `.z-side`. */
        const val BACK = 1.5f
        const val SIDE = 1.9f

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
         * screen: the zoomed turntable lands where the mockup's does, at the middle of the screen.
         */
        fun of(turn: TurnState, slotX: Float, slotY: Float): TurntableZoom {
            if (turn.dragging) return NONE
            val ax = MOCKUP_X - slotX
            val ay = MOCKUP_Y - slotY
            return when (quarter(turn.degrees)) {
                2 -> TurntableZoom(BACK, 151f + ax, 2f + ay)
                1, 3 -> TurntableZoom(SIDE, 151f + ax, 38f + ay)
                else -> NONE
            }
        }
    }
}
