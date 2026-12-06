package com.santiifm.milou.store.input

import kotlin.math.abs
import kotlin.math.sign

/**
 * The controller's right stick (the Odin's AXIS_Z across, AXIS_RZ down), from the store's activity to what turns a game
 * with it: the top screen's game page ([com.santiifm.milou.store.stage3d.stage.PageStage3d]) and the bottom screen's
 * inspected medium ([com.santiifm.milou.store.stage3d.turntable.TurntableDriver]); each acts only while it shows one. Each axis is
 * -1..1 past its dead zone ([DEAD]). The left stick stays the D-pad (Android makes keys of it). Main thread only.
 */
object RightStick {
    var x = 0f
        private set
    var y = 0f
        private set

    /** Told when the stick moves. */
    private val listeners = mutableListOf<() -> Unit>()

    /** [l] is told of every move until the returned function is called. */
    fun listen(l: () -> Unit): () -> Unit {
        listeners += l
        return { listeners -= l }
    }

    val held: Boolean get() = x != 0f || y != 0f

    /** The stick at ([rawX], [rawY]), as the controller reports it. */
    fun set(rawX: Float, rawY: Float) {
        val nx = dead(rawX)
        val ny = dead(rawY)
        if (nx == x && ny == y) return
        x = nx; y = ny
        listeners.toList().forEach { it() }
    }

    /** Past the dead zone, rescaled so the edge of it is 0 and the rim 1. */
    fun dead(v: Float): Float = if (abs(v) <= DEAD) 0f else (sign(v) * (abs(v) - DEAD) / (1f - DEAD)).coerceIn(-1f, 1f)

    const val DEAD = 0.18f
}
