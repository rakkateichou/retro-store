package com.santiifm.milou.store.input

import com.santiifm.milou.store.stage3d.turntable.TurntableZoom

/**
 * Milou r: the line a game's medium flies along when it is sent down to be inspected on the bottom screen, aware of
 * where the two screens are (the owner's ask: not just straight down). It runs from where the medium shows on the top
 * screen to where it is inspected on the bottom one, which sits under the top one's middle, [GAP_MM] below its bottom
 * edge. The top screen's medium drops along it off its bottom edge ([aim]); the bottom screen's comes in along it from
 * above ([slope]); both go back up the same way. Main thread only.
 */
object SendPath {
    /** The last send's line: dp across per dp down (right positive), the same in millimetres on both screens. */
    var slope: Float = 0f
        private set

    /** The bottom screen's millimetres per dp, once it has said ([bottom]). */
    private var bottomMmPerDp = 0f

    /** The bottom screen's millimetres per dp ([HandUp.mmPerDp]). */
    fun bottom(mmPerDp: Float) {
        bottomMmPerDp = mmPerDp
    }

    /**
     * The line from ([x], [y]) dp on the top screen, [widthDp] x [heightDp] dp of [mmPerDp] millimetres each, to the
     * inspected medium's middle on the bottom screen; kept for the bottom screen's flight ([slope]). At most
     * [MAX_SLOPE] across per dp down: a medium at a far side still mostly drops.
     */
    fun aim(x: Float, y: Float, widthDp: Float, heightDp: Float, mmPerDp: Float): Float {
        val below = if (bottomMmPerDp > 0f) bottomMmPerDp else mmPerDp
        val down = heightDp + (GAP_MM + INSPECT_Y_DP * below) / mmPerDp - y
        val s = if (down < 1f || mmPerDp <= 0f) 0f else ((widthDp / 2f - x) / down).coerceIn(-MAX_SLOPE, MAX_SLOPE)
        slope = s
        return s
    }

    /** From the top screen's bottom edge to the bottom screen's top edge (the AYN Thor's hinge and bezels), mm. */
    const val GAP_MM = 28f

    const val MAX_SLOPE = 0.9f

    /** Where the inspected medium's middle is on the bottom screen, dp down: the middle of its zoomed view. */
    private const val INSPECT_Y_DP = TurntableZoom.INSPECT_TOP + TurntableZoom.H * TurntableZoom.SIDE / 2f
}
