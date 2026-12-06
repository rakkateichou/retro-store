package com.santiifm.milou.store.stage

import kotlin.math.abs

/**
 * Milou r: a finger pulling a game down on the top screen, toward the bottom screen ([com.santiifm.milou.store.state.StoreInput.Pull]):
 * [PULL_DP] down, mostly down, or a quick downward flick. Moves and speeds in dp and dp per second. Pure.
 */
object PullGesture {
    /** A drag ([dx], [dy] from where it went down) that is a pull. */
    fun pulls(dx: Float, dy: Float): Boolean = dy >= PULL_DP && dy >= abs(dx) * STEEP

    /** A flick that is a pull: short, but fast and downward. */
    fun flings(dx: Float, dy: Float, vx: Float, vy: Float): Boolean =
        dy >= FLICK_DP && vy >= FLICK_DP_S && vy >= abs(vx) * STEEP && dy >= abs(dx)

    const val PULL_DP = 56f
    const val FLICK_DP = 18f
    const val FLICK_DP_S = 650f
    const val STEEP = 1.4f
}
