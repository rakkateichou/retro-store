package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.CssStage
import com.santiifm.milou.store.stage3d.MeshData
import com.santiifm.milou.store.stage3d.P2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsFurnitureTest {
    private val stage = CssStage(SceneLayout.W, SceneLayout.H)
    private val line = SceneLayout.DOWNLOAD_LINE

    /** Where [mesh]'s points show on the screen, its origin at stage (0, [top], [z]). */
    private fun onScreen(mesh: MeshData, top: Float, z: Float): List<P2> {
        val p = mesh.positions()
        return (0 until mesh.vertexCount).map { stage.cssProject(p[it * 3], top - p[it * 3 + 1], z + p[it * 3 + 2]) }
    }

    @Test
    fun `the brick fills the screen, a tab's swing away too`() {
        val p = onScreen(DownloadsFurniture.wall(), 0f, DownloadsFurniture.WALL_Z)
        val swing = SceneLayout.W / 6
        assertTrue(p.minOf { it.x } < -swing && p.maxOf { it.x } > SceneLayout.W + swing)
        assertTrue(p.minOf { it.y } < 0f && p.maxOf { it.y } > SceneLayout.H)
    }

    @Test
    fun `a case stands on the rollers, and the conveyor crosses the whole screen`() {
        val mesh = DownloadsFurniture.conveyor()
        assertEquals("the rollers' tops are the line the cases stand on", 0f, mesh.boundsMax()[1], 1e-3f)
        val pos = mesh.positions()
        val tops = (0 until mesh.vertexCount).filter { pos[it * 3 + 1] > -1e-3f }
        val back = tops.filter { pos[it * 3 + 2] < 0f }.map { stage.cssProject(pos[it * 3], line, pos[it * 3 + 2]).x }
        assertTrue(back.min() < 0f && back.max() > SceneLayout.W)
        assertTrue("the wall is behind it", DownloadsFurniture.WALL_Z < mesh.boundsMin()[2])
    }

    @Test
    fun `the rail ends over the text, and the legs stand beside it`() {
        val mesh = DownloadsFurniture.conveyor()
        val textTop = SceneLayout.H - 27f - 96f // StoreTopScreen: its foot, a title of two lines, a line over and under it
        val side = SceneLayout.W * 0.05f
        val low = onScreen(mesh, line, 0f).filter { it.y > textTop }
        assertTrue(low.isNotEmpty())
        assertTrue(low.all { it.x < side || it.x > SceneLayout.W - side })
    }

    @Test
    fun `the wall is lit behind the game and dark behind the text`() {
        val middle = SceneLayout.W / 2
        val game = DownloadsFurniture.wallLight(middle, 150f)
        assertTrue(game.take(3).all { it > 0.6f })
        for (x in listOf(60f, middle, SceneLayout.W - 60f)) {
            val text = DownloadsFurniture.wallLight(x, line + 70f)
            assertTrue("at $x: ${text.toList()}", text.take(3).all { it < 0.1f })
        }
        val edge = DownloadsFurniture.wallLight(0f, 150f)
        assertTrue(edge[0] < game[0] / 3)
    }
}
