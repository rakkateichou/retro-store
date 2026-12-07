package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.LibraryShelf
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.CssStage
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFurnitureTest {
    @Test
    fun `both projected brackets stay outside captions across the shelf`() {
        val stage = CssStage(SceneLayout.W, SceneLayout.H)
        val mesh = LibraryFurniture.shelf(Room3d.PLANK_W, SceneLayout.LIB_DEPTH, SceneLayout.LIP)
        val positions = mesh.positions()
        val hardware = mesh.indices(1).distinct().map { index ->
            val i = index * 3
            stage.cssProject(positions[i] + SceneLayout.W / 2, -positions[i + 1], positions[i + 2]).x
        }
        val leftBracket = hardware.filter { it < SceneLayout.W / 2 }.max()
        val rightBracket = hardware.filter { it > SceneLayout.W / 2 }.min()
        for (width in listOf(55f, 210f, 380f)) {
            for (anchor in listOf(-20f, SceneLayout.PX, 280f, 630f, SceneLayout.W)) {
                val x = LibraryShelf.captionLeft(anchor, width)
                assertTrue(leftBracket < x && rightBracket > x + width)
            }
        }
    }
}
