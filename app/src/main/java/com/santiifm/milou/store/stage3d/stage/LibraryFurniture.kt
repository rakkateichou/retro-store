package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.MeshData
import com.santiifm.milou.store.stage3d.V3
import com.santiifm.milou.store.stage3d.linearRgba

/** The Library wall is papered continuously, including the space beyond the last shelf. */
internal object LibraryFurniture {
    private const val BAY = SceneLayout.LIB_BAY
    const val WALL_X = -BAY
    const val WALL_Z = -SceneLayout.LIB_DEPTH / 2f - 1f
    fun wallY(cameraY: Float) = 2f * BAY - SceneLayout.LIB0 - SceneLayout.LIB_LINE + cameraY % SceneLayout.LIB_PAPER_H

    fun wallpaper(display: Boolean = false): MeshData = MeshData().apply {
        val width = SceneLayout.W + 2f * BAY
        // Ambient shade on the paper underneath each board.
        val shade = floatArrayOf(0.085f, 0.12f, 0.095f, 1f)
        val light = floatArrayOf(0.21f, 0.26f, 0.22f, 1f)
        fun strip(top: Float, bottom: Float, from: FloatArray, to: FloatArray) {
            quad(0, V3(0f, -top, 0f), V3(width, -top, 0f), V3(width, -bottom, 0f), V3(0f, -bottom, 0f),
                0f, top / SceneLayout.LIB_PAPER_H, width / SceneLayout.LIB_PAPER_W, bottom / SceneLayout.LIB_PAPER_H, from, to)
        }
        if (display) {
            val middle = wallY(0f) + SceneLayout.DOWNLOAD_LINE / 2
            val edge = floatArrayOf(.008f, .014f, .012f, 1f)
            val glow = floatArrayOf(.055f, .08f, .062f, 1f)
            strip(-BAY, middle, edge, glow)
            strip(middle, wallY(0f) + SceneLayout.H - 46f, glow, edge)
            strip(wallY(0f) + SceneLayout.H - 46f, 6 * BAY, edge, edge)
            return@apply
        }
        repeat(6) { bay ->
            val top = bay * BAY
            strip(top, top + 48f, shade, light)
            strip(top + 48f, top + BAY - 7f, light, light)
            strip(top + BAY - 7f, top + BAY, light, shade)
        }
    }

    /** Rounded oak nosing and two brass wall brackets share one renderable with the board. */
    fun shelf(width: Float, depth: Float, lip: Float): MeshData = MeshData().apply {
        val w = width / 2f
        val z = depth / 2f
        val honey = linearRgba(0xffeee0cb.toInt())
        val edge = linearRgba(0xfffff0d3.toInt())
        val amber = linearRgba(0xffd6b393.toInt())
        val underside = linearRgba(0xff8e715b.toInt())
        fun board(y0: Float, z0: Float, y1: Float, z1: Float, v0: Float, v1: Float, a: FloatArray, b: FloatArray) {
            quad(0, V3(-w, y0, z0), V3(w, y0, z0), V3(w, y1, z1), V3(-w, y1, z1),
                0f, v0, 1f, v1, a, b)
        }
        board(0f, -z, 0f, z - 2f, 0f, 0.80f, amber, honey)
        board(0f, z - 2f, -1.8f, z, 0.80f, 0.81f, honey, edge)
        board(-1.8f, z, 2f - lip, z, 0.81f, 0.90f, honey, amber)
        board(2f - lip, z, -lip, z - 2.5f, 0.90f, 0.92f, amber, underside)
        board(-lip, z - 2.5f, -lip, -z, 0.92f, 0.12f, underside, underside)

        val brass = linearRgba(0xffb38c54.toInt())
        val patina = linearRgba(0xff7c603a.toInt())
        // A flat strip of brass with a rectangular section, seen in profile from either side.
        fun strap(x: Float, width: Float, y0: Float, z0: Float, y1: Float, z1: Float, dy: Float, dz: Float) {
            val a = V3(x, y0, z0)
            val b = V3(x, y1, z1)
            val thickness = V3(0f, dy, dz)
            val offset = V3(width, 0f, 0f)
            val c = b + thickness
            val d = a + thickness
            quad(1, a, b, c, d, color = brass)
            quad(1, d + offset, c + offset, b + offset, a + offset, color = brass)
            quad(1, a, a + offset, b + offset, b, color = brass)
            quad(1, c, c + offset, d + offset, d, color = patina)
            quad(1, b, b + offset, c + offset, c, color = brass)
            quad(1, d, d + offset, a + offset, a, color = patina)
        }
        // The back of each bracket projects inward. Keep even that part in the caption's side gutter.
        val bracketX = w - 21f
        for (x in listOf(-bracketX, bracketX)) {
            strap(x - 3.5f, 7f, -lip - 39f, -z, -lip, -z, 0f, 3f)
            strap(x - 3.5f, 7f, -lip, -z, -lip, z - 20f, -3f, 0f)
            strap(x - 2f, 4f, -lip - 34f, -z + 3f, -lip - 3f, z - 29f, -3f, 0f)
        }
    }
}
