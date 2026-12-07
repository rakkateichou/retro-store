package com.santiifm.milou.store.stage

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** How each game was set back on the shop shelf. A game keeps its place as it comes in and out of view. */
object StoreDisplay {
    const val DEPTH = 64f

    fun gapAfter(id: String): Float = 14f + Math.floorMod(id.hashCode(), 23)

    data class Pose(val yaw: Float, val lean: Float, val lift: Float, val z: Float)

    fun pose(id: String, w: Float, h: Float, d: Float): Pose {
        val random = Random(id.hashCode())
        val yawLimit = Math.toDegrees(asin(((DEPTH - d - 3f) / w).toDouble().coerceIn(0.0, 1.0))).toFloat()
        val yaw = (random.nextFloat() * 44f - 22f).coerceIn(-yawLimit, yawLimit)
        val lean = if (random.nextInt(3) == 0) 0f else random.nextFloat() * 10f - 5f
        val turn = Math.toRadians(yaw.toDouble())
        val roll = Math.toRadians(lean.toDouble())
        // The rig turns about Y first, then leans about Z. Rest the lowest corner on the wood
        // and leave room for both turned edges between the lip and the back panel.
        val turnedWidth = w * cos(turn) + d * abs(sin(turn))
        val lift = ((turnedWidth * abs(sin(roll)) + h * cos(roll) - h) / 2).toFloat()
        val halfDepth = (w * abs(sin(turn)) + d * cos(turn)).toFloat() / 2
        val room = (DEPTH / 2 - halfDepth - 1.5f).coerceAtLeast(0f)
        val z = (random.nextFloat() * 2f - 0.7f).coerceAtMost(1f) * room
        return Pose(yaw, lean, lift, z)
    }

    data class Lamp(val x: Float, val tint: Int)

    private val lamps = listOf(
        Lamp(0.30f, 0xFFFFC698.toInt()), Lamp(0.64f, 0xFFFFDFC0.toInt()),
        Lamp(0.43f, 0xFFCCE5E0.toInt()), Lamp(0.74f, 0xFFBBD7FF.toInt()),
    )

    fun lamp(rowKey: String): Lamp {
        val hash = rowKey.hashCode()
        return lamps[(hash xor (hash ushr 16)) and 3]
    }
}
