package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.CssStage
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.V3
import com.santiifm.milou.store.state.TapTarget
import kotlin.math.abs

/** Something a tap can hit: a box of [half] extents around the origin of [world] (its current, animated frame). */
class PickBox(val target: TapTarget, val world: Mat4, val half: V3)

/**
 * Taps on the 3D stage (three-d §5.8): a ray from the eye through the tapped point, against the oriented boxes of the
 * objects as they are drawn now (mid-glide, lifted, turned), the nearest hit wins. Synchronous, on the CPU; no GPU
 * pass. Pure, so it is tested on the JVM.
 */
object Picker {
    /** The eye and the unit direction of the ray through the screen point ([x], [y]) dp of [stage]. */
    fun ray(stage: CssStage, x: Float, y: Float): Pair<V3, V3> {
        val eye = stage.eye()
        // A z = 0 point projects 1:1 (CssStage): the ray passes through the world point under the tap.
        return eye to (V3(x, -y, 0f) - eye).norm()
    }

    /** What the tap at ([x], [y]) dp hits, the nearest of [boxes]; null for none. */
    fun pick(stage: CssStage, x: Float, y: Float, boxes: List<PickBox>): TapTarget? {
        val (o, d) = ray(stage, x, y)
        var best: TapTarget? = null
        var bestT = Float.MAX_VALUE
        for (b in boxes) {
            val t = hit(o, d, b) ?: continue
            if (t < bestT) { bestT = t; best = b.target }
        }
        return best
    }

    /** How far along the ray ([o], [d]) it enters [box]; null when it misses (or the box is behind the eye). */
    fun hit(o: V3, d: V3, box: PickBox): Float? {
        val inv = box.world.inverted() ?: return null
        val lo = inv.apply(o.x, o.y, o.z)
        // A direction: no translation.
        val ld = floatArrayOf(
            inv.m[0] * d.x + inv.m[4] * d.y + inv.m[8] * d.z,
            inv.m[1] * d.x + inv.m[5] * d.y + inv.m[9] * d.z,
            inv.m[2] * d.x + inv.m[6] * d.y + inv.m[10] * d.z,
        )
        val half = floatArrayOf(box.half.x, box.half.y, box.half.z)
        var t0 = -Float.MAX_VALUE
        var t1 = Float.MAX_VALUE
        for (a in 0..2) {
            if (abs(ld[a]) < 1e-9f) {
                if (lo[a] < -half[a] || lo[a] > half[a]) return null
                continue
            }
            var ta = (-half[a] - lo[a]) / ld[a]
            var tb = (half[a] - lo[a]) / ld[a]
            if (ta > tb) { val s = ta; ta = tb; tb = s }
            if (ta > t0) t0 = ta
            if (tb < t1) t1 = tb
            if (t0 > t1) return null
        }
        if (t1 < 0f) return null
        // The local ray's parameter is the world one's: the world direction was a unit vector, the local one isn't.
        return if (t0 >= 0f) t0 else 0f
    }
}

/** The inverse of this matrix; null when it has none. */
fun Mat4.inverted(): Mat4? {
    val a = m
    val inv = FloatArray(16)
    inv[0] = a[5] * a[10] * a[15] - a[5] * a[11] * a[14] - a[9] * a[6] * a[15] + a[9] * a[7] * a[14] + a[13] * a[6] * a[11] - a[13] * a[7] * a[10]
    inv[4] = -a[4] * a[10] * a[15] + a[4] * a[11] * a[14] + a[8] * a[6] * a[15] - a[8] * a[7] * a[14] - a[12] * a[6] * a[11] + a[12] * a[7] * a[10]
    inv[8] = a[4] * a[9] * a[15] - a[4] * a[11] * a[13] - a[8] * a[5] * a[15] + a[8] * a[7] * a[13] + a[12] * a[5] * a[11] - a[12] * a[7] * a[9]
    inv[12] = -a[4] * a[9] * a[14] + a[4] * a[10] * a[13] + a[8] * a[5] * a[14] - a[8] * a[6] * a[13] - a[12] * a[5] * a[10] + a[12] * a[6] * a[9]
    inv[1] = -a[1] * a[10] * a[15] + a[1] * a[11] * a[14] + a[9] * a[2] * a[15] - a[9] * a[3] * a[14] - a[13] * a[2] * a[11] + a[13] * a[3] * a[10]
    inv[5] = a[0] * a[10] * a[15] - a[0] * a[11] * a[14] - a[8] * a[2] * a[15] + a[8] * a[3] * a[14] + a[12] * a[2] * a[11] - a[12] * a[3] * a[10]
    inv[9] = -a[0] * a[9] * a[15] + a[0] * a[11] * a[13] + a[8] * a[1] * a[15] - a[8] * a[3] * a[13] - a[12] * a[1] * a[11] + a[12] * a[3] * a[9]
    inv[13] = a[0] * a[9] * a[14] - a[0] * a[10] * a[13] - a[8] * a[1] * a[14] + a[8] * a[2] * a[13] + a[12] * a[1] * a[10] - a[12] * a[2] * a[9]
    inv[2] = a[1] * a[6] * a[15] - a[1] * a[7] * a[14] - a[5] * a[2] * a[15] + a[5] * a[3] * a[14] + a[13] * a[2] * a[7] - a[13] * a[3] * a[6]
    inv[6] = -a[0] * a[6] * a[15] + a[0] * a[7] * a[14] + a[4] * a[2] * a[15] - a[4] * a[3] * a[14] - a[12] * a[2] * a[7] + a[12] * a[3] * a[6]
    inv[10] = a[0] * a[5] * a[15] - a[0] * a[7] * a[13] - a[4] * a[1] * a[15] + a[4] * a[3] * a[13] + a[12] * a[1] * a[7] - a[12] * a[3] * a[5]
    inv[14] = -a[0] * a[5] * a[14] + a[0] * a[6] * a[13] + a[4] * a[1] * a[14] - a[4] * a[2] * a[13] - a[12] * a[1] * a[6] + a[12] * a[2] * a[5]
    inv[3] = -a[1] * a[6] * a[11] + a[1] * a[7] * a[10] + a[5] * a[2] * a[11] - a[5] * a[3] * a[10] - a[9] * a[2] * a[7] + a[9] * a[3] * a[6]
    inv[7] = a[0] * a[6] * a[11] - a[0] * a[7] * a[10] - a[4] * a[2] * a[11] + a[4] * a[3] * a[10] + a[8] * a[2] * a[7] - a[8] * a[3] * a[6]
    inv[11] = -a[0] * a[5] * a[11] + a[0] * a[7] * a[9] + a[4] * a[1] * a[11] - a[4] * a[3] * a[9] - a[8] * a[1] * a[7] + a[8] * a[3] * a[5]
    inv[15] = a[0] * a[5] * a[10] - a[0] * a[6] * a[9] - a[4] * a[1] * a[10] + a[4] * a[2] * a[9] + a[8] * a[1] * a[6] - a[8] * a[2] * a[5]
    val det = a[0] * inv[0] + a[1] * inv[4] + a[2] * inv[8] + a[3] * inv[12]
    if (abs(det) < 1e-12f) return null
    for (i in 0..15) inv[i] /= det
    return Mat4(inv)
}

/** Element by element from [a] to [b] at [t] (affine frames close to each other: a flight's start and end). */
fun lerpMat(a: Mat4, b: Mat4, t: Float): Mat4 = Mat4(FloatArray(16) { a.m[it] + (b.m[it] - a.m[it]) * t })
