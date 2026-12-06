package com.santiifm.milou.store.stage3d

import kotlin.math.sqrt

/**
 * The rainbow a disc's data side throws (its print, [com.santiifm.milou.store.stage3d.kit.CasePrints.discData], a
 * conic gradient of spectral bands): as on a real disc, the bands stay with the light while the disc spins, and sweep
 * round as it is turned or tipped. Pure.
 */
object DiscSheen {
    /** Degrees the bands turn per unit of the disc's normal across the view (x) and up it (y). */
    const val PER_X = 280f
    const val PER_Y = 200f

    /** How far the bands turn (degrees about the disc's axis) for a disc whose normal in the world is ([nx], [ny], [nz]). */
    fun angle(nx: Float, ny: Float, nz: Float): Float {
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        if (l == 0f) return 0f
        return (nx / l) * PER_X + (ny / l) * PER_Y
    }
}
