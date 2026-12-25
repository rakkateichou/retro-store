package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.MeshData
import com.santiifm.milou.store.stage3d.V3
import com.santiifm.milou.store.stage3d.linearRgba
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The Downloads room: where games come in. A wall of blue glazed brick under one lamp, and a steel roller conveyor
 * across it with the game under way on it. Nothing of the Store's walnut or the Library's oak and wallpaper.
 */
internal object DownloadsFurniture {
    /** Both reach this far past the screen's sides: the room swings in and out with the tabs. */
    private const val MARGIN = SceneLayout.LIB_BAY
    private const val LEFT = -MARGIN
    private const val RIGHT = SceneLayout.W + MARGIN

    /** The conveyor: half its depth, its rollers, and its front rail with an axle's bolt for every roller. */
    const val HALF_DEPTH = 84f
    const val PITCH = 23f
    const val ROLLER_R = 10f
    const val RAIL_T = 5f
    const val RAIL_H = 20f
    private const val RAIL_DROP = 1.5f
    private const val FACETS = 16

    const val WALL_Z = -HALF_DEPTH - 26f

    /** One repeat of the brick (6 bricks x 12 courses, tools/textures/downloads_brick.py). */
    const val BRICK_W = 360f
    const val BRICK_H = 240f

    /** The lamp hangs over the game, above the screen: how much of its light falls at stage ([x], [y]) (0..1). */
    fun lamp(x: Float, y: Float): Float {
        val dx = (x - SceneLayout.W / 2) / (150f + 0.62f * y.coerceAtLeast(0f))
        val dy = ((y - 120f) / 190f).coerceAtLeast(0f)
        return exp(-dx * dx) * exp(-dy * dy)
    }

    private fun lit(rgb: FloatArray, k: Float) = floatArrayOf(rgb[0] * k, rgb[1] * k, rgb[2] * k, 1f)

    /** The wall's colour at stage ([x], [y]): it multiplies the brick. */
    fun wallLight(x: Float, y: Float): FloatArray {
        val k = lamp(x, y)
        // Under the conveyor the wall goes dark, for the text over it.
        val dark = 1f - 0.75f * ((y - SceneLayout.DOWNLOAD_LINE) / 60f).coerceIn(0f, 1f)
        return floatArrayOf((0.10f + 0.92f * k) * dark, (0.12f + 0.84f * k) * dark, (0.15f + 0.74f * k) * dark, 1f)
    }

    /** The wall in stage coordinates (its top left corner's world (0, 0) is the stage's), at z 0. */
    fun wall(): MeshData = MeshData().apply {
        val nx = 40
        val ny = 24
        val top = -MARGIN / 2
        val w = (RIGHT - LEFT) / nx
        val h = (SceneLayout.H + MARGIN) / ny
        for (j in 0 until ny) for (i in 0 until nx) {
            val x0 = LEFT + i * w
            val y0 = top + j * h
            patch(x0, y0, x0 + w, y0 + h)
        }
    }

    /** One patch of the wall, lit at each corner. */
    private fun MeshData.patch(x0: Float, y0: Float, x1: Float, y1: Float) = quadLit(
        0, V3(x0, -y0, 0f), V3(x1, -y0, 0f), V3(x1, -y1, 0f), V3(x0, -y1, 0f),
        x0 / BRICK_W, y0 / BRICK_H, x1 / BRICK_W, y1 / BRICK_H,
        wallLight(x0, y0), wallLight(x1, y0), wallLight(x1, y1), wallLight(x0, y1),
    )

