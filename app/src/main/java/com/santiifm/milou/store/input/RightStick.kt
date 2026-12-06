package com.santiifm.milou.store.input

import kotlin.math.abs
import kotlin.math.sign

/**
 * The controller's right stick (the Odin's AXIS_Z across, AXIS_RZ down), from the store's activity to the top screen's
 * game page, which turns the open game with it ([com.santiifm.milou.store.stage3d.stage.PageStage3d]). Each axis is
 * -1..1 past its dead zone ([DEAD]). The left stick stays the D-pad (Android makes keys of it). Main thread only.
 */
object RightStick {
    var x = 0f
        private set
    var y = 0f
        private set

    /** Told when the stick moves (the page asks for a frame). */
    var listener: (() -> Unit)? = null

    val held: Boolean get() = x != 0f || y != 0f

    /** The stick at ([rawX], [rawY]), as the controller reports it. */
    fun set(rawX: Float, rawY: Float) {
        val nx = dead(rawX)
        val ny = dead(rawY)
        if (nx == x && ny == y) return
        x = nx; y = ny
        listener?.invoke()
    }

    /** Past the dead zone, rescaled so the edge of it is 0 and the rim 1. */
    fun dead(v: Float): Float = if (abs(v) <= DEAD) 0f else (sign(v) * (abs(v) - DEAD) / (1f - DEAD)).coerceIn(-1f, 1f)

    const val DEAD = 0.18f
}
