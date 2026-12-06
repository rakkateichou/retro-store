package com.santiifm.milou.store.stage3d

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How far a case's medium rises out of its seat as it is turned ([Orient]), so that no part of it goes below where
 * its back lay: a disc tipped by an angle dips its radius times that angle's sine, a rectangle its half sizes times
 * how far each of its sides tips. Flat (no turn) it stays where it lies. Pure.
 */
data class MediumLift(val halfW: Float, val halfH: Float, val thickness: Float, val round: Boolean) {

    /** The rise in the medium's own units (its parent scales it like the medium). */
    fun of(o: Orient): Float {
        if (o.identity) return 0f
        // The depth components of the turned medium's across, up and through axes (the third row of the rotation).
        val zx = 2f * (o.x * o.z - o.y * o.w)
        val zy = 2f * (o.y * o.z + o.x * o.w)
        val zz = 1f - 2f * (o.x * o.x + o.y * o.y)
        val face = if (round) halfW * sqrt(zx * zx + zy * zy) else halfW * abs(zx) + halfH * abs(zy)
        // Its back sat at -thickness/2; now its lowest point is at -(face + thickness/2 |zz|).
        val dip = face + thickness / 2f * abs(zz) - thickness / 2f
        return max(0f, dip) * (1f + MARGIN)
    }

    private companion object {
        /** A little more than just clear, so the shell's walls don't graze it. */
        const val MARGIN = 0.06f
    }
}