    /**
     * The conveyor, x as on the stage and its rollers' tops at y 0: steel rollers across it, a dark bed between them,
     * the front rail's painted channel and its bolts, and two legs at the screen's sides, clear of the text.
     */
    fun conveyor(): MeshData = MeshData().apply {
        val steel = linearRgba(0xFFA9B4BD.toInt())
        val bed = linearRgba(0xFF14181C.toInt())
        val paint = linearRgba(0xFFD98E1F.toInt())
        val shade = linearRgba(0xFF7A4A0C.toInt())
        val edge = linearRgba(0xFFF4BC5A.toInt())
        val bolt = linearRgba(0xFFC9D1D6.toInt())
        val hole = linearRgba(0xFF3A2407.toInt())
        val leg = linearRgba(0xFF39434C.toInt())
        val zb = -HALF_DEPTH
        val zf = HALF_DEPTH
        val line = SceneLayout.DOWNLOAD_LINE
        fun along(x: Float) = 0.22f + 0.78f * lamp(x, line - 60f) / lamp(SceneLayout.W / 2, line - 60f)

        val n = ((RIGHT - LEFT) / PITCH).toInt()
        val start = SceneLayout.W / 2 - n / 2 * PITCH
        for (i in 0 until n) {
            val cx = start + i * PITCH
            val k = along(cx)
            // The upper part of the roller, from just under its left side over the top to its right.
            for (f in 0 until FACETS) {
                val a0 = PI.toFloat() * (1.08f - 1.16f * f / FACETS)
                val a1 = PI.toFloat() * (1.08f - 1.16f * (f + 1) / FACETS)
                val l = V3(cx + ROLLER_R * cos(a0), ROLLER_R * (sin(a0) - 1f), 0f)
                val r = V3(cx + ROLLER_R * cos(a1), ROLLER_R * (sin(a1) - 1f), 0f)
                val cl = lit(steel, k * sheen(a0))
                val cr = lit(steel, k * sheen(a1))
                quadLit(0, l.at(zb), r.at(zb), r.at(zf), l.at(zf), 0f, 0f, 1f, 1f, lit(cl, 0.55f), lit(cr, 0.55f), cr, cl)
            }
            val x0 = cx - PITCH / 2
            val x1 = cx + PITCH / 2
            val under = -ROLLER_R - 1f
            quad(0, V3(x0, under, zb), V3(x1, under, zb), V3(x1, under, zf), V3(x0, under, zf), color = lit(bed, k))
            // The rail: its top edge, its face, the lip along its foot.
            val z = zf + RAIL_T
            val t = -RAIL_DROP
            val b = t - RAIL_H
            quad(0, V3(x0, t, zf), V3(x1, t, zf), V3(x1, t, z), V3(x0, t, z), color = lit(edge, k))
            quad(0, V3(x0, t, z), V3(x1, t, z), V3(x1, b, z), V3(x0, b, z), color = lit(paint, k), bottom = lit(shade, k))
            quad(0, V3(x0, b + 3f, z + 1.5f), V3(x1, b + 3f, z + 1.5f), V3(x1, b, z + 1.5f), V3(x0, b, z + 1.5f),
                color = lit(edge, k * 0.8f), bottom = lit(shade, k))
            hex(cx, t - RAIL_H * 0.46f, z + 0.4f, 4.2f, lit(hole, k))
            hex(cx, t - RAIL_H * 0.46f, z + 0.9f, 3f, lit(bolt, k * 0.8f), lit(bolt, k * 0.25f))
        }
        for (side in listOf(LEG_X, SceneLayout.W - LEG_X)) {
            val z = zf - 2f
            val k = along(side) + 0.1f
            val y0 = -RAIL_DROP - RAIL_H + 2f
            val y1 = -(SceneLayout.H - line) - 30f
            quad(0, V3(side - 7f, y0, z), V3(side + 7f, y0, z), V3(side + 7f, y1, z), V3(side - 7f, y1, z),
                color = lit(leg, k), bottom = lit(leg, k * 0.5f))
        }
    }

    /** Worn steel round a roller, at the angle [a] (radians, 0 right, a half turn left): a bright line along its top. */
    private fun sheen(a: Float): Float {
        val up = sin(a).coerceAtLeast(0f)
        val line = (a - 1.75f) / 0.28f
        return 0.10f + 0.42f * up + 0.42f * exp(-line * line)
    }

    /** A hexagon of radius [r] facing the viewer, [c] at its top to [low] at its foot: two flat quads. */
    private fun MeshData.hex(cx: Float, cy: Float, z: Float, r: Float, c: FloatArray, low: FloatArray = c) {
        val mid = FloatArray(4) { (c[it] + low[it]) / 2 }
        val h = r * 0.866f
        val a = V3(cx - r, cy, z)
        val b = V3(cx + r, cy, z)
        quad(0, V3(cx - r / 2, cy + h, z), V3(cx + r / 2, cy + h, z), b, a, color = c, bottom = mid)
        quad(0, a, b, V3(cx + r / 2, cy - h, z), V3(cx - r / 2, cy - h, z), color = mid, bottom = low)
    }

    /** The legs stand this far in from the screen's sides, outside the text (its width is 0.9 of the screen's). */
    const val LEG_X = 20f
}
