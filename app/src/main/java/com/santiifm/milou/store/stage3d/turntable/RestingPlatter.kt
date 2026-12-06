package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.stage3d.CssStage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The turntable's platter as it shows at rest, outlined in the turntable's dp: the place it keeps while the turntable
 * zooms. The 3D platter is in the turntable's view, which a zoom scales and moves as a whole, so it would come along
 * under the game (and fill the screen, or float off its place when kept at its size); zoomed, it hides
 * ([TurntableRenderer.platter]) and the host draws this one where it was. Its faces as the turntable's stage projects
 * them (dir-d.css `.d-tt`: perspective 700 at 50% 24%), so the one takes over from the other where it lies. Pure.
 */
object RestingPlatter {
    private val stage = CssStage(TurntableZoom.W, TurntableZoom.H, Turntable3d.PERSPECTIVE, 0.5f, Turntable3d.ORIGIN_Y)

    /** The platter's top face: x, y pairs, [n] of them around its rim. */
    fun top(n: Int = SEGMENTS): FloatArray = face(Turntable3d.LINE, n)

    /** Its bottom face, [Turntable3d.PLATTER_T] below: its near half shows under the top as the platter's edge. */
    fun bottom(n: Int = SEGMENTS): FloatArray = face(Turntable3d.LINE + Turntable3d.PLATTER_T, n)

    /** The rim of a face lying flat at stage height [y], around the turntable's middle ([Turntable3d.CX]). */
    private fun face(y: Float, n: Int): FloatArray {
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            val p = stage.cssProject(
                Turntable3d.CX + Turntable3d.PLATTER_R * cos(a).toFloat(), y, Turntable3d.PLATTER_R * sin(a).toFloat(),
            )
            out[2 * i] = p.x
            out[2 * i + 1] = p.y
        }
        return out
    }

    const val SEGMENTS = 96
}
