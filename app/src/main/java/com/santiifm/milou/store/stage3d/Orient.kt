package com.santiifm.milou.store.stage3d

import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A rotation as a unit quaternion, in the kit's world axes (x right, y up, z toward the viewer): how far a finger has
 * turned an object it inspects ([turned]), in any direction, without the gimbal lock of two angles. Immutable, pure.
 */
data class Orient(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f, val w: Float = 1f) {

    /**
     * This rotation, then a finger's drag on top: [right] degrees about the screen's vertical (a drag to the right
     * turns the front to the right) and [down] degrees about the screen's horizontal (a drag down tips the front down).
     */
    fun turned(right: Float, down: Float): Orient = (about(0f, 1f, 0f, right) * about(1f, 0f, 0f, down) * this).norm()

    operator fun times(o: Orient) = Orient(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    fun norm(): Orient {
        val l = sqrt(x * x + y * y + z * z + w * w)
        return if (l == 0f) IDENTITY else Orient(x / l, y / l, z / l, w / l)
    }

    /** The rotation as a matrix, post-multiplied onto [into] ([Mat4]'s builders' order: it acts before what came before). */
    fun applyTo(into: Mat4): Mat4 {
        val r = Mat4(floatArrayOf(
            1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0f,
            2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0f,
            2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0f,
            0f, 0f, 0f, 1f,
        ))
        return into.set(into * r)
    }

    val identity: Boolean get() = this == IDENTITY

    companion object {
        val IDENTITY = Orient()

        /** [deg] degrees about the unit axis ([ax], [ay], [az]), right-handed. */
        fun about(ax: Float, ay: Float, az: Float, deg: Float): Orient {
            val h = Math.toRadians(deg.toDouble()) / 2
            val s = sin(h).toFloat()
            return Orient(ax * s, ay * s, az * s, cos(h).toFloat())
        }

        /** The rotation [t] (0..1) of the way from [a] to [b], the short way round. */
        fun slerp(a: Orient, b: Orient, t: Float): Orient {
            var bx = b.x; var by = b.y; var bz = b.z; var bw = b.w
            var dot = a.x * bx + a.y * by + a.z * bz + a.w * bw
            if (dot < 0f) { dot = -dot; bx = -bx; by = -by; bz = -bz; bw = -bw }
            if (dot > 0.9995f) return Orient(a.x + (bx - a.x) * t, a.y + (by - a.y) * t, a.z + (bz - a.z) * t, a.w + (bw - a.w) * t).norm()
            val th = acos(dot.toDouble())
            val s = sin(th)
            val ka = (sin((1 - t) * th) / s).toFloat()
            val kb = (sin(t * th) / s).toFloat()
            return Orient(a.x * ka + bx * kb, a.y * ka + by * kb, a.z * ka + bz * kb, a.w * ka + bw * kb)
        }
    }
}

/** An [Orient] that moves from where it is to a new one over a time, with an easing (or jumps there). Pure. */
class OrientTween {
    private var from = Orient.IDENTITY
    private var to = Orient.IDENTITY
    private var t0 = 0L
    private var durNanos = 0L
    private var ease: CubicBezier = Ease.POSE

    val target: Orient get() = to

    fun value(nowNanos: Long): Orient {
        if (durNanos <= 0L || nowNanos >= t0 + durNanos) return to
        if (nowNanos <= t0) return from
        return Orient.slerp(from, to, ease.at((nowNanos - t0).toFloat() / durNanos))
    }

    fun running(nowNanos: Long): Boolean = durNanos > 0L && nowNanos < t0 + durNanos

    /** To [target] over [durMs] from [nowNanos] (0: at once), from where it is now. */
    fun set(target: Orient, nowNanos: Long, durMs: Long, easing: CubicBezier = Ease.POSE) {
        from = value(nowNanos)
        to = target
        t0 = nowNanos
        durNanos = durMs * 1_000_000L
        ease = easing
    }
}
