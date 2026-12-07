package com.santiifm.milou.store.stage3d

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How far a case's medium rises out of its seat as it is turned ([Orient]), so that no part of it goes below where
 * its back lay. It rises as the turn grows, all the way by [RAMP] radians of turn ([ramp]), to as high as any turn
 * could need; from there it only turns, about its own centre (rising and sinking with every angle would make it bob).
 * Under [RAMP], never less than the turn needs: a disc tipped by an angle dips its radius times that angle's sine, a
 * rectangle its half sizes times how far each of its sides tips. Flat (no turn) it stays where it lies. Pure.
 */
data class MediumLift(val halfW: Float, val halfH: Float, val thickness: Float, val round: Boolean) {

    /** The rise that clears every turn: what [of] gives from [RAMP] radians on, in the medium's own units. */
    val most: Float
        get() = (sqrt(halfW * halfW + (if (round) 0f else halfH * halfH) + thickness * thickness / 4f) - thickness / 2f) * (1f + MARGIN)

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
        val most = sqrt(halfW * halfW + (if (round) 0f else halfH * halfH) + thickness * thickness / 4f) - thickness / 2f
        return max(dip, most * ramp(o)) * (1f + MARGIN)
    }

    companion object {
        /** A little more than just clear, so the shell's walls don't graze it. */
        private const val MARGIN = 0.06f

        /**
         * Milou r: how much of a spine-out object's contact shadow stays when it is [lift] dp up and rolled [lean]
         * degrees (the Library's piles and leaners): all while its lowest edge is on the plank, none once it lies a few
         * dp over it (on another game, whose own shadow is under them both).
         */
        fun onPlank(lift: Float, lean: Float, h: Float, d: Float, w: Float = d, yaw: Float = 90f): Float {
            if (lift == 0f && lean == 0f) return 1f
            val r = Math.toRadians(lean.toDouble())
            val turn = Math.toRadians(yaw.toDouble())
            val across = w * abs(kotlin.math.cos(turn)) + d * abs(kotlin.math.sin(turn))
            val half = ((across * abs(kotlin.math.sin(r)) + h * abs(kotlin.math.cos(r))) / 2).toFloat()
            val up = h / 2 + lift - half
            return (1f - up / SHADOW_GONE).coerceIn(0f, 1f)
        }

        /** How far over the plank a contact shadow has gone. */
        const val SHADOW_GONE = 4f

        /**
         * Milou r: how much of a medium's shadow stays as it drops [drop] dp away, sent to the bottom screen: gone
         * within [SENT_GONE] dp, before the medium could slide under it (it stayed on the plank in front of it).
         */
        fun sent(drop: Float): Float = (1f - drop / SENT_GONE).coerceIn(0f, 1f)

        /** How far a sent medium drops before its shadow is gone (dp). */
        const val SENT_GONE = 14f

        /**
         * How much of a whole object's contact shadow stays (1: all, 0: none) while [o] turns it about its centre on
         * top of its pose's turn ([rx], [ry], [rz] degrees, as [KitObject3d] applies them), its centre [above] the
         * shadow. The object never rises for a turn (that reads as a jump); where the turn takes its lowest corner
         * down to the shadow, the shadow has faded out instead, so no corner ever lies in it. It starts fading as the
         * corner sets off from where it was, unturned, so a small turn fades it only a little.
         */
        fun shadowLeft(o: Orient, rx: Float, ry: Float, rz: Float, w: Float, h: Float, d: Float, above: Float): Float {
            if (o.identity) return 1f
            fun low(m: Mat4) = abs(m.m[1]) * w / 2f + abs(m.m[5]) * h / 2f + abs(m.m[9]) * d / 2f
            val gap0 = above - low(Mat4().rotateX(-rx).rotateY(ry).rotateZ(-rz))
            if (gap0 <= 0f) return 1f
            val gap = above - low(o.applyTo(Mat4()).rotateX(-rx).rotateY(ry).rotateZ(-rz))
            return (gap / gap0).coerceIn(0f, 1f)
        }

        /**
         * How far into its rise a turn of [o] is: 0 unturned, 1 from [RAMP] radians on. Slowly at first: the first
         * touch nudges the turn by a degree or so, and that must not lift the medium visibly (only what the turn needs).
         */
        fun ramp(o: Orient): Float {
            val x = (2f * acos(min(1f, abs(o.w))) / RAMP).coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        /** The turn (radians) by which a turned medium has risen all the way. */
        const val RAMP = 0.6f
    }
}
